package com.zjc.demo.core.security;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 密码强度约束：按 {@code app.security.password-policy.*} 的档位与最小长度校验
 * 字符类别与长度，违规消息由 {@link PasswordStrengthValidator} 按 i18n 动态构建。
 *
 * <p>
 * {@code null} 或空串视为「未填写」（修改场景表示不改密码），由必填校验兜底；
 * 非空明文才参与强度校验。
 *
 * @author jiancai.zhong
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PasswordStrengthValidator.class)
public @interface PasswordStrength {

    /**
     * 默认消息模板（validator 会用动态违规描述覆盖）。
     *
     * @return 消息模板
     */
    String message() default "{validation.password.invalid}";

    /**
     * 校验分组。
     *
     * @return 分组
     */
    Class<?>[] groups() default {};

    /**
     * 负载。
     *
     * @return 负载
     */
    Class<? extends Payload>[] payload() default {};
}
