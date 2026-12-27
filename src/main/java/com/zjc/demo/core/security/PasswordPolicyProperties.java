package com.zjc.demo.core.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 密码强度策略的可调参数（app.security.password-policy.*）。
 *
 * <p>
 * 三档复杂度由 {@link PasswordLevel} 定义字符类别要求，{@code min-length} 两者通用；
 * 生效入口是 {@link PasswordStrength} 注解（Bean Validation）与
 * {@link PasswordPolicy#validate}（Excel 导入等手工校验路径）。
 *
 * @author jiancai.zhong
 */
@ConfigurationProperties(prefix = "app.security.password-policy")
public class PasswordPolicyProperties {

    /**
     * 强度档位：SIMPLE / MEDIUM / STRONG（不区分大小写），非法值启动即失败。
     */
    private String level = "MEDIUM";

    /**
     * 最小密码长度，各档位通用。
     */
    private int minLength = 8;

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }

    public int getMinLength() {
        return minLength;
    }

    public void setMinLength(int minLength) {
        this.minLength = minLength;
    }
}
