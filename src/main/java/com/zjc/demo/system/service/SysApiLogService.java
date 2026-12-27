package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.system.entity.SysApiLog;
import java.time.LocalDateTime;

/**
 * 接口调用日志 Service。
 *
 * <p>
 * 写入方是 SysLogRecorder（异步落库）；查询侧供日志管理接口用，
 * 列表查询排除 headers / body / responseBody 三个大字段，原文走详情接口。
 *
 * @author jiancai.zhong
 */
public interface SysApiLogService extends IService<SysApiLog> {

    /**
     * 按条件分页查询接口日志（列表视图，不含请求头与出入参大字段）。
     *
     * @param page       分页参数
     * @param traceId    链路 ID 精确匹配，可空
     * @param username   操作人模糊匹配，可空
     * @param uriKeyword 请求路径模糊匹配，可空
     * @param httpStatus HTTP 状态码精确匹配，可空
     * @param success    成功与否精确匹配，可空
     * @param beginTime  请求时间下界（含），可空
     * @param endTime    请求时间上界（含），可空
     * @return 分页结果，按请求时间倒序
     */
    Page<SysApiLog> searchByCondition(Page<SysApiLog> page, String traceId, String username,
            String uriKeyword, Integer httpStatus, Boolean success,
            LocalDateTime beginTime, LocalDateTime endTime);

    /**
     * 物理删除一批过期日志（早于 threshold 的记录，单批上限 batchSize）。
     * 走原生 SQL 绕过 MP 逻辑删除——日志无软删语义，过期即物理删。
     *
     * @param threshold 清理时点
     * @param batchSize 单批行数上限
     * @return 本批实际删除行数，0 表示已清理完
     */
    long deleteBefore(LocalDateTime threshold, int batchSize);
}
