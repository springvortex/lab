package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.system.entity.SysApiLog;

/**
 * 接口调用日志 Service。
 *
 * <p>
 * 写入方是 SysLogRecorder（异步落库）；本接口暂不提供查询方法——日志查询先走 SQL，
 * 有管理端需求时再补分页接口。
 *
 * @author jiancai.zhong
 */
public interface SysApiLogService extends IService<SysApiLog> {
}
