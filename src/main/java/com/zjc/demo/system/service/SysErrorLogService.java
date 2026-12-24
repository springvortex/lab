package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.system.entity.SysErrorLog;

/**
 * 报错日志 Service。
 *
 * <p>
 * 写入方是 SysLogRecorder（异步落库）；本接口暂不提供查询方法——日志查询先走 SQL，
 * TOP 错误统计有需求时再补聚合接口。
 *
 * @author jiancai.zhong
 */
public interface SysErrorLogService extends IService<SysErrorLog> {
}
