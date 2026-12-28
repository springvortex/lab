package com.zjc.demo.system.dto;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 操作审计日志列表视图：不含 before_data / after_data 大字段，
 * 变更详情走 {@link SysAuditLogDetailVo}。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysAuditLogVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    private String traceId;

    private String module;

    /**
     * 动作类型名（CREATE / UPDATE / DELETE / KICK）。
     */
    private String action;

    private String operation;

    private String objectType;

    private String objectId;

    /**
     * 1 成功 / 0 失败（越权尝试、非法操作同样记录）。
     */
    private Integer success;

    private String errorMessage;

    private String username;

    private Long userId;

    private String clientIp;

    private String userAgent;

    private LocalDateTime createTime;
}
