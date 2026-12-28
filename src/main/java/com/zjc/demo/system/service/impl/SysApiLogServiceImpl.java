package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.common.util.SqlLikeEscape;
import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.mapper.SysApiLogMapper;
import com.zjc.demo.system.service.SysApiLogService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 接口调用日志 Service 实现。
 *
 * @author jiancai.zhong
 */
@Service
public class SysApiLogServiceImpl extends ServiceImpl<SysApiLogMapper, SysApiLog> implements SysApiLogService {

    /**
     * 列表查询排除的大字段列名（脱敏后的原文，单条最大 8KB），详情接口再取。
     */
    private static final Set<String> LIST_EXCLUDED_COLUMNS =
            Set.of("request_headers", "request_body", "response_body");

    @Override
    public Page<SysApiLog> searchByCondition(Page<SysApiLog> page, String traceId, String username,
            String uriKeyword, Integer httpStatus, Boolean success,
            LocalDateTime beginTime, LocalDateTime endTime) {
        LambdaQueryWrapper<SysApiLog> wrapper = new LambdaQueryWrapper<SysApiLog>()
                .eq(StringUtils.hasText(traceId), SysApiLog::getTraceId, traceId)
                .like(StringUtils.hasText(username), SysApiLog::getUsername, SqlLikeEscape.escape(username))
                .like(StringUtils.hasText(uriKeyword), SysApiLog::getRequestUri, SqlLikeEscape.escape(uriKeyword))
                .eq(httpStatus != null, SysApiLog::getHttpStatus, httpStatus)
                .eq(success != null, SysApiLog::getSuccess, success)
                .ge(beginTime != null, SysApiLog::getRequestTime, beginTime)
                .le(endTime != null, SysApiLog::getRequestTime, endTime)
                .orderByDesc(SysApiLog::getRequestTime);
        // 列表不拉大字段：select 排除三列，详情接口再按主键整行取
        wrapper.select(SysApiLog.class, (TableFieldInfo info) -> !LIST_EXCLUDED_COLUMNS.contains(info.getColumn()));
        return page(page, wrapper);
    }

    @Override
    public long deleteBefore(LocalDateTime threshold, int batchSize) {
        // 原生 SQL 物理删除，绕过 MP 逻辑删除（日志无软删语义），单批行数由调用方循环清空
        return baseMapper.deleteExpiredBatch(threshold, batchSize);
    }
}
