package com.zjc.demo.common.constant.system;

import com.zjc.demo.common.dict.DictItem;
import lombok.Getter;
import java.util.Arrays;

/**
 * 邮件正文类型字典：0 纯文本 / 1 HTML。与 {@link UserStatus} 同款口径。
 *
 * @author jiancai.zhong
 */
@Getter
public enum MailContentType implements DictItem {

    /**
     * 纯文本正文，SMTP text/plain。
     */
    TEXT(0, "纯文本"),

    /**
     * HTML 正文，SMTP text/html（默认）。
     */
    HTML(1, "HTML");

    /**
     * 存库用的数值，与 {@code sys_mail_template.content_type} 列对应。
     */
    private final int value;

    /**
     * 中文说明。
     */
    private final String label;

    /**
     * 构造枚举常量。
     *
     * @param value 存库数值
     * @param label 中文说明
     */
    MailContentType(int value, String label) {
        this.value = value;
        this.label = label;
    }

    /**
     * 判断存库数值是否合法，供入参校验使用。
     *
     * @param value 存库数值，可为 {@code null}
     * @return 合法返回 {@code true}
     */
    public static boolean isValid(Integer value) {
        return value != null && Arrays.stream(values()).anyMatch(type -> type.value == value);
    }

    /**
     * 拼接全部可选值，用于错误提示。
     *
     * @return 形如 {@code 0 纯文本、1 HTML} 的说明文本
     */
    public static String describeAll() {
        return Arrays.stream(values()).map(type -> type.value + " " + type.label)
                .reduce((left, right) -> left + "、" + right).orElse("");
    }
}
