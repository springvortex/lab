package com.zjc.demo.system.log;

import static org.assertj.core.api.Assertions.assertThat;

import com.zjc.demo.core.log.ApiAccessEvent;
import com.zjc.demo.core.log.ErrorReportEvent;
import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.entity.SysErrorLog;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SysLogRecorder} 事件到实体的组装映射单测：不起 Spring，毫秒级。
 * 异步落库与 jsonb 链路由 SysLogMapperTest 集成用例覆盖。
 *
 * @author jiancai.zhong
 */
@DisplayName("SysLogRecorder 事件组装映射")
class SysLogRecorderTest {

    private final SysLogRecorder recorder = new SysLogRecorder();

    @Test
    @DisplayName("访问事件 → SysApiLog：全字段映射，createBy 取操作人")
    void toEntityApiAccess() {
        LocalDateTime requestTime = LocalDateTime.of(2026, 12, 24, 20, 0, 0);
        ApiAccessEvent event = new ApiAccessEvent(
                "trace-1", "system", "登录", "POST", "/api/sys/login", "a=1",
                "{\"user-agent\":\"ut\"}", "{\"username\":\"u\"}", "{\"code\":200}",
                200, 200, true, "127.0.0.1", "ut", 15L, 9L, "u", requestTime);

        SysApiLog entity = recorder.toEntity(event);

        assertThat(entity.getTraceId()).isEqualTo("trace-1");
        assertThat(entity.getModule()).isEqualTo("system");
        assertThat(entity.getOperation()).isEqualTo("登录");
        assertThat(entity.getRequestUri()).isEqualTo("/api/sys/login");
        assertThat(entity.getRequestMethod()).isEqualTo("POST");
        assertThat(entity.getRequestQuery()).isEqualTo("a=1");
        assertThat(entity.getRequestHeaders()).isEqualTo("{\"user-agent\":\"ut\"}");
        assertThat(entity.getRequestBody()).isEqualTo("{\"username\":\"u\"}");
        assertThat(entity.getResponseBody()).isEqualTo("{\"code\":200}");
        assertThat(entity.getHttpStatus()).isEqualTo(200);
        assertThat(entity.getBizCode()).isEqualTo(200);
        assertThat(entity.getSuccess()).isTrue();
        assertThat(entity.getClientIp()).isEqualTo("127.0.0.1");
        assertThat(entity.getUserAgent()).isEqualTo("ut");
        assertThat(entity.getCostMs()).isEqualTo(15L);
        assertThat(entity.getUserId()).isEqualTo(9L);
        assertThat(entity.getUsername()).isEqualTo("u");
        assertThat(entity.getRequestTime()).isEqualTo(requestTime);
        // 审计语义：这条日志谁创建 = 谁发起请求
        assertThat(entity.getCreateBy()).isEqualTo(9L);
    }

    @Test
    @DisplayName("报错事件 → SysErrorLog：全字段映射，来源与堆栈原样透传")
    void toEntityErrorReport() {
        LocalDateTime errorTime = LocalDateTime.of(2026, 12, 24, 20, 0, 0);
        ErrorReportEvent event = new ErrorReportEvent(
                "trace-2", "system", "登录", "POST", "/api/sys/login", "127.0.0.1",
                null, null, ErrorReportEvent.SOURCE_SECURITY,
                "com.zjc.demo.core.exception.BusinessException", 429, 429,
                "失败次数过多", "BusinessException: 429\n\tat ut",
                "{\"query\":null,\"body\":\"[]\"}", "{\"host\":\"ut-host\"}", errorTime);

        SysErrorLog entity = recorder.toEntity(event);

        assertThat(entity.getTraceId()).isEqualTo("trace-2");
        assertThat(entity.getModule()).isEqualTo("system");
        assertThat(entity.getOperation()).isEqualTo("登录");
        assertThat(entity.getRequestUri()).isEqualTo("/api/sys/login");
        assertThat(entity.getRequestMethod()).isEqualTo("POST");
        assertThat(entity.getClientIp()).isEqualTo("127.0.0.1");
        assertThat(entity.getUserId()).isNull();
        assertThat(entity.getUsername()).isNull();
        assertThat(entity.getErrorSource()).isEqualTo("SECURITY");
        assertThat(entity.getErrorType()).isEqualTo("com.zjc.demo.core.exception.BusinessException");
        assertThat(entity.getErrorCode()).isEqualTo(429);
        assertThat(entity.getHttpStatus()).isEqualTo(429);
        assertThat(entity.getErrorMessage()).isEqualTo("失败次数过多");
        assertThat(entity.getStackTrace()).isEqualTo("BusinessException: 429\n\tat ut");
        assertThat(entity.getRequestParams()).isEqualTo("{\"query\":null,\"body\":\"[]\"}");
        assertThat(entity.getServerInfo()).isEqualTo("{\"host\":\"ut-host\"}");
        assertThat(entity.getErrorTime()).isEqualTo(errorTime);
        // 未登录场景操作人为空，createBy 也为空
        assertThat(entity.getCreateBy()).isNull();
    }
}
