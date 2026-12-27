package com.zjc.demo.core.security;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.stereotype.Component;

/**
 * {@link PasswordStrength} 的校验器：委托 {@link PasswordPolicy} 完成规则判定，
 * 把违规描述（已 i18n 化）作为约束消息。Spring 托管的 validator 可直接注入组件。
 *
 * @author jiancai.zhong
 */
@Component
public class PasswordStrengthValidator implements ConstraintValidator<PasswordStrength, String> {

    private final PasswordPolicy passwordPolicy;

    public PasswordStrengthValidator(PasswordPolicy passwordPolicy) {
        this.passwordPolicy = passwordPolicy;
    }

    /**
     * 密码非空时参与强度校验；{@code null} / 空串视为未填写返回合法（修改场景不改密码），
     * 必填语义由 {@code @NotBlank} 或 Controller 兜底。
     *
     * @param password 待校验明文
     * @param context  校验上下文
     * @return 合法返回 {@code true}
     */
    @Override
    public boolean isValid(String password, ConstraintValidatorContext context) {
        if (password == null || password.isEmpty()) {
            return true;
        }
        String violation = passwordPolicy.validate(password);
        if (violation == null) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(violation).addConstraintViolation();
        return false;
    }
}
