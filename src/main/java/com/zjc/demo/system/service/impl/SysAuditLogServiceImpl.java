package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.common.util.SqlLikeEscape;
import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.system.entity.SysAuditLog;
import com.zjc.demo.system.mapper.SysAuditLogMapper;
import com.zjc.demo.system.service.SysAuditLogService;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 操作审计日志 Service 实现。查询与清理口径和 api / error 日志对齐：
 * 时间条件走 BaseEntity.createTime；清理走 Mapper 原生 SQL 物理删除。
 *
 * @author jiancai.zhong
 */
@Service
public class SysAuditLogServiceImpl extends ServiceImpl<SysAuditLogMapper, SysAuditLog>
        implements SysAuditLogService {

    @Override
    public Page<SysAuditLog> searchByCondition(Page<SysAuditLog> page, String username, String objectType,
            AuditAction action, Integer success, LocalDateTime beginTime, LocalDateTime endTime) {
        LambdaQueryWrapper<SysAuditLog> wrapper = new LambdaQueryWrapper<SysAuditLog>()
                .like(StringUtils.hasText(username), SysAuditLog::getUsername, SqlLikeEscape.escape(username))
                .eq(StringUtils.hasText(objectType), SysAuditLog::getObjectType, objectType)
                .eq(action != null, SysAuditLog::getAction, action)
                .eq(success != null, SysAuditLog::getSuccess, success)
                .ge(beginTime != null, SysAuditLog::getCreateTime, beginTime)
                .le(endTime != null, SysAuditLog::getCreateTime, endTime)
                .orderByDesc(SysAuditLog::getCreateTime);
        return page(page, wrapper);
    }

    @Override
    public long deleteBefore(LocalDateTime threshold, int batchSize) {
        // 原生 SQL 物理删除，绕过 MP 逻辑删除（日志无软删语义）；单批语义，循环在清理任务统一做
        return baseMapper.deleteExpiredBatch(threshold, batchSize);
    }
}
