package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.common.util.SqlLikeEscape;
import com.zjc.demo.system.entity.SysErrorLog;
import com.zjc.demo.system.mapper.SysErrorLogMapper;
import com.zjc.demo.system.service.SysErrorLogService;
import java.time.LocalDateTime;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 报错日志 Service 实现。
 *
 * @author jiancai.zhong
 */
@Service
public class SysErrorLogServiceImpl extends ServiceImpl<SysErrorLogMapper, SysErrorLog> implements SysErrorLogService {

    /**
     * 列表查询排除的大字段列名（堆栈 32KB、入参快照、主机信息），详情接口再取。
     */
    private static final Set<String> LIST_EXCLUDED_COLUMNS =
            Set.of("stack_trace", "request_params", "server_info");

    @Override
    public Page<SysErrorLog> searchByCondition(Page<SysErrorLog> page, String traceId, String username,
            String errorSource, String keyword, Integer httpStatus,
            LocalDateTime beginTime, LocalDateTime endTime) {
        LambdaQueryWrapper<SysErrorLog> wrapper = new LambdaQueryWrapper<SysErrorLog>()
                .eq(StringUtils.hasText(traceId), SysErrorLog::getTraceId, traceId)
                .like(StringUtils.hasText(username), SysErrorLog::getUsername, SqlLikeEscape.escape(username))
                .eq(StringUtils.hasText(errorSource), SysErrorLog::getErrorSource, errorSource)
                .like(StringUtils.hasText(keyword), SysErrorLog::getErrorMessage, SqlLikeEscape.escape(keyword))
                .eq(httpStatus != null, SysErrorLog::getHttpStatus, httpStatus)
                .ge(beginTime != null, SysErrorLog::getErrorTime, beginTime)
                .le(endTime != null, SysErrorLog::getErrorTime, endTime)
                .orderByDesc(SysErrorLog::getErrorTime);
        wrapper.select(SysErrorLog.class, (TableFieldInfo info) -> !LIST_EXCLUDED_COLUMNS.contains(info.getColumn()));
        return page(page, wrapper);
    }

    @Override
    public long deleteBefore(LocalDateTime threshold, int batchSize) {
        // 原生 SQL 物理删除，绕过 MP 逻辑删除（日志无软删语义），单批行数由调用方循环清空
        return baseMapper.deleteExpiredBatch(threshold, batchSize);
    }
}
