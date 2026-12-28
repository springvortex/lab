package com.zjc.demo.core.exception;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.stp.StpUtil;
import com.zjc.demo.core.security.CurrentUser;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.constant.web.TraceConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.core.aop.WebLogAspect;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import com.zjc.demo.core.log.ApiAccessEvent;
import com.zjc.demo.core.log.ErrorReportEvent;
import lombok.extern.slf4j.Slf4j;
import org.springdoc.api.OpenApiResourceNotFoundException;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 全局异常处理器。响应体的 {@code code} 与 HTTP 状态码保持一致，全部通过
 * {@link ApiResponse#toResponseEntity()} 返回。
 *
 * <p>
 * 只能拦截 DispatcherServlet 之后抛出的异常：Filter、{@link Error}、异步线程里的异常都不经过这里。
 *
 * @author jiancai.zhong
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 多条校验错误信息的拼接分隔符。
     */
    private static final String ERROR_DELIMITER = "; ";

    /**
     * 落库的异常消息截断长度。
     */
    private static final int MAX_MESSAGE_LENGTH = 2048;

    /**
     * 落库的堆栈截断长度，防止极端循环堆栈撑爆 text 列。
     */
    private static final int MAX_STACK_LENGTH = 32768;

    /**
     * 主机名，静态解析一次（DNS 反查可能很慢），失败记 unknown。
     */
    private static final String HOST_NAME = resolveHostName();

    /**
     * 事件发布器：把报错与拦截器 401 的访问数据交给 SysLogRecorder 异步落库。
     */
    @Resource
    private ApplicationEventPublisher eventPublisher;

    /**
     * JSON 序列化：报错日志的主机信息。
     */
    @Resource
    private JsonMapper jsonMapper;

    /**
     * 国际化消息源（messages*.properties）：响应文案按请求 Accept-Language 解析，key 约定见消息文件头。
     */
    @Resource
    private MessageSource messageSource;

    /**
     * 不记日志的静态资源路径名单。浏览器和爬虫会自动请求这些文件，记 WARN 只会淹没真正的错误。
     */
    private static final String[] IGNORED_RESOURCE_PATHS = {
            // 浏览器标签页图标，所有现代浏览器都会自动请求
            "favicon.ico",
            // iOS Safari 添加到主屏时请求的图标
            "apple-touch-icon.png",
            // 旧版 iOS 的兼容写法
            "apple-touch-icon-precomposed.png"};

    /**
     * 判断资源路径是否属于「不记日志」的名单，比较前去掉前导斜杠。
     *
     * @param resourcePath 资源路径，可能为 {@code null}
     * @return 命中忽略名单返回 {@code true}
     */
    private static boolean isIgnoredResource(String resourcePath) {
        if (resourcePath == null) {
            return false;
        }
        String normalizedPath = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
        for (String ignoredPath : IGNORED_RESOURCE_PATHS) {
            if (ignoredPath.equals(normalizedPath)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 业务异常，透传异常自身的错误码；消息按 {@code messageKey} 走国际化，未带 key 的直接透出原文。
     *
     * @param e 业务异常
     * @return 失败响应
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException e) {
        log.warn("业务异常: code={}, message={}", e.getCode(), e.getMessage());
        // 403 越权/禁用、429 限流/锁定有安全审计价值，落 sys_error_log；400/401/404 属常规业务失败不落
        if (e.getCode() == ApiResponseConstant.FORBIDDEN.code()
                || e.getCode() == ApiResponseConstant.TOO_MANY_REQUESTS.code()) {
            publishError(e, ErrorReportEvent.SOURCE_SECURITY, e.getCode(), e.getCode());
        }
        // 响应文案按请求语言解析；日志与报错落库仍用原文，保持检索一致性
        String message = e.getMessageKey() != null
                ? i18n(e.getMessageKey(), e.getMessage(), e.getMessageArgs())
                : e.getMessage();
        return ApiResponse.<Void>failure(e.getCode(), message).toResponseEntity();
    }

    /**
     * Sa-Token 未登录（未携带 token、token 过期或校验失败）。
     *
     * <p>
     * 登录校验拦截器（见 SaTokenAuthConfig）抛出的 {@link NotLoginException} 统一翻译成 401，
     * 文案按异常类型细分（未携带 / 无效 / 过期 / 被踢下线），让被踢、被顶号的用户知道原因；
     * 文案不暴露校验细节，服务端日志仍记录原文供排查。
     *
     * @param e 未登录异常
     * @return 401 响应
     */
    @ExceptionHandler(NotLoginException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotLogin(NotLoginException e) {
        log.info("未登录访问: {}", e.getMessage());
        // 401 请求没进 WebLogAspect（切面只拦 Controller），补一条精简访问日志，未登录扫描行为才可追溯
        publishAccessForInterceptor(ApiResponseConstant.UNAUTHORIZED.code());
        String message = switch (e.getType()) {
            case NotLoginException.NOT_TOKEN -> i18n("error.token.missing", "未提供访问令牌，请先登录");
            case NotLoginException.INVALID_TOKEN -> i18n("error.token.invalid", "访问令牌无效，请重新登录");
            case NotLoginException.TOKEN_TIMEOUT -> i18n("error.token.expired", "登录已过期，请重新登录");
            case NotLoginException.BE_REPLACED, NotLoginException.KICK_OUT ->
                    i18n("error.token.kicked", "账号已在其他设备登录或被强制下线");
            default -> i18n(ApiResponseConstant.UNAUTHORIZED);
        };
        return ApiResponse.<Void>failure(ApiResponseConstant.UNAUTHORIZED.code(), message).toResponseEntity();
    }

    /**
     * {@code @RequestBody} 校验失败。
     *
     * @param e 参数校验异常
     * @return 400 响应，提示具体校验不通过的字段
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream().map(this::formatFieldError)
                .collect(Collectors.joining(ERROR_DELIMITER));
        log.warn("参数校验失败: {}", message);
        return ApiResponse.<Void>failure(ApiResponseConstant.PARAM_INVALID.code(), message).toResponseEntity();
    }

    /**
     * 表单参数校验失败（{@code @Validated} + 对象绑定）。
     *
     * @param e 参数绑定异常
     * @return 400 响应
     */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiResponse<Void>> handleBindException(BindException e) {
        String message = e.getBindingResult().getFieldErrors().stream().map(this::formatFieldError)
                .collect(Collectors.joining(ERROR_DELIMITER));
        log.warn("参数绑定失败: {}", message);
        return ApiResponse.<Void>failure(ApiResponseConstant.PARAM_INVALID.code(), message).toResponseEntity();
    }

    /**
     * {@code @Validated} + AOP 代理场景（多见于 Service 层入参校验）抛出的约束违反异常。
     *
     * @param e 约束违反异常
     * @return 400 响应
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(ConstraintViolationException e) {
        String message = e.getConstraintViolations().stream().map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.joining(ERROR_DELIMITER));
        log.warn("方法参数校验失败: {}", message);
        return ApiResponse.<Void>failure(ApiResponseConstant.PARAM_INVALID.code(), message).toResponseEntity();
    }

    /**
     * Controller 方法参数上的约束注解校验失败。Spring 6.1 起这类异常不再走
     * {@link ConstraintViolationException}，不单独处理就会被兜底成 500。
     *
     * @param e 方法参数校验异常
     * @return 400 响应
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodValidation(HandlerMethodValidationException e) {
        String message = e.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream().map(
                        error -> result.getMethodParameter().getParameterName() + ": " + error.getDefaultMessage()))
                .collect(Collectors.joining(ERROR_DELIMITER));
        log.warn("方法参数校验失败: {}", message);
        return ApiResponse.<Void>failure(ApiResponseConstant.PARAM_INVALID.code(), message).toResponseEntity();
    }

    /**
     * 缺少必填的 {@code @RequestParam}。
     *
     * @param e 缺少参数异常
     * @return 400 响应
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> handleMissingParam(MissingServletRequestParameterException e) {
        String message = i18n("error.param.missing", "缺少必填参数: " + e.getParameterName(), e.getParameterName());
        log.warn(message);
        return ApiResponse.<Void>failure(ApiResponseConstant.PARAM_INVALID.code(), message).toResponseEntity();
    }

    /**
     * 路径变量 / 查询参数类型不匹配（如 {@code /api/sys/users/abc} 但主键是 Long）。
     *
     * <p>
     * 没有这个 handler 时会落入兜底 500——客户端传错类型是 400 的锅，不是服务端故障。
     * 响应只给参数名与期望类型简名，异常细节留服务端日志。
     *
     * @param e 类型不匹配异常
     * @return 400 响应
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        String expected = e.getRequiredType() == null ? "未知" : e.getRequiredType().getSimpleName();
        String message = i18n("error.param.type", "参数类型错误: " + e.getName() + " 应为 " + expected,
                e.getName(), expected);
        log.warn("参数类型不匹配: name={}, requiredType={}, value={}", e.getName(), expected, e.getValue());
        return ApiResponse.<Void>failure(ApiResponseConstant.PARAM_INVALID.code(), message).toResponseEntity();
    }

    /**
     * 请求体无法解析（JSON 格式错误或缺失）。
     *
     * <p>
     * 响应给固定文案：{@code getMessage()} 可能带出内部类名与字段结构，细节只留服务端日志。
     *
     * @param e 消息解析异常
     * @return 400 响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败: {}", e.getMessage());
        return ApiResponse.<Void>failure(ApiResponseConstant.BAD_REQUEST.code(), i18n(ApiResponseConstant.BAD_REQUEST)).toResponseEntity();
    }

    /**
     * 请求体媒体类型不支持。
     *
     * @param e 媒体类型异常
     * @return 415 响应
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException e) {
        log.warn("不支持的请求体类型: {}", e.getContentType());
        return ApiResponse.<Void>failure(ApiResponseConstant.UNSUPPORTED_MEDIA_TYPE.code(), i18n(ApiResponseConstant.UNSUPPORTED_MEDIA_TYPE)).toResponseEntity();
    }

    /**
     * 客户端要求的响应类型无法产出（Accept 头不匹配）。
     *
     * @param e 媒体类型异常
     * @return 406 响应
     */
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException e) {
        log.warn("无法产出客户端要求的响应类型: {}", e.getMessage());
        return ApiResponse.<Void>failure(HttpStatus.NOT_ACCEPTABLE,
                i18n("error.406", "无法产出客户端要求的响应类型")).toResponseEntity();
    }

    /**
     * 请求路径不存在。命中忽略名单的（如 favicon）不记日志。
     *
     * @param e 资源未找到异常
     * @return 404 响应
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFound(NoResourceFoundException e) {
        String resourcePath = e.getResourcePath();
        if (isIgnoredResource(resourcePath)) {
            // 浏览器自动请求，属于正常行为，不记录日志
            return ApiResponse.<Void>failure(ApiResponseConstant.NOT_FOUND.code(), i18n(ApiResponseConstant.NOT_FOUND)).toResponseEntity();
        }
        log.warn("请求路径不存在: {}", resourcePath);
        return ApiResponse.<Void>failure(ApiResponseConstant.NOT_FOUND.code(), i18n(ApiResponseConstant.NOT_FOUND)).toResponseEntity();
    }

    /**
     * springdoc 的文档分组不存在。该异常只继承 RuntimeException，不单独处理会被兜底成 500。
     *
     * @param e 文档分组未找到异常
     * @return 404 响应
     */
    @ExceptionHandler(OpenApiResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleOpenApiResourceNotFound(OpenApiResourceNotFoundException e) {
        log.warn("接口文档分组不存在: {}", e.getMessage());
        return ApiResponse.<Void>failure(ApiResponseConstant.NOT_FOUND.code(), i18n(ApiResponseConstant.NOT_FOUND)).toResponseEntity();
    }

    /**
     * 请求方法不支持。
     *
     * @param e 方法不支持异常
     * @return 405 响应
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        log.warn("不支持的请求方法: {}", e.getMethod());
        return ApiResponse.<Void>failure(ApiResponseConstant.METHOD_NOT_ALLOWED.code(),
                i18n("error.405", "请求方法不支持: " + e.getMethod(), e.getMethod())).toResponseEntity();
    }

    /**
     * 异步请求处理超时。
     *
     * @param e 异步超时异常
     * @return 408 响应
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public ResponseEntity<ApiResponse<Void>> handleAsyncTimeout(AsyncRequestTimeoutException e) {
        log.warn("异步请求处理超时: {}", e.getMessage());
        return ApiResponse.<Void>failure(ApiResponseConstant.REQUEST_TIMEOUT.code(), i18n(ApiResponseConstant.REQUEST_TIMEOUT)).toResponseEntity();
    }

    /**
     * 上传文件超过限制。
     *
     * <p>
     * multipart 在进 Controller 之前就完成解析，超限必然到这里。注意 Tomcat 的
     * {@code server.tomcat.max-swallow-size}（pub 里配成比请求上限略大）决定超限后服务端还愿不愿意
     * 把请求体读完——读不完连接会被直接掐断，客户端就看不到这个 413。
     *
     * @param e 上传超限异常
     * @return 413 响应
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        log.warn("上传文件超过限制: {}", e.getMessage());
        return ApiResponse.<Void>failure(ApiResponseConstant.PAYLOAD_TOO_LARGE.code(), i18n(ApiResponseConstant.PAYLOAD_TOO_LARGE)).toResponseEntity();
    }

    /**
     * 框架自带状态码的异常（{@link ErrorResponseException} 及 {@link ResponseStatusException}），
     * 按异常状态码返回，4xx 记 WARN、5xx 记 ERROR 并隐藏细节。
     *
     * @param e 带状态码的框架异常
     * @return 与异常状态码一致的响应
     */
    @ExceptionHandler(ErrorResponseException.class)
    public ResponseEntity<ApiResponse<Void>> handleErrorResponse(ErrorResponseException e) {
        HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
        HttpStatus resolved = status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status;
        if (resolved.is5xxServerError()) {
            log.error("框架异常(状态码 {}): {}", resolved.value(), e.getMessage(), e);
            publishError(e, ErrorReportEvent.SOURCE_SYSTEM, e.getStatusCode().value(), resolved.value());
            return ApiResponse.<Void>failure(ApiResponseConstant.INTERNAL_ERROR.code(), i18n(ApiResponseConstant.INTERNAL_ERROR)).toResponseEntity();
        }
        // 4xx 属于调用方用法问题，把框架给出的具体原因透出去更有助于联调
        String detail = e.getBody().getDetail();
        String message = detail == null ? resolved.getReasonPhrase() : detail;
        log.warn("框架异常(状态码 {}): {}", resolved.value(), message);
        return ApiResponse.<Void>failure(resolved.value(), message).toResponseEntity();
    }

    /**
     * 兜底：未预期异常，堆栈只进服务端日志，不泄露给前端。
     *
     * @param e 未预期异常
     * @return 500 响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleException(Exception e) {
        log.error("未预期异常", e);
        publishError(e, ErrorReportEvent.SOURCE_SYSTEM, ApiResponseConstant.INTERNAL_ERROR.code(),
                ApiResponseConstant.INTERNAL_ERROR.code());
        return ApiResponse.<Void>failure(ApiResponseConstant.INTERNAL_ERROR.code(), i18n(ApiResponseConstant.INTERNAL_ERROR)).toResponseEntity();
    }

    /**
     * 发布报错事件（SYSTEM / SECURITY），由 SysLogRecorder 异步落库 sys_error_log。
     * 模块、操作描述、出入参快照从请求属性读取（WebLogAspect 已写入），拿不到时为 null。
     *
     * @param e          原始异常
     * @param source     报错来源：SOURCE_SYSTEM / SOURCE_SECURITY
     * @param errorCode  错误码：业务 code 或 500
     * @param httpStatus HTTP 状态码
     */
    private void publishError(Throwable e, String source, Integer errorCode, int httpStatus) {
        HttpServletRequest request = currentRequest();
        eventPublisher.publishEvent(new ErrorReportEvent(
                MDC.get(TraceConstant.MDC_KEY),
                requestAttribute(WebLogAspect.ATTR_MODULE),
                requestAttribute(WebLogAspect.ATTR_OPERATION),
                request != null ? request.getMethod() : null,
                request != null ? request.getRequestURI() : null,
                request != null ? CurrentUser.clientIp(request) : null,
                currentUserId(),
                currentUsername(),
                source,
                e.getClass().getName(),
                errorCode,
                httpStatus,
                truncate(e.getMessage(), MAX_MESSAGE_LENGTH),
                buildStackTrace(e),
                requestAttribute(WebLogAspect.ATTR_REQUEST_PARAMS),
                buildServerInfo(request),
                LocalDateTime.now()));
    }

    /**
     * 发布拦截器路径的访问事件：401 请求没进 WebLogAspect（切面只拦 Controller），
     * api_log 若无记录则未登录扫描行为完全不可见，这里补发一条精简访问日志。
     *
     * @param httpStatus HTTP 状态码（401）
     */
    private void publishAccessForInterceptor(int httpStatus) {
        HttpServletRequest request = currentRequest();
        eventPublisher.publishEvent(new ApiAccessEvent(
                MDC.get(TraceConstant.MDC_KEY),
                null,
                null,
                request != null ? request.getMethod() : null,
                request != null ? request.getRequestURI() : null,
                truncate(request != null ? request.getQueryString() : null, 1024),
                null,
                null,
                null,
                httpStatus,
                httpStatus,
                false,
                request != null ? CurrentUser.clientIp(request) : null,
                request != null ? request.getHeader("User-Agent") : null,
                null,
                currentUserId(),
                currentUsername(),
                LocalDateTime.now()));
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
     * 当前登录用户名（登录时写入 JWT extra），未登录或解析异常返回 null。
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
     * 当前请求，非 HTTP 场景（如定时任务里抛异常）返回 null。
     *
     * @return 当前请求
     */
    private HttpServletRequest currentRequest() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs != null ? attrs.getRequest() : null;
    }

    /**
     * 读请求属性（WebLogAspect 写入的模块 / 操作描述 / 出入参快照），无请求或无值返回 null。
     *
     * @param name 属性名
     * @return 属性值字符串
     */
    private String requestAttribute(String name) {
        HttpServletRequest request = currentRequest();
        Object value = request != null ? request.getAttribute(name) : null;
        return value != null ? value.toString() : null;
    }


    /**
     * 主机信息 JSON：主机名 + 本机地址 + 线程名，多实例排障定位用。
     *
     * @param request 当前请求
     * @return 主机信息 JSON，序列化失败返回 null
     */
    private String buildServerInfo(HttpServletRequest request) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("host", HOST_NAME);
        info.put("ip", request != null ? request.getLocalAddr() : null);
        info.put("thread", Thread.currentThread().getName());
        try {
            return jsonMapper.writeValueAsString(info);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 堆栈转文本，超长截断。
     *
     * @param e 异常
     * @return 堆栈文本
     */
    private String buildStackTrace(Throwable e) {
        StringWriter sw = new StringWriter();
        e.printStackTrace(new PrintWriter(sw));
        String stack = sw.toString();
        return truncate(stack, MAX_STACK_LENGTH);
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
     * 解析主机名，DNS 反查失败记 unknown。
     *
     * @return 主机名
     */
    private static String resolveHostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown";
        }
    }

    /**
     * 格式化字段校验错误为 "字段名: 错误信息"。
     *
     * @param fieldError 字段校验错误
     * @return 格式化后的错误描述
     */
    private String formatFieldError(FieldError fieldError) {
        return fieldError.getField() + ": " + fieldError.getDefaultMessage();
    }

    /**
     * 按常量取国际化消息：key 约定为 {@code error.<HTTP状态码>}，兜底常量自带的中文文案。
     *
     * @param constant 状态码常量
     * @param args     消息参数
     * @return 当前请求语言的消息
     */
    private String i18n(ApiResponseConstant constant, Object... args) {
        return i18n("error." + constant.code(), constant.message(), args);
    }

    /**
     * 按消息键取国际化文案，解析失败兜底原文。
     *
     * @param key      消息键（messages*.properties）
     * @param fallback 解析失败时的兜底文案
     * @param args     消息参数，填充 {@code {0}} 占位符
     * @return 当前请求语言的消息
     */
    private String i18n(String key, String fallback, Object... args) {
        try {
            return messageSource.getMessage(key, args, fallback, LocaleContextHolder.getLocale());
        } catch (Exception e) {
            return fallback;
        }
    }
}
