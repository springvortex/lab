package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 附件引用：发送记录里 jsonb 存的附件快照。
 *
 * <p>
 * {@code path} 是上传接口返回的 URL（{@code /api/files/...}），重发时按它换算磁盘路径；
 * {@code name} 是展示名 / SMTP 附件名。
 *
 * @param name 附件展示名（含扩展名）
 * @param path 上传接口返回的 URL 路径
 * @param size 字节数
 * @author jiancai.zhong
 */
@Schema(description = "邮件附件引用")
public record MailAttachmentRef(

        @Schema(description = "附件展示名")
        String name,

        @Schema(description = "上传接口返回的 URL 路径")
        String path,

        @Schema(description = "字节数")
        Long size) {
}
