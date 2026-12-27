package com.zjc.demo.core.audit;

import cn.dev33.satoken.stp.StpUtil;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.constant.web.TraceConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.log.AuditEvent;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

/**
 * 操作审计切面：拦截挂了 {@link AuditLog} 的管理操作，采集变更前后快照并发布
 * {@link AuditEvent}，由 SysAuditRecorder 异步落库 sys_audit_log。
 *
 * <p>
 * 快照来源：proceed 前按 objectId 查一次库（before），proceed 成功后再查一次（after），
 * 实际取数委托 {@link AuditSnapshotProvider}（core 定义接口、system 提供实现，
 * {@code ObjectProvider} 注入，测试环境无实现时降级为不记快照）。
 *
 * <p>
 * diff 表达：update 只保留变更字段（同 key 对齐的 before/after 字段对）；
 * create 的 after 为全量脱敏快照、before 为 null；delete 相反；KICK 只记动作。
 * 失败只记安全类（403 / 429，与 sys_error_log 口径一致），普通业务失败与技术异常
 * 不进审计（400 前端可复现、500 有 error_log 追溯）。
 *
 * <p>
 * 脱敏口径：password / token / secret 键整键剔除（密文也不进审计表），phone 打码中段，
 * email 明文。切面任何异常都不外溢到业务请求——审计失败最多丢记录，不能影响操作本身。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Aspect
@Component
public class AuditAspect {

    /**
     * 整键剔除的敏感字段与审计列：密文不进审计表；被操作对象的审计列
     * （update_time 每次更新都被自动填充刷新，必然进 diff 形成噪音）与审计表
     * 自身的审计列语义重复，一并剔除。
     */
    private static final Set<String> REMOVED_KEYS = Set.of("password", "token", "secret",
            "createby", "createtime", "updateby", "updatetime", "deleted");

    /**
     * 手机号打码规则：保留前 3 后 4，中间四位打码；非 11 位号码不处理。
     */
    private static final String PHONE_MASK_PATTERN = "(\\d{3})\\d{4}(\\d{4})";
    private static final String PHONE_MASK_REPLACEMENT = "$1****$2";

    private final JsonMapper jsonMapper;

    private final ApplicationEventPublisher eventPublisher;

    private final ObjectProvider<AuditSnapshotProvider> snapshotProvider;

    public AuditAspect(JsonMapper jsonMapper, ApplicationEventPublisher eventPublisher,
            ObjectProvider<AuditSnapshotProvider> snapshotProvider) {
        this.jsonMapper = jsonMapper;
        this.eventPublisher = eventPublisher;
        this.snapshotProvider = snapshotProvider;
    }

    /**
     * 审计主逻辑：before 快照 → 执行 → after 快照与 diff → 发布事件。
     * BusinessException 按 code 判定是否记安全类失败，其余异常原样上抛。
     *
     * @param pjp      连接点
     * @param auditLog 注解声明
     * @return 业务方法返回值
     * @throws Throwable 业务方法抛出的异常原样传播
     */
    @Around("@annotation(auditLog)")
    public Object audit(ProceedingJoinPoint pjp, AuditLog auditLog) throws Throwable {
        Long objectId = resolveObjectId(pjp, auditLog);
        Map<String, Object> before = loadSnapshot(auditLog, objectId);
        try {
            Object result = pjp.proceed();
            publishSuccess(pjp, auditLog, objectId, before, result);
            return result;
        } catch (BusinessException e) {
            if (e.getCode() == ApiResponseConstant.FORBIDDEN.code()
                    || e.getCode() == ApiResponseConstant.TOO_MANY_REQUESTS.code()) {
                publishFailure(pjp, auditLog, objectId, before, e);
            }
            throw e;
        }
    }

    /**
     * 成功路径：确定主键（新增场景从返回值取）、取 after 快照、计算表达并发布事件。
     *
     * @param pjp      连接点
     * @param auditLog 注解声明
     * @param objectId proceed 前解析的主键，新增场景为 null
     * @param before   变更前快照
     * @param result   业务返回值
     */
    private void publishSuccess(ProceedingJoinPoint pjp, AuditLog auditLog, Long objectId,
            Map<String, Object> before, Object result) {
        try {
            Long resolvedId = objectId != null ? objectId : resolveIdFromResult(result);
            Map<String, Object> after = loadSnapshot(auditLog, resolvedId);
            publishEvent(pjp, auditLog, resolvedId, before, after, true, null);
        } catch (Exception e) {
            // 审计失败不影响业务结果，只留本地日志
            log.warn("操作审计（成功路径）采集失败: {}", auditLog.objectType(), e);
        }
    }

    /**
     * 安全类失败路径：before 保留全量（操作未生效）、after 为 NULL，success=false。
     *
     * @param pjp      连接点
     * @param auditLog 注解声明
     * @param objectId 主键
     * @param before   变更前快照
     * @param e        业务异常
     */
    private void publishFailure(ProceedingJoinPoint pjp, AuditLog auditLog, Long objectId,
            Map<String, Object> before, BusinessException e) {
        try {
            publishEvent(pjp, auditLog, objectId, before, null, false, e.getMessage());
        } catch (Exception ex) {
            log.warn("操作审计（失败路径）采集失败: {}", auditLog.objectType(), ex);
        }
    }

    /**
     * 组装并发布审计事件（request 线程内同步执行，纳秒级）。
     *
     * @param pjp      连接点，用于取操作描述
     * @param auditLog 注解声明
     * @param objectId 对象主键
     * @param before   before 快照
     * @param after    after 快照
     * @param success  是否成功
     * @param message  失败原因，成功为 null
     */
    private void publishEvent(ProceedingJoinPoint pjp, AuditLog auditLog, Long objectId,
            Map<String, Object> before, Map<String, Object> after, boolean success, String message) {
        String[] expressed = express(before, after, auditLog.action());
        eventPublisher.publishEvent(new AuditEvent(
                MDC.get(TraceConstant.MDC_KEY),
                auditLog.module(),
                auditLog.action(),
                resolveOperation(pjp, auditLog),
                auditLog.objectType(),
                objectId != null ? objectId.toString() : null,
                expressed[0],
                expressed[1],
                success,
                message,
                currentUserId(),
                currentUsername(),
                clientIp(currentRequest()),
                userAgent(currentRequest()),
                LocalDateTime.now()));
    }

    /**
     * 按动作表达快照：update 取变更字段对，create/delete 取单侧全量，kick 双侧为空。
     *
     * @param before before 快照
     * @param after  after 快照
     * @param action 操作类型
     * @return [beforeData, afterData] 两个 JSON 字符串，无内容为 {@code null}
     */
    private String[] express(Map<String, Object> before, Map<String, Object> after, AuditAction action) {
        return switch (action) {
            case UPDATE -> {
                // after 为 NULL 说明操作失败未生效：before 保留全量，供合规回看操作意图
                if (after == null) {
                    yield new String[]{toJson(sanitize(before)), null};
                }
                Map<String, Object> beforeChanges = new LinkedHashMap<>();
                Map<String, Object> afterChanges = new LinkedHashMap<>();
                Set<String> keys = new LinkedHashSet<>(before.keySet());
                keys.addAll(after.keySet());
                for (String key : keys) {
                    Object beforeValue = before.get(key);
                    Object afterValue = after.get(key);
                    if (!Objects.equals(beforeValue, afterValue)) {
                        beforeChanges.put(key, beforeValue);
                        afterChanges.put(key, afterValue);
                    }
                }
                yield new String[]{toJson(sanitize(beforeChanges)), toJson(sanitize(afterChanges))};
            }
            case CREATE -> new String[]{null, toJson(sanitize(after))};
            case DELETE -> new String[]{toJson(sanitize(before)), null};
            case KICK -> new String[]{null, null};
        };
    }

    /**
     * 快照脱敏：password/token/secret 整键剔除（密文也不进审计表），手机号打码中段，
     * email 明文。脱敏口径只有这一处。
     *
     * @param snapshot 原始快照
     * @return 脱敏后的快照；入参为 {@code null} 时返回 {@code null}
     */
    private Map<String, Object> sanitize(Map<String, Object> snapshot) {
        if (snapshot == null) {
            return null;
        }
        Map<String, Object> sanitized = new LinkedHashMap<>(snapshot);
        sanitized.keySet().removeIf(key -> REMOVED_KEYS.contains(key.toLowerCase()));
        for (Map.Entry<String, Object> entry : sanitized.entrySet()) {
            if (entry.getKey().toLowerCase().contains("phone") && entry.getValue() instanceof String phone) {
                entry.setValue(phone.replaceAll(PHONE_MASK_PATTERN, PHONE_MASK_REPLACEMENT));
            }
        }
        return sanitized;
    }

    /**
     * Map 转 JSON 串；null 原样返回（jsonb 列存 NULL）。
     *
     * @param map 快照
     * @return JSON 字符串
     */
    private String toJson(Map<String, Object> map) {
        return map != null ? jsonMapper.writeValueAsString(map) : null;
    }

    /**
     * 解析对象主键：注解声明了参数名则按名反射取；未声明（新增场景）返回 null，
     * 由 proceed 后的返回值补齐。
     *
     * @param pjp      连接点
     * @param auditLog 注解声明
     * @return 主键，无法解析为 {@code null}
     */
    private Long resolveObjectId(ProceedingJoinPoint pjp, AuditLog auditLog) {
        String paramName = auditLog.objectIdParam();
        if (paramName.isEmpty()) {
            return null;
        }
        MethodSignature signature = (MethodSignature) pjp.getSignature();
        String[] names = signature.getParameterNames();
        Object[] args = pjp.getArgs();
        for (int i = 0; i < names.length; i++) {
            if (paramName.equals(names[i]) && args[i] instanceof Long id) {
                return id;
            }
        }
        return null;
    }

    /**
     * 新增场景从返回值取主键：{@code ApiResponse.data} 里的 Long。
     *
     * @param result 业务返回值
     * @return 主键，取不到为 {@code null}
     */
    private Long resolveIdFromResult(Object result) {
        if (result instanceof ApiResponse<?> response && response.getData() instanceof Long id) {
            return id;
        }
        return null;
    }

    /**
     * 操作描述：注解 summary 优先，留空时取方法上的 {@code @Operation(summary)}。
     *
     * @param pjp      连接点
     * @param auditLog 注解声明
     * @return 操作描述
     */
    private String resolveOperation(ProceedingJoinPoint pjp, AuditLog auditLog) {
        if (!auditLog.summary().isEmpty()) {
            return auditLog.summary();
        }
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        Operation operation = method.getAnnotation(Operation.class);
        return operation != null ? operation.summary() : auditLog.action().name();
    }

    /**
     * 加载快照：KICK 不改实体直接返回 null；主键未解析或无提供方时返回 null；
     * 对象不存在（delete 后）返回 null。
     *
     * @param auditLog 注解声明
     * @param objectId 主键
     * @return 快照，无可用来源为 {@code null}
     */
    private Map<String, Object> loadSnapshot(AuditLog auditLog, Long objectId) {
        if (auditLog.action() == AuditAction.KICK || objectId == null) {
            return null;
        }
        AuditSnapshotProvider provider = snapshotProvider.getIfAvailable();
        if (provider == null || !provider.supportedObjectTypes().contains(auditLog.objectType())) {
            return null;
        }
        return provider.loadSnapshot(auditLog.objectType(), objectId);
    }

    /**
     * 当前登录用户主键，未登录或解析异常返回 null。
     *
     * @return 用户主键
     */
    private Long currentUserId() {
        try {
            return StpUtil.isLogin() ? StpUtil.getLoginIdAsLong() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 当前登录用户名（JWT extra），未登录返回 null。
     *
     * @return 用户名
     */
    private String currentUsername() {
        try {
            Object extra = StpUtil.getExtra(SaTokenAuthConfig.USERNAME_EXTRA);
            return extra != null ? extra.toString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 当前请求，非 HTTP 场景返回 null。
     *
     * @return 当前请求
     */
    private HttpServletRequest currentRequest() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs != null ? attrs.getRequest() : null;
    }

    /**
     * 客户端 IP：走网关时优先 X-Forwarded-For 第一个值。
     *
     * @param request 当前请求
     * @return 客户端 IP
     */
    private String clientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        return forwarded != null && !forwarded.isBlank()
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
    }

    /**
     * 终端信息。
     *
     * @param request 当前请求
     * @return User-Agent
     */
    private String userAgent(HttpServletRequest request) {
        return request != null ? request.getHeader("User-Agent") : null;
    }

}
