package com.zjc.demo.system.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 电邮模块业务配置（{@code app.mail.*}）：失败重试与附件上限。
 * SMTP 连接参数在 application-mail.yaml 的 {@code spring.mail.*}，不在这里。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.mail")
public class MailProperties {

    /**
     * 失败重试配置。
     */
    private final Retry retry = new Retry();

    /**
     * 附件限制配置。
     */
    private final Attachment attachment = new Attachment();

    /**
     * 重试：重试任务最多把一条记录重新投递多少次，超过后保持 FAILED 等人工处理。
     */
    @Getter
    @Setter
    public static class Retry {

        /**
         * 最大重试次数，默认 3。
         */
        private int maxRetries = 3;
    }

    /**
     * 附件：单个附件大小上限，超出直接 400 拒绝发送。
     */
    @Getter
    @Setter
    public static class Attachment {

        /**
         * 单个附件上限（MB），默认 10。
         */
        private int maxSizeMb = 10;
    }
}
