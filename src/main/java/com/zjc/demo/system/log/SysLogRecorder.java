package com.zjc.demo.system.log;

import com.zjc.demo.core.log.ApiAccessEvent;
import com.zjc.demo.core.log.ErrorReportEvent;
import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.entity.SysErrorLog;
import com.zjc.demo.system.service.SysApiLogService;
import com.zjc.demo.system.service.SysErrorLogService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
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
 * 系统日志落库器：接收 core 发出的访问 / 报错事件，组装实体后经有界队列由独立守护线程
 * 异步写入 sys_api_log / sys_error_log。
 *
 * <p>
 * 为什么不用 {@code @Async} 线程池：日志写入必须「背压可弃」——业务高峰把线程池占满时，
 * 日志要么抢业务线程、要么在内存无限堆积；独立单线程 + 有界队列的语义最简单：
 * 队列满即丢弃并按节流告警，绝不反压业务。落库失败只打本地日志（WARN），
 * 日志系统的任何故障都不外溢到请求链路。
 *
 * <p>
 * 事件监听在发布线程（请求线程）同步执行——只做实体组装与入队，纳秒级开销；
 * 实体在请求线程组装完成，{@code createBy} 即操作人 user_id，落库线程无需登录态上下文。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Component
public class SysLogRecorder {

    /**
     * 队列容量：打满即丢，按每条约 2KB 估算，内存上限约 2MB。
     */
    private static final int QUEUE_CAPACITY = 1000;

    /**
     * 优雅停机时等待消费线程退出的毫秒数。
     */
    private static final long SHUTDOWN_WAIT_MS = 5000;

    /**
     * 消费线程每次等待任务的秒数，间隔醒来检查停机标志。
     */
    private static final int POLL_SECONDS = 1;

    /**
     * 丢弃告警节流：每累计丢到 100 条 WARN 一次，避免队列持续打满时刷爆日志。
     */
    private static final long DROP_WARN_STEP = 100;

    /**
     * 待落库任务队列，元素是「调 service.save 写一行日志」的闭包。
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
     * 接口调用日志 Service，消费线程用它落库。
     */
    @Resource
    private SysApiLogService sysApiLogService;

    /**
     * 报错日志 Service，消费线程用它落库。
     */
    @Resource
    private SysErrorLogService sysErrorLogService;

    /**
     * 接口访问事件：请求线程内组装实体并入队。
     *
     * @param event 访问事件
     */
    @EventListener
    public void onApiAccess(ApiAccessEvent event) {
        SysApiLog entity = toEntity(event);
        enqueue(() -> sysApiLogService.save(entity));
    }

    /**
     * 报错事件：请求线程内组装实体并入队。
     *
     * @param event 报错事件
     */
    @EventListener
    public void onErrorReport(ErrorReportEvent event) {
        SysErrorLog entity = toEntity(event);
        enqueue(() -> sysErrorLogService.save(entity));
    }

    /**
     * 启动消费线程：daemon 线程，应用退出不阻塞，剩余任务由 {@link #shutdown()} 兜底补写。
     */
    @PostConstruct
    public void start() {
        worker = Thread.ofPlatform().name("sys-log-writer").daemon(true).start(this::drainLoop);
        log.info("系统日志落库器已启动，队列容量 {}", QUEUE_CAPACITY);
    }

    /**
     * 停机：先停消费线程，再把队列里没来得及落库的任务同步补写完，停机不丢日志。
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
            log.info("停机前补写系统日志 {} 条", rest.size());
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
            log.warn("系统日志队列已满（容量 {}），丢弃日志任务，累计丢弃 {} 条", QUEUE_CAPACITY, dropped);
        }
    }

    /**
     * 消费主循环：取出首个任务后把队列里其余任务一并清空逐条执行，
     * 高峰攒下的任务不再经历 poll 等待。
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
     * 执行落库任务，失败只 WARN 不上抛——单条日志失败不能影响其余任务与线程存活。
     *
     * @param task 落库任务
     */
    private void runQuietly(Runnable task) {
        try {
            task.run();
        } catch (Exception e) {
            log.warn("系统日志落库失败", e);
        }
    }

    /**
     * 访问事件转实体。
     *
     * <p>
     * 包可见以便单测直接验证映射；{@code createTime/updateTime} 由自动填充器补，
     * {@code createBy} 即操作人 user_id（审计语义：这条日志谁创建 = 谁发起请求）。
     *
     * @param event 访问事件
     * @return 实体
     */
    SysApiLog toEntity(ApiAccessEvent event) {
        SysApiLog entity = new SysApiLog();
        entity.setTraceId(event.traceId());
        entity.setModule(event.module());
        entity.setOperation(event.operation());
        entity.setRequestUri(event.requestUri());
        entity.setRequestMethod(event.requestMethod());
        entity.setRequestQuery(event.requestQuery());
        entity.setRequestHeaders(event.requestHeaders());
        entity.setRequestBody(event.requestBody());
        entity.setResponseBody(event.responseBody());
        entity.setHttpStatus(event.httpStatus());
        entity.setBizCode(event.bizCode());
        entity.setSuccess(event.success());
        entity.setClientIp(event.clientIp());
        entity.setUserAgent(event.userAgent());
        entity.setCostMs(event.costMs() != null ? event.costMs().intValue() : null);
        entity.setUserId(event.userId());
        entity.setUsername(event.username());
        entity.setRequestTime(event.requestTime());
        entity.setCreateBy(event.userId());
        return entity;
    }

    /**
     * 报错事件转实体，审计语义同上。
     *
     * @param event 报错事件
     * @return 实体
     */
    SysErrorLog toEntity(ErrorReportEvent event) {
        SysErrorLog entity = new SysErrorLog();
        entity.setTraceId(event.traceId());
        entity.setModule(event.module());
        entity.setOperation(event.operation());
        entity.setRequestUri(event.requestUri());
        entity.setRequestMethod(event.requestMethod());
        entity.setClientIp(event.clientIp());
        entity.setUserId(event.userId());
        entity.setUsername(event.username());
        entity.setErrorSource(event.errorSource());
        entity.setErrorType(event.errorType());
        entity.setErrorCode(event.errorCode());
        entity.setHttpStatus(event.httpStatus());
        entity.setErrorMessage(event.errorMessage());
        entity.setStackTrace(event.stackTrace());
        entity.setRequestParams(event.requestParams());
        entity.setServerInfo(event.serverInfo());
        entity.setErrorTime(event.errorTime());
        entity.setCreateBy(event.userId());
        return entity;
    }
}
