package com.zjc.demo.common.constant.system;

import com.zjc.demo.common.dict.DictItem;
import lombok.Getter;
import java.util.Arrays;

/**
 * 邮件发送状态字典：0 待发送 / 1 已发送 / 2 发送失败。实体字段是 {@code Integer}，
 * 本枚举只做取值与校验，口径与 {@link UserStatus} 等字典枚举一致。
 *
 * @author jiancai.zhong
 */
@Getter
public enum MailStatus implements DictItem {

    /**
     * 已落库、尚未投递（异步队列或重试任务待处理）。
     */
    PENDING(0, "待发送"),

    /**
     * SMTP 投递成功。
     */
    SENT(1, "已发送"),

    /**
     * 投递失败，原因见记录的 fail_reason，可被重试任务捡走。
     */
    FAILED(2, "发送失败");

    /**
     * 存库用的数值，与 {@code sys_mail_record.status} 列对应。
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
    MailStatus(int value, String label) {
        this.value = value;
        this.label = label;
    }

    /**
     * 按存库数值查枚举。
     *
     * @param value 存库数值
     * @return 对应的枚举
     * @throws IllegalArgumentException 数值不在枚举范围内
     */
    public static MailStatus of(int value) {
        return Arrays.stream(values()).filter(status -> status.value == value).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知的邮件状态: " + value));
    }

    /**
     * 判断存库数值是否合法，供入参校验使用。
     *
     * @param value 存库数值，可为 {@code null}
     * @return 合法返回 {@code true}
     */
    public static boolean isValid(Integer value) {
        return value != null && Arrays.stream(values()).anyMatch(status -> status.value == value);
    }

    /**
     * 拼接全部可选值，用于错误提示。
     *
     * @return 形如 {@code 0 待发送、1 已发送、2 发送失败} 的说明文本
     */
    public static String describeAll() {
        return Arrays.stream(values()).map(status -> status.value + " " + status.label)
                .reduce((left, right) -> left + "、" + right).orElse("");
    }
}
