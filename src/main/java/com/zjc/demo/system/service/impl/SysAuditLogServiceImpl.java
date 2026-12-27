package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.system.entity.SysAuditLog;
import com.zjc.demo.system.mapper.SysAuditLogMapper;
import com.zjc.demo.system.service.SysAuditLogService;
import org.springframework.stereotype.Service;

/**
 * 操作审计日志 Service 实现。
 *
 * @author jiancai.zhong
 */
@Service
public class SysAuditLogServiceImpl extends ServiceImpl<SysAuditLogMapper, SysAuditLog> implements SysAuditLogService {
}
