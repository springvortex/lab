package com.zjc.demo.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zjc.demo.common.entity.BaseEntity;
import com.zjc.demo.core.typehandler.PgJsonbTypeHandler;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 报错日志：只记「未预期异常 / 5xx」与「403、429 这类有安全价值的业务失败」，
 * 由 GlobalExceptionHandler 命中规则时发布事件、SysLogRecorder 异步落库。
 * 400/401/404 等常规业务失败不记，api_log 里已有全量请求。
 *
 * @author jiancai.zhong
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sys_error_log", autoResultMap = true)
public class SysErrorLog extends BaseEntity {

    /**
     * 链路追踪 ID，与 sys_api_log 同请求同值，靠它关联。
     */
    private String traceId;

    /**
     * 模块名，从请求属性读取（WebLogAspect 已写入）。
     */
    private String module;

    /**
     * 操作描述，从请求属性读取。
     */
    private String operation;

    /**
     * 请求路径。
     */
    private String requestUri;

    /**
     * HTTP 方法。
     */
    private String requestMethod;

    /**
     * 客户端 IP。
     */
    private String clientIp;

    /**
     * 操作人主键，未登录为 null。
     */
    private Long userId;

    /**
     * 操作人登录名，未登录为 null。
     */
    private String username;

    /**
     * 报错来源：SYSTEM（未预期异常 / 5xx）或 SECURITY（403 越权 / 429 限流锁定）。
     */
    private String errorSource;

    /**
     * 异常类全限定名，TOP 错误统计的聚合维度。
     */
    private String errorType;

    /**
     * 错误码：BusinessException 的 code，非业务异常为 500。
     */
    private Integer errorCode;

    /**
     * 返回给客户端的 HTTP 状态码。
     */
    private Integer httpStatus;

    /**
     * 异常消息，超长截断。
     */
    private String errorMessage;

    /**
     * 完整堆栈，只进库不进响应。
     */
    private String stackTrace;

    /**
     * 出入参快照 JSON，脱敏 + 截断后，复现用。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String requestParams;

    /**
     * 主机 / IP / 线程信息 JSON，多实例排障。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String serverInfo;

    /**
     * 异常发生时间：异步落库有排队延迟，语义区别于 createTime（入库时间）。
     */
    private LocalDateTime errorTime;
}
