package com.zjc.demo.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 邮件模板参数声明：模板需要哪些变量、是否必填。
 *
 * <p>
 * 存 {@code sys_mail_template.params}（jsonb）。发送时 {@code MailParamValidator}
 * 按声明校验入参：{@code required} 缺失拒绝，传入未声明 key 也拒绝。
 *
 * @param name     参数名，模板里 {@code ${name}} 引用
 * @param desc     参数用途说明（管理界面展示用）
 * @param required 是否必填
 * @author jiancai.zhong
 */
public record MailParamDef(

        @NotBlank(message = "{validation.mail.param.name.blank}")
        @Size(max = 64, message = "{validation.mail.param.name.size}")
        String name,

        @Size(max = 200, message = "{validation.mail.param.desc.size}")
        String desc,

        boolean required) {
}
