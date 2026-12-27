package com.zjc.demo.system.schedule;

import com.zjc.demo.core.security.PasswordPolicyProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务装配：开启 @Scheduled 支持，注册清理任务的可调参数。
 *
 * <p>
 * 多实例部署注意：{@code @Scheduled} 是单机语义，每个实例都会触发。
 * 日志清理的删除操作幂等（重复删同一批行只是竞争浪费），多实例下安全但无谓；
 * 未来引入其它不可重复执行的任务时，建议接 ShedLock 之类的分布式锁。
 *
 * @author jiancai.zhong
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties({LogCleanupProperties.class,
        PasswordPolicyProperties.class})
public class ScheduleConfig {
}
