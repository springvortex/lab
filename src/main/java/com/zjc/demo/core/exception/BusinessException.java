package com.zjc.demo.core.exception;

import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.constant.web.ErrorCodeConstant;
import lombok.Getter;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/**
 * 业务异常，表示「可预期的业务失败」，由全局异常处理器按 WARN 记录一行文案、不打印堆栈。
 * 程序缺陷请抛其他运行时异常。
 *
 * <p>
 * {@code code} 就是 HTTP 状态码，取值必须是 100~599，否则响应兜底成 500。
 *
 * <p>
 * 国际化：{@code message} 是中文原文（日志、落库、i18n 解析失败的兜底），可选的
 * {@code messageKey} 指向 {@code resources/i18n/messages*.properties} 里的 key，全局异常
 * 处理器按请求 {@code Accept-Language} 解析后响应给调用方。key 约定见消息文件头部注释。
 *
 * @author jiancai.zhong
 */
@Getter
public class BusinessException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 8505723016403438176L;
    /**
     * 错误码，同时作为 HTTP 响应状态码。
     */
    private final int code;

    /**
     * 国际化消息键（messages*.properties），null 表示不参与 i18n、响应直接透出 message。
     */
    private final String messageKey;

    /**
     * 国际化消息参数，填充消息文件里 {@code {0} {1}} 占位符。
     */
    private final Object[] messageArgs;

    /**
     * 使用 {@link ErrorCodeConstant} 枚举构造（推荐）。
     *
     * @param errorCodeConstant 错误码枚举
     */
    public BusinessException(ErrorCodeConstant errorCodeConstant) {
        super(errorCodeConstant.message());
        this.code = errorCodeConstant.code();
        this.messageKey = null;
        this.messageArgs = null;
    }

    /**
     * 自定义提示信息，错误码默认 400。
     *
     * @param message 错误提示
     */
    public BusinessException(String message) {
        super(message);
        this.code = ApiResponseConstant.FAILURE.code();
        this.messageKey = null;
        this.messageArgs = null;
    }

    /**
     * 自定义错误码 + 提示信息。
     *
     * @param code    错误码（HTTP 状态码）
     * @param message 错误提示
     */
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
        this.messageKey = null;
        this.messageArgs = null;
    }

    /**
     * 以 {@link HttpStatus} 指定错误码，避免手写数字。
     *
     * @param status  HTTP 状态码
     * @param message 错误提示
     */
    public BusinessException(HttpStatus status, String message) {
        super(message);
        this.code = status.value();
        this.messageKey = null;
        this.messageArgs = null;
    }

    /**
     * 带国际化消息键的完整构造。
     *
     * @param code        错误码（HTTP 状态码）
     * @param message     中文原文：日志与落库文案、i18n 解析失败的兜底
     * @param messageKey  消息键（messages*.properties）
     * @param messageArgs 消息参数，可空
     */
    public BusinessException(int code, String message, String messageKey, Object... messageArgs) {
        super(message);
        this.code = code;
        this.messageKey = messageKey;
        this.messageArgs = messageArgs;
    }

}
