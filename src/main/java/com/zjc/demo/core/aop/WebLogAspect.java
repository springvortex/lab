package com.zjc.demo.core.aop;

import cn.dev33.satoken.stp.StpUtil;
import com.zjc.demo.common.constant.web.TraceConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.log.ApiAccessEvent;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Web 接口日志切面：记录 {@code @RestController} 方法的入参、耗时与返回值，并把访问
 * 数据发布成 {@link ApiAccessEvent}，由 SysLogRecorder 异步落库 sys_api_log。
 *
 * <p>
 * 敏感数据两层处理：本切面按字段名把 JSON 里的 password、phone 等值整体打码（结构化数据的
 * 主防线）；自由文本里的手机号、身份证、银行卡由 logback 的 {@code %desensitize} 转换器
 * 兜底（{@code LogDesensitizeConverter}）。异常堆栈不经过任何脱敏，别把敏感数据塞进异常消息。
 *
 * <p>
 * 文件日志与落库用两条截断线：控制台 {@link #MAX_LOG_LENGTH}（2000）防刷屏，
 * 数据库 {@link #MAX_DB_LENGTH}（8KB）防大报文撑爆 jsonb 列。
 * 模块名 / 操作描述 / 出入参快照会写进请求属性，GlobalExceptionHandler 发报错事件时直接复用。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Aspect
@Component
public class WebLogAspect {

    /**
     * 请求属性 key：模块名，供 GlobalExceptionHandler 发报错事件时复用。
     */
    public static final String ATTR_MODULE = "webLog.module";

    /**
     * 请求属性 key：操作描述。
     */
    public static final String ATTR_OPERATION = "webLog.operation";

    /**
     * 请求属性 key：出入参快照 JSON（已脱敏），报错日志复现用。
     */
    public static final String ATTR_REQUEST_PARAMS = "webLog.requestParams";

    /**
     * 入参 / 返回值文件日志最大长度，超出部分截断
     */
    private static final int MAX_LOG_LENGTH = 2000;
    /**
     * jsonb 落库的超长改写上限（8KB），防止大报文撑爆 jsonb 列与慢 SQL。
     * jsonb 列不能像 varchar 那样字符串截断——截断后的 JSON 不再合法，库端直接报错
     */
    private static final int MAX_DB_LENGTH = 8192;
    /**
     * User-Agent 落库截断长度
     */
    private static final int MAX_USER_AGENT_LENGTH = 512;
    /**
     * query string 落库截断长度
     */
    private static final int MAX_QUERY_LENGTH = 1024;
    /**
     * 堆栈文本落库截断长度
     */
    private static final int MAX_STACK_LENGTH = 32768;
    /**
     * 上下文信息不可用时的占位符
     */
    private static final String NOT_AVAILABLE = "N/A";
    /**
     * JSON 序列化中的 null 字面量
     */
    private static final String NULL_VALUE = "null";
    /**
     * 需要整体打码的敏感字段名，命中即把值替换为 ***。key 不区分大小写
     */
    private static final Pattern SENSITIVE_JSON_KEY = Pattern.compile(
            "(\"(?:password|passwd|pwd|phone|mobile|idCard|idNo|bankCard|cvv|secret|token"
                    + "|accessToken|authorization|cookie)\"\\s*:\\s*\")[^\"]*(\")",
            Pattern.CASE_INSENSITIVE);
    /**
     * 敏感值打码后的占位符
     */
    private static final String MASKED = "***";
    /**
     * 不落接口日志的 URI 前缀：探针、文档与静态资源，量高频低价值。切面按
     * {@code @within(RestController)} 切入，这些路径通常本就不进切面，清单是防御性的。
     */
    private static final String[] EXCLUDED_URI_PREFIXES = {
            "/actuator", "/v3/api-docs", "/swagger-ui", "/doc.html", "/webjars", "/favicon.ico", "/error"};
    /**
     * 应用名前缀，module 取 com.zjc.demo 后的第一段包名
     */
    private static final String PACKAGE_PREFIX = "com.zjc.demo.";

    @Resource
    private JsonMapper jsonMapper;

    /**
     * 事件发布器，把访问数据交给 SysLogRecorder 异步落库。
     */
    @Resource
    private ApplicationEventPublisher eventPublisher;

    /**
     * 匹配所有 {@code @RestController} 类的公共方法。
     */
    @Pointcut("@within(org.springframework.web.bind.annotation.RestController)")
    public void controllerPointcut() {
    }

    /**
     * 环绕增强：记录请求入参、耗时与返回值，并把访问数据异步落库，异常原样向上抛出。
     *
     * <p>
     * 异常路径的 httpStatus 取不到全局处理器最终写入的状态码，按异常类型推断：
     * BusinessException 用业务 code（= HTTP 码）、ErrorResponseException 用自带状态码、
     * 其余按 500；精确状态与堆栈见 sys_error_log，两表以 trace_id 关联。
     *
     * @param joinPoint 连接点
     * @return 目标方法的返回值
     * @throws Throwable 目标方法抛出的异常
     */
    @Around("controllerPointcut()")
    public Object logAround(ProceedingJoinPoint joinPoint) throws Throwable {
        HttpServletRequest request = getRequest();
        String httpMethod = request != null ? request.getMethod() : NOT_AVAILABLE;
        String uri = request != null ? request.getRequestURI() : NOT_AVAILABLE;
        String target = joinPoint.getTarget().getClass().getSimpleName() + "." + joinPoint.getSignature().getName()
                + "()";

        boolean excluded = request == null || isExcluded(uri);
        if (!excluded) {
            // 模块与出入参快照先写进请求属性：异常离开切面后由 GlobalExceptionHandler 发报错事件时复用
            String module = deriveModule(joinPoint);
            request.setAttribute(ATTR_MODULE, module);
            request.setAttribute(ATTR_OPERATION, deriveOperation(joinPoint));
            request.setAttribute(ATTR_REQUEST_PARAMS, buildRequestParams(request, joinPoint.getArgs()));
        }

        log.info("==> {} {} | {} | args={}", httpMethod, uri, target,
                truncate(formatArgs(joinPoint.getArgs())));

        long startTime = System.currentTimeMillis();
        LocalDateTime requestTime = LocalDateTime.now();
        try {
            Object result = joinPoint.proceed();
            long costTime = System.currentTimeMillis() - startTime;
            log.info("<== {} {} | {} | cost={}ms | result={}", httpMethod, uri, target, costTime, formatResult(result));
            if (!excluded) {
                publishAccessEvent(joinPoint, request, requestTime, costTime, result, null);
            }
            return result;
        } catch (Throwable e) {
            long costTime = System.currentTimeMillis() - startTime;
            if (e instanceof BusinessException) {
                log.warn("<== {} {} | {} | cost={}ms | businessError={}", httpMethod, uri, target, costTime,
                        e.getMessage());
            } else {
                log.error("<== {} {} | {} | cost={}ms | error={}", httpMethod, uri, target, costTime, e.getMessage(),
                        e);
            }
            if (!excluded) {
                publishAccessEvent(joinPoint, request, requestTime, costTime, null, e);
            }
            throw e;
        }
    }

    /**
     * 判断 URI 是否命中不落库的排除前缀。
     *
     * @param uri 请求路径
     * @return 命中返回 true
     */
    private boolean isExcluded(String uri) {
        if (!StringUtils.hasText(uri)) {
            return false;
        }
        for (String prefix : EXCLUDED_URI_PREFIXES) {
            if (uri.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 推导模块名：{@code com.zjc.demo.system.controller} → {@code system}；
     * 结构外的包退化为完整包名。
     *
     * @param joinPoint 连接点
     * @return 模块名
     */
    private String deriveModule(ProceedingJoinPoint joinPoint) {
        String packageName = joinPoint.getTarget().getClass().getPackageName();
        if (!packageName.startsWith(PACKAGE_PREFIX)) {
            return packageName;
        }
        return packageName.substring(PACKAGE_PREFIX.length()).split("\\.")[0];
    }

    /**
     * 推导操作描述：优先 {@code @Operation(summary)}，无注解用「类名.方法名」兜底。
     *
     * @param joinPoint 连接点
     * @return 操作描述
     */
    private String deriveOperation(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        Operation operation = method.getAnnotation(Operation.class);
        if (operation != null && StringUtils.hasText(operation.summary())) {
            return operation.summary();
        }
        return signature.getDeclaringType().getSimpleName() + "." + method.getName();
    }

    /**
     * 请求头序列化：多值头取第一个值，敏感头（Authorization / Cookie 等）打码后全量记录。
     *
     * @param request 当前请求
     * @return 打码后的请求头 JSON，序列化失败返回 null
     */
    private String buildHeadersJson(HttpServletRequest request) {
        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            headers.put(name, request.getHeader(name));
        }
        try {
            return jsonbSafe(maskSensitiveValues(jsonMapper.writeValueAsString(headers)));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 出入参快照（报错日志复现用）：query 与 body 合并为一个 JSON 对象，body 经
     * {@link #formatArgs} 产出恒为合法 JSON，直接解析回结构化节点——jsonb 里 body 保持
     * 对象 / 数组形态，可直接按键查询；整体超长经 {@link #jsonbSafe} 改写。
     *
     * @param request 当前请求
     * @param args    入参数组
     * @return 快照 JSON，序列化失败返回 null
     */
    private String buildRequestParams(HttpServletRequest request, Object[] args) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("query", request.getQueryString());
        try {
            params.put("body", jsonMapper.readTree(formatArgs(args)));
        } catch (Exception e) {
            params.put("body", null);
        }
        try {
            return jsonbSafe(maskSensitiveValues(jsonMapper.writeValueAsString(params)));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 组装并发布访问事件；事件携带的数据均已脱敏截断，落库交给 SysLogRecorder。
     *
     * @param joinPoint   连接点
     * @param request     当前请求，非 HTTP 场景为 null
     * @param requestTime 请求到达时间
     * @param costTime    耗时毫秒
     * @param result      返回值，异常路径为 null
     * @param error       异常，成功路径为 null
     */
    private void publishAccessEvent(ProceedingJoinPoint joinPoint, HttpServletRequest request,
            LocalDateTime requestTime, long costTime, Object result, Throwable error) {
        int httpStatus;
        Integer bizCode;
        String responseBody = null;
        boolean success;
        if (error != null) {
            // 异常路径拿不到全局处理器最终写的状态码，按异常类型推断，精确状态见 sys_error_log
            httpStatus = resolveStatusOnException(error);
            bizCode = httpStatus;
            success = false;
        } else {
            HttpServletResponse response = getResponse();
            httpStatus = response != null ? response.getStatus() : 200;
            bizCode = result instanceof ApiResponse<?> api ? api.getCode() : null;
            responseBody = jsonbSafe(formatObject(result));
            success = httpStatus < 400 && (bizCode == null || bizCode < 400);
        }

        eventPublisher.publishEvent(new ApiAccessEvent(
                MDC.get(TraceConstant.MDC_KEY),
                (String) request.getAttribute(ATTR_MODULE),
                (String) request.getAttribute(ATTR_OPERATION),
                request.getMethod(),
                request.getRequestURI(),
                truncate(request.getQueryString(), MAX_QUERY_LENGTH),
                buildHeadersJson(request),
                jsonbSafe(formatArgs(joinPoint.getArgs())),
                responseBody,
                httpStatus,
                bizCode,
                success,
                clientIp(request),
                truncate(request.getHeader("User-Agent"), MAX_USER_AGENT_LENGTH),
                costTime,
                currentUserId(),
                currentUsername(),
                requestTime));
    }

    /**
     * 异常路径的 HTTP 状态码推断：BusinessException 用业务 code（本仓库 code = HTTP），
     * ErrorResponseException 用自带状态码，其余按 500。
     *
     * @param error 目标方法抛出的异常
     * @return 推断的状态码
     */
    private int resolveStatusOnException(Throwable error) {
        if (error instanceof BusinessException business) {
            return business.getCode();
        }
        if (error instanceof ErrorResponseException response) {
            return response.getStatusCode().value();
        }
        return 500;
    }

    /**
     * 当前登录用户主键，未登录或 token 解析异常返回 null。任何异常都不阻断主请求。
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
     * 当前登录用户名：登录时写入 JWT extra（见 SaTokenAuthConfig.USERNAME_EXTRA），
     * 未登录或解析异常返回 null。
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
     * 取客户端 IP：走网关时优先 X-Forwarded-For 的第一个值，否则取直连地址。
     *
     * @param request 当前请求
     * @return 客户端 IP
     */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return StringUtils.hasText(forwarded) ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
    }

    /**
     * 从当前线程上下文获取请求，非 HTTP 调用返回 {@code null}。
     *
     * @return 当前请求
     */
    private HttpServletRequest getRequest() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs != null ? attrs.getRequest() : null;
    }

    /**
     * 从当前线程上下文获取响应，非 HTTP 调用返回 {@code null}。
     *
     * @return 当前响应
     */
    private HttpServletResponse getResponse() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs != null ? attrs.getResponse() : null;
    }

    /**
     * 入参格式化为 JSON 数组。每个参数先经 {@link #toLoggable} 转成「确定可序列化」的值
     * （结构化节点或占位字符串），再整体序列化——产出恒为合法 JSON，jsonb 列可直接接收。
     *
     * <p>
     * 历史实现用 StringBuilder 手工拼接各元素的 JSON 文本，占位符是裸类名（无引号），
     * 混入 HttpServletRequest 之类的参数就拼出非法 JSON，落库被 PG 拒绝。
     *
     * @param args 入参数组
     * @return 合法的 JSON 数组文本
     */
    String formatArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return "[]";
        }
        List<Object> loggable = new ArrayList<>(args.length);
        for (Object arg : args) {
            loggable.add(toLoggable(arg));
        }
        try {
            return maskSensitiveValues(jsonMapper.writeValueAsString(loggable));
        } catch (Exception e) {
            return "[]";
        }
    }

    /**
     * 单个入参转成「确定可被 Jackson 序列化」的日志值：
     * 常规对象序列化为结构化节点（保留 jsonb 可查询形态）；HttpServletRequest / Response、
     * MultipartFile、BindingResult 等 web 框架对象不可序列化，占位为类名字符串；
     * 序列化仍失败的对象退化为「类名@hash」占位字符串。
     *
     * <p>
     * 包可见以便单测直接验证占位与结构化行为。
     *
     * @param obj 待格式化的对象
     * @return 结构化节点、占位字符串或 null
     */
    Object toLoggable(Object obj) {
        if (obj == null) {
            return null;
        }
        if (obj instanceof HttpServletRequest || obj instanceof HttpServletResponse
                || obj instanceof MultipartFile || obj instanceof BindingResult) {
            return obj.getClass().getSimpleName();
        }
        try {
            // 先单对象序列化再解析回节点：序列化失败的爆炸半径限定在单个参数
            return jsonMapper.readTree(jsonMapper.writeValueAsString(obj));
        } catch (Exception e) {
            return obj.getClass().getSimpleName() + "@" + Integer.toHexString(obj.hashCode());
        }
    }

    /**
     * 把 JSON 里敏感字段的值整体替换为 {@code ***}，key 不区分大小写。
     *
     * @param json 序列化后的 JSON 文本，可为 {@code null}
     * @return 打码后的 JSON 文本
     */
    static String maskSensitiveValues(String json) {
        if (json == null || json.isEmpty()) {
            return json;
        }
        return SENSITIVE_JSON_KEY.matcher(json).replaceAll("$1" + MASKED + "$2");
    }

    /**
     * 返回值格式化，超长截断。
     *
     * @param result 返回值
     * @return 截断后的 JSON 字符串
     */
    private String formatResult(Object result) {
        if (result == null) {
            return NULL_VALUE;
        }
        return truncate(formatObject(result));
    }

    /**
     * 超长截断，入参与返回值共用 {@link #MAX_LOG_LENGTH} 上限，防止大 payload 刷爆 info 日志。
     *
     * @param json 原文
     * @return 截断后的文本
     */
    private String truncate(String json) {
        return json.length() > MAX_LOG_LENGTH ? json.substring(0, MAX_LOG_LENGTH) + "...(truncated)" : json;
    }

    /**
     * 通用截断，null 原样返回。
     *
     * @param text 原文
     * @param max  最大长度
     * @return 截断后的文本
     */
    private String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max) + "...(truncated)";
    }

    /**
     * 单个对象序列化为合法 JSON 值文本：null → {@code null}；HttpServletRequest / Response、
     * MultipartFile、BindingResult 等 web 框架对象与序列化失败的对象占位为「带引号的类名
     * 字符串」——jsonb 列接收的必须是合法 JSON，裸类名占位会让整行落库被 PG 拒绝。
     *
     * <p>
     * 调用方：返回值落库（response_body）与文件日志（formatResult）。
     *
     * @param obj 待格式化的对象
     * @return 合法的 JSON 值文本
     */
    private String formatObject(Object obj) {
        if (obj == null) {
            return NULL_VALUE;
        }
        if (obj instanceof HttpServletRequest || obj instanceof HttpServletResponse
                || obj instanceof MultipartFile || obj instanceof BindingResult) {
            return "\"" + obj.getClass().getSimpleName() + "\"";
        }
        try {
            return maskSensitiveValues(jsonMapper.writeValueAsString(obj));
        } catch (Exception e) {
            return "\"" + obj.getClass().getSimpleName() + "@" + Integer.toHexString(obj.hashCode()) + "\"";
        }
    }

    /**
     * jsonb 落库的安全化：合法 JSON 且长度在 {@link #MAX_DB_LENGTH} 内原样返回；超长不能像
     * varchar 那样字符串截断（截断后的 JSON 不合法，PG 会整行拒绝），改写为合法的截断标记
     * 对象 {@code {"truncated":true,"length":...,"preview":"..."}}，preview 是原文前 1/4。
     *
     * @param json 已脱敏的 JSON 文本，可为 {@code null}
     * @return 合法且长度可控的 JSON 文本
     */
    String jsonbSafe(String json) {
        if (json == null || json.length() <= MAX_DB_LENGTH) {
            return json;
        }
        try {
            return jsonMapper.writeValueAsString(Map.of(
                    "truncated", true,
                    "length", json.length(),
                    "preview", json.substring(0, MAX_DB_LENGTH / 4)));
        } catch (Exception e) {
            return null;
        }
    }
}
