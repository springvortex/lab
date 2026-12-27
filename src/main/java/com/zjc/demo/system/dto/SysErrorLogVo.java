package com.zjc.demo.system.dto;

import com.zjc.demo.system.entity.SysErrorLog;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 报错日志的列表视图——sys_error_log 对外的白名单。
 *
 * <p>
 * 刻意缺失的列：{@code stackTrace}（单条可达 32KB）、{@code requestParams}、
 * {@code serverInfo}（主机/IP/线程）——不进列表契约，走详情接口。
 * 审计五件套不在契约里；由 {@code SysLogConverter} 编译期映射。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysErrorLogVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String traceId;

    private String module;

    private String operation;

    private String requestUri;

    private String requestMethod;

    private String clientIp;

    private Long userId;

    private String username;

    /**
     * 报错来源：SYSTEM（系统 5xx）/ SECURITY（403、429 等安全类）。
     */
    private String errorSource;

    /**
     * 异常类名，TOP 错误统计的聚合维度之一。
     */
    private String errorType;

    private Integer errorCode;

    private Integer httpStatus;

    private String errorMessage;

    private LocalDateTime errorTime;
}
