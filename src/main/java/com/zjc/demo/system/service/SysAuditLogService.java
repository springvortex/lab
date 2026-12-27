package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.system.entity.SysAuditLog;

/**
 * 操作审计日志 Service。写入方是 SysAuditRecorder（异步落库）；
 * 查询接口待审计管理页需求明确后补充。
 *
 * @author jiancai.zhong
 */
public interface SysAuditLogService extends IService<SysAuditLog> {
}
