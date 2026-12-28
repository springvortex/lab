package com.zjc.demo.system.dto;

import java.io.Serial;
import lombok.Getter;
import lombok.Setter;

/**
 * 操作审计日志详情视图：在列表视图上补 before / after 快照原文。
 *
 * <p>
 * 快照内容是脱敏后的 JSON（update 为变更字段对，create / delete 为全量）；
 * 邮件模板对象的 content 大字段在快照提供方就已剔除，不会出现在这里。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysAuditLogDetailVo extends SysAuditLogVo {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 变更前快照 JSON（UPDATE 变更字段对 / DELETE 全量），未变更或 KICK 为 null。
     */
    private String beforeData;

    /**
     * 变更后快照 JSON（UPDATE 变更字段对 / CREATE 全量），未变更或 KICK 为 null。
     */
    private String afterData;
}
