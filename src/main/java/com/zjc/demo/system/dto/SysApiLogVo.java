package com.zjc.demo.system.dto;

import com.zjc.demo.system.entity.SysApiLog;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 接口调用日志的列表视图——sys_api_log 对外的白名单。
 *
 * <p>
 * 刻意缺失的列：{@code requestHeaders / requestBody / responseBody}——三个大字段
 * （入库前已脱敏、单条最大 8KB）不进列表契约，避免一页 10 条把响应撑大；
 * 需要看原文走详情接口（{@code SysApiLogDetailVo}）。审计五件套同样不在契约里。
 * 由 {@code SysLogConverter} 编译期映射，Entity 新增字段不会自动泄漏。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysApiLogVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String traceId;

    private String module;

    private String operation;

    private String requestUri;

    private String requestMethod;

    private String requestQuery;

    /**
     * HTTP 状态码，与响应体的 code 一致。
     */
    private Integer httpStatus;

    /**
     * 业务码，当前实现与 httpStatus 相同。
     */
    private Integer bizCode;

    private Boolean success;

    private String clientIp;

    private String userAgent;

    /**
     * 耗时毫秒数。
     */
    private Integer costMs;

    private Long userId;

    private String username;

    private LocalDateTime requestTime;
}
