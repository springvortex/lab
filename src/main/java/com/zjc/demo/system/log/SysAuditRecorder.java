package com.zjc.demo.system.log;

import com.zjc.demo.core.log.AuditEvent;
import com.zjc.demo.system.entity.SysAuditLog;
import com.zjc.demo.system.service.SysAuditLogService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 操作审计落库器：接收 AuditAspect 发布的审计事件，组装实体后经有界队列由
 * 独立守护线程异步写入 sys_audit_log。背压可弃、故障不外溢的语义与
 * {@link SysLogRecorder} 完全一致，详见其类注释。
 *
 * <p>
 * 事件监听在发布线程（请求线程）同步执行——只做实体组装与入队；实体在请求线程
 * 组装完成，{@code createBy} 即操作人 user_id，落库线程无需登录态上下文。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Component
public class SysAuditRecorder {

    /**
     * 队列容量：打满即丢，审计事件体积小于访问日志，内存上限约 1MB。
     */
    private static final int QUEUE_CAPACITY = 500;

    /**
     * 优雅停机时等待消费线程退出的毫秒数。
     */
    private static final long SHUTDOWN_WAIT_MS = 5000;

    /**
     * 消费线程每次等待任务的秒数。
     */
    private static final int POLL_SECONDS = 1;

    /**
     * 丢弃告警节流：每累计丢到 50 条 WARN 一次。审计事件比普通日志珍贵，
     * 丢弃告警的阈值更敏感。
     */
    private static final long DROP_WARN_STEP = 50;

    /**
     * 待落库任务队列，元素是「调 service.save 写一行审计」的闭包。
     */
    private final BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>(QUEUE_CAPACITY);

    /**
     * 累计丢弃的任务数。
     */
    private final AtomicLong droppedCount = new AtomicLong();

    /**
     * 停机标志，消费线程见到 false 即退出。
     */
    private volatile boolean running = true;

    /**
     * 消费线程引用，停机时 join。
     */
    private Thread worker;

    /**
     * 操作审计 Service，消费线程用它落库。
     */
    private final SysAuditLogService sysAuditLogService;

    public SysAuditRecorder(SysAuditLogService sysAuditLogService) {
        this.sysAuditLogService = sysAuditLogService;
    }

    /**
     * 审计事件：请求线程内组装实体并入队。
     *
     * @param event 审计事件
     */
    @EventListener
    public void onAudit(AuditEvent event) {
        SysAuditLog entity = toEntity(event);
        enqueue(() -> sysAuditLogService.save(entity));
    }

    /**
     * 启动消费线程：daemon 线程，应用退出不阻塞，剩余任务由 {@link #shutdown()} 兜底补写。
     */
    @PostConstruct
    public void start() {
        worker = Thread.ofPlatform().name("sys-audit-writer").daemon(true).start(this::drainLoop);
        log.info("操作审计落库器已启动，队列容量 {}", QUEUE_CAPACITY);
    }

    /**
     * 停机：先停消费线程，再把队列里没来得及落库的任务同步补写完——审计记录不丢。
     */
    @PreDestroy
    public void shutdown() {
        running = false;
        if (worker != null) {
            try {
                worker.join(SHUTDOWN_WAIT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        List<Runnable> rest = new ArrayList<>();
        queue.drainTo(rest);
        rest.forEach(this::runQuietly);
        if (!rest.isEmpty()) {
            log.info("停机前补写操作审计 {} 条", rest.size());
        }
    }

    /**
     * 任务入队；队列满时丢弃并按节流间隔 WARN。
     *
     * @param task 待执行的落库任务
     */
    private void enqueue(Runnable task) {
        if (queue.offer(task)) {
            return;
        }
        long dropped = droppedCount.incrementAndGet();
        if (dropped % DROP_WARN_STEP == 1) {
            log.warn("操作审计队列已满（容量 {}），丢弃审计任务，累计丢弃 {} 条", QUEUE_CAPACITY, dropped);
        }
    }

    /**
     * 消费主循环：取出首个任务后把队列里其余任务一并清空逐条执行。
     */
    private void drainLoop() {
        while (running) {
            Runnable first = pollQuietly();
            if (first == null) {
                continue;
            }
            runQuietly(first);
            List<Runnable> rest = new ArrayList<>();
            queue.drainTo(rest);
            rest.forEach(this::runQuietly);
        }
    }

    /**
     * 带超时取任务，中断时恢复中断标记并返回 null。
     *
     * @return 任务，超时或中断返回 null
     */
    private Runnable pollQuietly() {
        try {
            return queue.poll(POLL_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /**
     * 执行落库任务，失败只 WARN 不上抛。
     *
     * @param task 落库任务
     */
    private void runQuietly(Runnable task) {
        try {
            task.run();
        } catch (Exception e) {
            log.warn("操作审计落库失败", e);
        }
    }

    /**
     * 审计事件转实体。
     *
     * <p>
     * 包可见以便单测直接验证映射；{@code createTime/updateTime} 由自动填充器补，
     * {@code createBy} 即操作人 user_id（审计语义：这条记录谁创建 = 谁执行操作）。
     *
     * @param event 审计事件
     * @return 实体
     */
    SysAuditLog toEntity(AuditEvent event) {
        SysAuditLog entity = new SysAuditLog();
        entity.setTraceId(event.traceId());
        entity.setModule(event.module());
        entity.setAction(event.action());
        entity.setOperation(event.operation());
        entity.setObjectType(event.objectType());
        entity.setObjectId(event.objectId());
        entity.setBeforeData(event.beforeData());
        entity.setAfterData(event.afterData());
        entity.setSuccess(event.success() ? 1 : 0);
        entity.setErrorMessage(event.errorMessage());
        entity.setUsername(event.username());
        entity.setUserId(event.userId());
        entity.setClientIp(event.clientIp());
        entity.setUserAgent(event.userAgent());
        entity.setCreateBy(event.userId());
        return entity;
    }
}
