package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysApiLog;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 接口调用日志 Mapper。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysApiLogMapper extends BaseMapper<SysApiLog> {

    /**
     * 物理删除一批过期日志，返回实际删除行数。
     *
     * <p>
     * 走原生 SQL 而非 MP 的 delete：全局逻辑删除会把 MP 的 delete 拦截成
     * {@code UPDATE SET deleted=1}，日志没有软删语义，过期必须物理删
     * （软删行同样清理，否则表无限膨胀）。子查询 LIMIT 分批控制单事务体量；
     * PostgreSQL 的 DELETE 不支持直接 LIMIT，用 id IN (SELECT ... LIMIT n) 等价实现。
     *
     * @param threshold 清理时点，删除 request_time 早于该值的记录
     * @param limit     单批行数上限
     * @return 本批实际删除行数
     */
    @Delete("""
            DELETE FROM sys_api_log
            WHERE id IN (
                SELECT id FROM sys_api_log
                WHERE request_time < #{threshold}
                LIMIT #{limit}
            )
            """)
    int deleteExpiredBatch(@Param("threshold") LocalDateTime threshold, @Param("limit") int limit);
}
