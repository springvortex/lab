package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * 邮件发送入参：模板代码 + 收件人（支持抄送 / 密送）+ 模板参数 + 附件。
 *
 * <p>
 * 收件人是 {@code List<String>}（元素级 {@code @Email}），服务端拼成逗号分隔落库；
 * {@code params} 的 key 集合必须与模板声明完全一致，校验在 {@code MailParamValidator}；
 * {@code attachments} 传上传接口返回的 URL 路径（{@code /api/files/...}），
 * 服务端换算磁盘路径读取并校验大小上限。
 *
 * @author jiancai.zhong
 */
@Schema(description = "邮件发送入参")
public record MailSendDto(

        @Schema(description = "模板业务代码")
        @NotBlank(message = "{validation.mail.code.blank}")
        String templateCode,

        @Schema(description = "收件人列表")
        @NotEmpty(message = "{validation.mail.to.required}")
        List<@Email(message = "{validation.email.format}") String> to,

        @Schema(description = "抄送列表，可空")
        List<@Email(message = "{validation.email.format}") String> cc,

        @Schema(description = "密送列表，可空")
        List<@Email(message = "{validation.email.format}") String> bcc,

        @Schema(description = "模板参数，key 集合必须与模板声明完全一致")
        Map<String, Object> params,

        @Schema(description = "附件：上传接口返回的 URL 路径")
        List<String> attachments,

        @Schema(description = "是否异步发送：默认 true（落 PENDING 后投递）；false 时同步等待 SMTP 结果")
        Boolean async) {
}
