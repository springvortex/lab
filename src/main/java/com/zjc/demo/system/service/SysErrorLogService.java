package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.system.entity.SysErrorLog;
import java.time.LocalDateTime;

/**
 * 报错日志 Service。
 *
 * <p>
 * 写入方是 GlobalExceptionHandler 经 SysLogRecorder 异步落库；查询侧供日志管理
 * 接口用，列表查询排除 stackTrace / requestParams / serverInfo 三个大字段。
 *
 * @author jiancai.zhong
 */
public interface SysErrorLogService extends IService<SysErrorLog> {

    /**
     * 按条件分页查询报错日志（列表视图，不含堆栈与入参快照）。
     *
     * @param page        分页参数
     * @param traceId     链路 ID 精确匹配，可空
     * @param username    操作人模糊匹配，可空
     * @param errorSource 报错来源精确匹配（SOURCE_SYSTEM / SOURCE_SECURITY），可空
     * @param keyword     异常消息模糊匹配，可空
     * @param httpStatus  HTTP 状态码精确匹配，可空
     * @param beginTime   报错时间下界（含），可空
     * @param endTime     报错时间上界（含），可空
     * @return 分页结果，按报错时间倒序
     */
    Page<SysErrorLog> searchByCondition(Page<SysErrorLog> page, String traceId, String username,
            String errorSource, String keyword, Integer httpStatus,
            LocalDateTime beginTime, LocalDateTime endTime);

    /**
     * 物理删除一批过期报错日志（早于 threshold 的记录，单批上限 batchSize）。
     * 走原生 SQL 绕过 MP 逻辑删除——日志无软删语义，过期即物理删。
     *
     * @param threshold 清理时点
     * @param batchSize 单批行数上限
     * @return 本批实际删除行数，0 表示已清理完
     */
    long deleteBefore(LocalDateTime threshold, int batchSize);
}
