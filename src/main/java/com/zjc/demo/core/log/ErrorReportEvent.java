package com.zjc.demo.core.log;

import java.time.LocalDateTime;

/**
 * 报错事件：GlobalExceptionHandler 命中记录规则时在请求线程内发布，
 * 由 system 模块的 SysLogRecorder 异步落库 sys_error_log。
 *
 * <p>
 * 记录规则（与响应状态码一致）：{@code http_status >= 500} 全记（SYSTEM）；
 * 403（禁用 / 越权尝试）与 429（限流 / 锁定触发）记（SECURITY）；其余 4xx 不记。
 *
 * @param traceId       链路追踪 ID，与 sys_api_log 同请求同值
 * @param module        模块名，从请求属性读取（WebLogAspect 已写入）
 * @param operation     操作描述，从请求属性读取
 * @param requestMethod HTTP 方法
 * @param requestUri    请求路径
 * @param clientIp      客户端 IP
 * @param userId        操作人主键，未登录为 null
 * @param username      操作人登录名，未登录为 null
 * @param errorSource   报错来源：{@link #SOURCE_SYSTEM} / {@link #SOURCE_SECURITY}
 * @param errorType     异常类全限定名，TOP 错误统计的聚合维度
 * @param errorCode     错误码：BusinessException 的 code，非业务异常为 500
 * @param httpStatus    返回给客户端的 HTTP 状态码
 * @param errorMessage  异常消息，超长截断
 * @param stackTrace    完整堆栈，只进库不进响应
 * @param requestParams 出入参快照 JSON，脱敏 + 截断后，复现用
 * @param serverInfo    主机 / IP / 线程信息 JSON，多实例排障
 * @param errorTime     异常发生时间
 * @author jiancai.zhong
 */
public record ErrorReportEvent(String traceId, String module, String operation, String requestMethod,
        String requestUri, String clientIp, Long userId, String username, String errorSource, String errorType,
        Integer errorCode, int httpStatus, String errorMessage, String stackTrace, String requestParams,
        String serverInfo, LocalDateTime errorTime) {

    /**
     * 报错来源：未预期异常 / 框架 5xx。
     */
    public static final String SOURCE_SYSTEM = "SYSTEM";

    /**
     * 报错来源：有安全价值的业务失败（403 越权 / 禁用、429 限流 / 锁定）。
     */
    public static final String SOURCE_SECURITY = "SECURITY";
}
