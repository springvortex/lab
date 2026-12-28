package com.zjc.demo.system.schedule;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zjc.demo.common.constant.system.MailStatus;
import com.zjc.demo.system.config.MailProperties;
import com.zjc.demo.system.entity.SysMailRecord;
import com.zjc.demo.system.service.MailSendService;
import com.zjc.demo.system.service.SysMailRecordService;
import java.time.LocalDateTime;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 邮件失败重试任务：定期把可重试的记录重新投递。
 *
 * <p>
 * 捡两类记录：FAILED（SMTP 失败，最多重试 {@code app.mail.retry.max-retries} 次，
 * 超过后保持 FAILED 等人工处理）；PENDING 超时残留（应用重启丢了线程池里的任务，
 * 创建超过 10 分钟还是 PENDING 即视为残留）。只扫最近 7 天，避免无限重放旧数据。
 * 重试走 {@link MailSendService#requeue}，按记录里的参数快照回放渲染，与首次发送一致。
 * 多实例部署下 requeue 走状态 CAS（乐观锁）：重复触发只有一方能抢到状态迁移，
 * 同一记录不会被重复投递。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.mail.retry", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class MailRetryTask {

    /**
     * 重试扫描周期：30 分钟（拍板口径），fixedDelay 保证上一轮跑完再计时。
     */
    private static final long SCAN_INTERVAL_MILLIS = 30 * 60 * 1000L;

    /**
     * 启动延迟 2 分钟：避开应用启动高峰，也让异步首发有充分时间完成。
     */
    private static final long INITIAL_DELAY_MILLIS = 2 * 60 * 1000L;

    /**
     * PENDING 超过这个分钟数视为中断残留（正常异步投递秒级完成）。
     */
    private static final int PENDING_STALE_MINUTES = 10;

    /**
     * 只扫最近 7 天的记录，旧失败记录人工处理。
     */
    private static final int SCAN_WINDOW_DAYS = 7;

    /**
     * 单轮最多捡起的记录数，控制重试风暴。
     */
    private static final long SCAN_LIMIT = 50;

    private final MailProperties properties;

    private final SysMailRecordService recordService;

    private final MailSendService mailSendService;

    public MailRetryTask(MailProperties properties, SysMailRecordService recordService,
            MailSendService mailSendService) {
        this.properties = properties;
        this.recordService = recordService;
        this.mailSendService = mailSendService;
    }

    /**
     * 每 30 分钟扫一轮可重试记录，逐条重新投递。
     */
    @Scheduled(fixedDelay = SCAN_INTERVAL_MILLIS, initialDelay = INITIAL_DELAY_MILLIS)
    public void retryMails() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime scanWindowStart = now.minusDays(SCAN_WINDOW_DAYS);
        LocalDateTime pendingStaleBefore = now.minusMinutes(PENDING_STALE_MINUTES);
        int maxRetries = properties.getRetry().getMaxRetries();

        List<SysMailRecord> candidates = recordService.list(new LambdaQueryWrapper<SysMailRecord>()
                .in(SysMailRecord::getStatus, MailStatus.PENDING.getValue(), MailStatus.FAILED.getValue())
                .lt(SysMailRecord::getRetryCount, maxRetries)
                .gt(SysMailRecord::getCreateTime, scanWindowStart)
                .and(w -> w.eq(SysMailRecord::getStatus, MailStatus.FAILED.getValue())
                        .or(nested -> nested.eq(SysMailRecord::getStatus, MailStatus.PENDING.getValue())
                                .lt(SysMailRecord::getCreateTime, pendingStaleBefore)))
                .last("LIMIT " + SCAN_LIMIT));
        if (candidates.isEmpty()) {
            return;
        }
        log.info("邮件重试任务开始: candidates={}", candidates.size());
        for (SysMailRecord record : candidates) {
            mailSendService.requeue(record.getId());
        }
    }
}
