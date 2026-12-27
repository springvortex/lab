package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysErrorLog;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 报错日志 Mapper。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysErrorLogMapper extends BaseMapper<SysErrorLog> {

    /**
     * 物理删除一批过期日志，返回实际删除行数。原生 SQL 绕过 MP 逻辑删除的
     * 理由与分批写法见 {@link SysApiLogMapper#deleteExpiredBatch}。
     *
     * @param threshold 清理时点，删除 error_time 早于该值的记录
     * @param limit     单批行数上限
     * @return 本批实际删除行数
     */
    @Delete("""
            DELETE FROM sys_error_log
            WHERE id IN (
                SELECT id FROM sys_error_log
                WHERE error_time < #{threshold}
                LIMIT #{limit}
            )
            """)
    int deleteExpiredBatch(@Param("threshold") LocalDateTime threshold, @Param("limit") int limit);
}
