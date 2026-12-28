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
 * <p>
 * {@code secret} 声明敏感参数（验证码 / 临时密码等）：渲染时使用原值，
 * 落库快照在记录终态 SENT 后掩码，记录详情出口一律掩码——重试链路不受影响
 * （PENDING / FAILED 保留原值），密文不进终态数据。
 *
 * @param name     参数名，模板里 {@code ${name}} 引用
 * @param desc     参数用途说明（管理界面展示用）
 * @param required 是否必填
 * @param secret   是否敏感参数（落库与详情出口掩码）；对象类型承载——旧声明
 *                 JSON 缺该键时为 null，Jackson 3 严格原语默认下不可用基本类型
 * @author jiancai.zhong
 */
public record MailParamDef(

        @NotBlank(message = "{validation.mail.param.name.blank}")
        @Size(max = 64, message = "{validation.mail.param.name.size}")
        String name,

        @Size(max = 200, message = "{validation.mail.param.desc.size}")
        String desc,

        boolean required,

        Boolean secret) {
}
