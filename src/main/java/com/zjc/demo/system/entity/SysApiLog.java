package com.zjc.demo.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zjc.demo.common.entity.BaseEntity;
import com.zjc.demo.core.typehandler.PgJsonbTypeHandler;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 接口调用日志：每次进入业务 Controller 的 HTTP 请求一条，由 WebLogAspect 采集、
 * SysLogRecorder 异步落库。JSON 列在采集阶段已完成脱敏与截断。
 *
 * <p>
 * 逻辑删除字段仅供 BaseEntity 对齐，日志行不删；排障与统计以 {@code requestTime} 为准，
 * {@code createTime} 是异步入库时间，两者语义不同。
 *
 * @author jiancai.zhong
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sys_api_log", autoResultMap = true)
public class SysApiLog extends BaseEntity {

    /**
     * 链路追踪 ID，与 sys_error_log 同请求同值，靠它关联。
     */
    private String traceId;

    /**
     * 模块名，从 controller 包名推导（system / jasypt）。
     */
    private String module;

    /**
     * 操作描述，取 {@code @Operation(summary)}，无注解用「类名.方法名」兜底。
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
     * 原始 query string，超长截断。
     */
    private String requestQuery;

    /**
     * 请求头 JSON，Authorization / Cookie 等敏感头打码后全量记录。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String requestHeaders;

    /**
     * 请求体 JSON，脱敏 + 超 8KB 截断。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String requestBody;

    /**
     * 响应体 JSON，脱敏 + 超 8KB 截断；异常路径拿不到响应体时为 null。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String responseBody;

    /**
     * HTTP 状态码。
     */
    private Integer httpStatus;

    /**
     * 响应体业务 code，与本仓库 code = HTTP 的约定一致；拿不到响应体时为 null。
     */
    private Integer bizCode;

    /**
     * 请求是否成功。
     */
    private Boolean success;

    /**
     * 客户端 IP。
     */
    private String clientIp;

    /**
     * User-Agent。
     */
    private String userAgent;

    /**
     * 耗时毫秒；未进切面的请求（如拦截器 401）为 null。
     */
    private Integer costMs;

    /**
     * 操作人主键，未登录为 null。
     */
    private Long userId;

    /**
     * 操作人登录名（登录时写入 JWT extra），未登录为 null。
     */
    private String username;

    /**
     * 请求到达时间：异步落库有排队延迟，统计与排障以本字段为准。
     */
    private LocalDateTime requestTime;
}
