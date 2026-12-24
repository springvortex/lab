package com.zjc.demo.core.log;

import java.time.LocalDateTime;

/**
 * 接口访问事件：WebLogAspect 在请求线程内采集完成（含脱敏与截断）后发布，
 * 由 system 模块的 SysLogRecorder 异步落库 sys_api_log。
 *
 * <p>
 * JSON 字段在发布前已完成脱敏；除文件日志场景外，超长内容按 8KB 截断。
 *
 * @param traceId        链路追踪 ID
 * @param module         模块名，从 controller 包名推导
 * @param operation      操作描述，取 {@code @Operation(summary)}
 * @param requestMethod  HTTP 方法
 * @param requestUri     请求路径
 * @param requestQuery   原始 query string，超长截断
 * @param requestHeaders 请求头 JSON，敏感头打码后
 * @param requestBody    请求体 JSON，脱敏 + 截断后
 * @param responseBody   响应体 JSON，脱敏 + 截断后；异常路径拿不到响应体时为 null
 * @param httpStatus     HTTP 状态码
 * @param bizCode        响应体业务 code，拿不到时为 null
 * @param success        请求是否成功
 * @param clientIp       客户端 IP
 * @param userAgent      User-Agent
 * @param costMs         耗时毫秒，未进切面的请求（如拦截器 401）为 null
 * @param userId         操作人主键，未登录为 null
 * @param username       操作人登录名（登录时写入 JWT extra），未登录为 null
 * @param requestTime    请求到达时间
 * @author jiancai.zhong
 */
public record ApiAccessEvent(String traceId, String module, String operation, String requestMethod, String requestUri,
        String requestQuery, String requestHeaders, String requestBody, String responseBody, int httpStatus,
        Integer bizCode, boolean success, String clientIp, String userAgent, Long costMs, Long userId,
        String username, LocalDateTime requestTime) {
}
