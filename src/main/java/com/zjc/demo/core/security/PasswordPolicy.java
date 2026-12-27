package com.zjc.demo.core.security;

import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.core.exception.BusinessException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 密码强度校验策略：按 {@code app.security.password-policy.*} 的档位与最小长度校验，
 * 返回 i18n 化的违规描述（合法返回 {@code null}）。
 *
 * <p>
 * 两个入口共用同一份规则：Bean Validation 走 {@code @PasswordStrength} 注解
 * （{@link PasswordStrengthValidator} 委托本组件），Excel 导入等非注解路径直接调
 * {@link #validate(String)}。校验不通过时抛 {@code BusinessException(400)}，
 * 消息走国际化（按请求 Accept-Language）。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Component
public class PasswordPolicy {

    private final PasswordPolicyProperties properties;

    private final MessageSource messageSource;

    public PasswordPolicy(PasswordPolicyProperties properties, MessageSource messageSource) {
        this.properties = properties;
        this.messageSource = messageSource;
    }

    /**
     * 校验密码强度，违规时抛 {@code BusinessException(400)}，消息按请求语言解析。
     *
     * @param password 待校验明文密码
     * @throws BusinessException 长度不足或字符类别不满足档位要求抛 400
     */
    public void checkOrThrow(String password) {
        String violation = validate(password);
        if (violation != null) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), violation);
        }
    }

    /**
     * 校验密码强度。
     *
     * @param password 待校验明文密码，{@code null} 或空串视为未填写（由必填校验兜底）
     * @return 违规描述（i18n）；合法返回 {@code null}
     */
    public String validate(String password) {
        if (!StringUtils.hasText(password)) {
            return null;
        }
        PasswordLevel level = PasswordLevel.parse(properties.getLevel());
        int minLength = properties.getMinLength();

        Locale locale = LocaleContextHolder.getLocale();
        if (password.length() < minLength) {
            return messageSource.getMessage("validation.password.too-short",
                    new Object[]{minLength}, "密码长度不能少于 " + minLength + " 位", locale);
        }

        List<String> missingClasses = missingClasses(password, level);
        if (!missingClasses.isEmpty()) {
            String required = String.join(
                    messageSource.getMessage("validation.password.classes.joiner", null, "、", locale),
                    missingClasses);
            return messageSource.getMessage("validation.password.insufficient",
                    new Object[]{required},
                    "密码强度不足，需要包含：" + required, locale);
        }
        return null;
    }

    /**
     * 计算缺失的字符类别，返回值已按当前语言本地化（用于消息插值）。
     *
     * @param password 待校验密码
     * @param level    强度档位
     * @return 缺失类别的本地化名称列表，全部满足为空列表
     */
    private List<String> missingClasses(String password, PasswordLevel level) {
        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        boolean hasSpecial = false;
        for (char c : password.toCharArray()) {
            if (Character.isUpperCase(c)) {
                hasUpper = true;
            } else if (Character.isLowerCase(c)) {
                hasLower = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            } else {
                hasSpecial = true;
            }
        }
        Locale locale = LocaleContextHolder.getLocale();
        List<String> missing = new ArrayList<>();
        for (String classKey : level.requiredClassKeys()) {
            if (!classSatisfied(classKey, hasUpper, hasLower, hasDigit, hasSpecial)) {
                missing.add(messageSource.getMessage(
                        "validation.password.classes." + classKey, null, classKey, locale));
            }
        }
        return missing;
    }

    /**
     * 判断单个字符类别是否已满足。
     *
     * @param classKey  类别 key
     * @param hasUpper  含大写字母
     * @param hasLower  含小写字母
     * @param hasDigit  含数字
     * @param hasSpecial 含特殊字符
     * @return 满足返回 {@code true}
     */
    private boolean classSatisfied(String classKey, boolean hasUpper, boolean hasLower,
            boolean hasDigit, boolean hasSpecial) {
        return switch (classKey) {
            case "uppercase" -> hasUpper;
            case "lowercase" -> hasLower;
            case "digit" -> hasDigit;
            case "special" -> hasSpecial;
            case "letter" -> hasUpper || hasLower;
            default -> false;
        };
    }
}
