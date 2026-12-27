package com.zjc.demo.core.security;

/**
 * 密码强度档位：定义「必须包含的字符类别」集合，长度要求由
 * {@code app.security.password-policy.min-length} 单独配置。
 *
 * @author jiancai.zhong
 */
public enum PasswordLevel {

    /**
     * 简单：只要求最小长度，字符类别不限。
     */
    SIMPLE,

    /**
     * 中等：至少包含字母与数字两类。
     */
    MEDIUM,

    /**
     * 复杂：大写字母、小写字母、数字、特殊字符四类全要。
     */
    STRONG;

    /**
     * 解析配置值，不区分大小写；非法值抛异常让配置错误在启动期暴露。
     *
     * @param raw 配置原始值
     * @return 强度档位
     */
    public static PasswordLevel parse(String raw) {
        try {
            return valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "非法的密码强度档位: " + raw + "，可选 SIMPLE / MEDIUM / STRONG", e);
        }
    }

    /**
     * 当前档位要求的字符类别清单（key 与 messages 里的类别文案 key 对应）。
     *
     * @return 必须包含的类别 key 列表
     */
    public java.util.List<String> requiredClassKeys() {
        return switch (this) {
            case SIMPLE -> java.util.List.of();
            case MEDIUM -> java.util.List.of("letter", "digit");
            case STRONG -> java.util.List.of("uppercase", "lowercase", "digit", "special");
        };
    }
}
