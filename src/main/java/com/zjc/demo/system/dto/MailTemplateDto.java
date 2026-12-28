package com.zjc.demo.system.dto;

import com.zjc.demo.common.constant.system.MailContentType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 邮件模板新增 / 修改入参。
 *
 * <p>
 * {@code params} 用结构化 {@link MailParamDef} 列表而不是裸 JSON 字符串——
 * 表单化编辑参数契约，服务端序列化后落 jsonb；序列化失败（不可能，结构化对象）
 * 或反序列化异常在查询侧兜底为空列表。
 *
 * @author jiancai.zhong
 */
@Schema(description = "邮件模板新增/修改入参")
public record MailTemplateDto(

        @Schema(description = "业务代码，如 WELCOME / VERIFY_CODE")
        @NotBlank(message = "{validation.mail.code.blank}")
        @Size(max = 64, message = "{validation.mail.code.size}")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "{validation.mail.code.pattern}")
        String templateCode,

        @Schema(description = "主题模板，支持 ${param} 变量")
        @NotBlank(message = "{validation.mail.subject.blank}")
        @Size(max = 255, message = "{validation.mail.subject.size}")
        String subject,

        @Schema(description = "正文模板，Thymeleaf 语法")
        @NotBlank(message = "{validation.mail.content.blank}")
        String content,

        @Schema(description = "正文类型：0 纯文本 / 1 HTML")
        Integer contentType,

        @Schema(description = "参数声明：发送时 required 缺失、未声明 key 多传都会被拒绝")
        List<@Valid MailParamDef> params,

        @Schema(description = "是否启用：0 停用 / 1 启用")
        @Min(value = 0, message = "{validation.mail.enabled.invalid}")
        @Max(value = 1, message = "{validation.mail.enabled.invalid}")
        Integer enabled,

        @Schema(description = "备注")
        @Size(max = 500, message = "{validation.mail.remark.size}")
        String remark) {

    /**
     * 正文类型默认 HTML；非法取值在 Service 层用 {@link MailContentType#isValid} 拒绝。
     *
     * @return 正文类型，未传返回 1（HTML）
     */
    public int effectiveContentType() {
        return contentType == null ? MailContentType.HTML.getValue() : contentType;
    }
}
