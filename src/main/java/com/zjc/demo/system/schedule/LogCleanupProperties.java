package com.zjc.demo.system.schedule;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 过期日志清理任务的可调参数（app.log.cleanup.*）。
 *
 * <p>
 * 默认值：保留 180 天、单批删 1000 行、任务开启。cron 在
 * {@code LogCleanupTask} 的 {@code @Scheduled} 占位符上配置，默认每天凌晨 2 点。
 *
 * @author jiancai.zhong
 */
@ConfigurationProperties(prefix = "app.log.cleanup")
public class LogCleanupProperties {

    /**
     * 清理任务开关；false 时不创建任务 bean（改走 DBA 脚本治理）。
     */
    private boolean enabled = true;

    /**
     * 日志保留天数，超过该时点的记录物理删除。
     */
    private int retentionDays = 180;

    /**
     * 操作审计日志独立保留天数（合规要求可长于技术日志）：不配置时与技术日志同 180 天。
     */
    private int auditRetentionDays = 180;

    /**
     * 单批删除行数：分批 + 子查询删法，避免大事务长锁表。
     */
    private int batchSize = 1000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
        this.retentionDays = retentionDays;
    }

    public int getAuditRetentionDays() {
        return auditRetentionDays;
    }

    public void setAuditRetentionDays(int auditRetentionDays) {
        this.auditRetentionDays = auditRetentionDays;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }
}
