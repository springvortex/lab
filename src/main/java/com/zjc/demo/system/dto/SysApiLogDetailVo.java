package com.zjc.demo.system.dto;

import com.zjc.demo.system.entity.SysApiLog;
import java.io.Serial;
import lombok.Getter;
import lombok.Setter;

/**
 * 接口调用日志的详情视图：在列表视图（{@link SysApiLogVo}）基础上补充
 * 脱敏后的请求头、请求体与响应体原文。入库前已按 SENSITIVE_JSON_KEY 脱敏、
 * 超长截断（单条 8KB），本视图不再二次处理。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysApiLogDetailVo extends SysApiLogVo {

    @Serial
    private static final long serialVersionUID = 1L;

    private String requestHeaders;

    private String requestBody;

    private String responseBody;
}
