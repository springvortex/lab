package com.zjc.demo.system.dto;

import com.zjc.demo.system.entity.SysErrorLog;
import java.io.Serial;
import lombok.Getter;
import lombok.Setter;

/**
 * 报错日志的详情视图：在列表视图（{@link SysErrorLogVo}）基础上补充堆栈、
 * 入参快照与主机信息。堆栈已按 32KB 截断；serverInfo 含主机名、本机 IP 与线程名。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysErrorLogDetailVo extends SysErrorLogVo {

    @Serial
    private static final long serialVersionUID = 1L;

    private String stackTrace;

    private String requestParams;

    private String serverInfo;
}
