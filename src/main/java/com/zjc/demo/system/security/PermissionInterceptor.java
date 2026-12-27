package com.zjc.demo.system.security;

import cn.dev33.satoken.stp.StpUtil;
import com.zjc.demo.common.constant.system.RolePermission;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.constant.web.TraceConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.core.audit.AuditLog;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.log.AuditEvent;
import com.zjc.demo.core.security.CurrentUser;
import com.zjc.demo.system.service.SysUserRoleService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.UriTemplate;

/**
 * 权限点拦截器：登录校验（SaInterceptor）通过后，比对接口上的 {@link RequiresPermission} 注解。
 *
 * <p>
 * 判定规则：先取当前用户角色码（Caffeine 缓存 60 秒，见 SysUserRoleService）；
 * 持有 {@code admin} 直通；否则逐角色按 RolePermission 目录取权限点合集，
 * 命中 {@code *} 或具体权限点即放行。不满足抛 {@code BusinessException(403)}，
 * 走全局处理器的安全日志落库链路（sys_error_log 记 SECURITY 来源）。
 *
 * <p>
 * 越权审计：403 发生在本拦截器（Controller 方法之前），{@code @AuditLog} 的切面
 * 拦不到——这里在读到注解时同步发布 {@code success=false} 的审计事件，
 * before/after 均为 {@code null}（操作未发生，记录的是「谁试图对谁做什么被拒」）。
 *
 * <p>
 * 注册顺序必须是 {@code SaInterceptor(100) → 本拦截器(200)}：先保证已登录，
 * 再做权限比对，{@link CurrentUser#id()} 才不会拿到 null。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Component
public class PermissionInterceptor implements HandlerInterceptor {

    /**
     * 放行全部权限点的通配值，与 RolePermission.permissionsOf 的约定一致。
     */
    private static final String ALL_PERMISSIONS = "*";

    private final SysUserRoleService sysUserRoleService;

    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造注入：拦截器与 Service 都由容器管理，切片测试 mock Service 即可覆盖全部用例，
     * 不依赖 Sa-Token 的全局静态注册。
     *
     * @param sysUserRoleService 用户角色绑定服务
     * @param eventPublisher     审计事件发布器（403 越权在拦截器层发布，切面拦不到）
     */
    public PermissionInterceptor(SysUserRoleService sysUserRoleService,
            ApplicationEventPublisher eventPublisher) {
        this.sysUserRoleService = sysUserRoleService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 比对权限点：无注解的接口直接放行（只要求登录）。
     *
     * @param request  当前请求
     * @param response 当前响应
     * @param handler  目标处理器
     * @return 放行返回 {@code true}
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            // 静态资源等非方法处理器不做权限比对
            return true;
        }
        RequiresPermission annotation = handlerMethod.getMethodAnnotation(RequiresPermission.class);
        if (annotation == null) {
            return true;
        }

        List<String> roleCodes = sysUserRoleService.listRoleCodesByUserId(CurrentUser.id());
        if (hasPermission(roleCodes, annotation.value())) {
            return true;
        }

        publishForbiddenAudit(handlerMethod, request, annotation.value());
        throw new BusinessException(ApiResponseConstant.FORBIDDEN.code(),
                "无权限执行该操作，需要权限点「" + annotation.value() + "」",
                "error.permission.denied", annotation.value());
    }

    /**
     * 403 越权审计：方法挂了 {@code @AuditLog} 才记（未挂注解的管理口径以注解为准），
     * before/after 均为 {@code null}。对象主键从 URI 模板变量取，缺失记 null。
     *
     * @param handlerMethod 目标方法
     * @param request       当前请求
     * @param permission    被拒的权限点
     */
    private void publishForbiddenAudit(HandlerMethod handlerMethod, HttpServletRequest request,
            String permission) {
        try {
            AuditLog auditLog = handlerMethod.getMethodAnnotation(AuditLog.class);
            if (auditLog == null) {
                return;
            }
            Operation operation = handlerMethod.getMethodAnnotation(Operation.class);
            String objectIdParam = auditLog.objectIdParam();
            Map<String, String> uriVariables =
                    (Map<String, String>) request.getAttribute(
                            HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
            String objectId = objectIdParam.isEmpty() || uriVariables == null
                    ? null : uriVariables.get(objectIdParam);

            eventPublisher.publishEvent(new AuditEvent(
                    MDC.get(TraceConstant.MDC_KEY),
                    auditLog.module(),
                    auditLog.action(),
                    operation != null ? operation.summary() : auditLog.action().name(),
                    auditLog.objectType(),
                    objectId,
                    null,
                    null,
                    false,
                    "无权限执行该操作，需要权限点「" + permission + "」",
                    currentUserId(),
                    currentUsername(),
                    clientIp(request),
                    request.getHeader("User-Agent"),
                    LocalDateTime.now()));
        } catch (Exception e) {
            // 审计失败不影响鉴权主流程
            log.warn("越权审计采集失败: {}", permission, e);
        }
    }

    /**
     * 当前登录用户主键，未登录或解析异常返回 null。
     *
     * @return 用户主键
     */
    private Long currentUserId() {
        try {
            return CurrentUser.id();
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
            Object extra = StpUtil.getExtra("username");
            return extra != null ? extra.toString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 客户端 IP：走网关时优先 X-Forwarded-For 第一个值。
     *
     * @param request 当前请求
     * @return 客户端 IP
     */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return forwarded != null && !forwarded.isBlank()
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
    }

    /**
     * 判定角色合集是否命中权限点。
     *
     * @param roleCodes  当前用户角色码列表
     * @param permission 所需权限点
     * @return 命中返回 {@code true}
     */
    private boolean hasPermission(List<String> roleCodes, String permission) {
        if (roleCodes.contains(RolePermission.ADMIN)) {
            return true;
        }
        return roleCodes.stream().anyMatch(role -> {
            List<String> owned = RolePermission.permissionsOf(role);
            return owned.contains(ALL_PERMISSIONS) || owned.contains(permission);
        });
    }
}
