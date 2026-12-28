package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysAuditLog;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 操作审计日志 Mapper。清理走原生 SQL 物理删除，口径与 api / error 日志一致。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysAuditLogMapper extends BaseMapper<SysAuditLog> {

    /**
     * 单批物理删除保留期之前的审计记录：MP 逻辑删除会拦截成 UPDATE，审计日志无软删语义。
     *
     * @param threshold 时间阈值
     * @param limit     单批行数
     * @return 本批删除行数
     */
    @Delete("""
            DELETE FROM sys_audit_log
            WHERE id IN (
                SELECT id FROM sys_audit_log
                WHERE create_time < #{threshold}
                LIMIT #{limit}
            )
            """)
    int deleteExpiredBatch(@Param("threshold") LocalDateTime threshold, @Param("limit") int limit);
}
