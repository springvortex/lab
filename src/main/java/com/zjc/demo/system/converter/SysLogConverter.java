package com.zjc.demo.system.converter;

import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.system.dto.SysApiLogDetailVo;
import com.zjc.demo.system.dto.SysApiLogVo;
import com.zjc.demo.system.dto.SysAuditLogDetailVo;
import com.zjc.demo.system.dto.SysAuditLogVo;
import com.zjc.demo.system.dto.SysErrorLogDetailVo;
import com.zjc.demo.system.dto.SysErrorLogVo;
import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.entity.SysAuditLog;
import com.zjc.demo.system.entity.SysErrorLog;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 日志 Entity / 出参视图的编译期映射（MapStruct，Spring bean）。
 *
 * <p>
 * 白名单语义：列表视图（{@link SysApiLogVo} / {@link SysErrorLogVo}）刻意不声明
 * 大字段（请求头与出入参原文、堆栈、入参快照、主机信息），Entity 里这些列在
 * 映射时被自然忽略——列表契约轻、原文走 Detail 视图。unmappedTargetPolicy=ERROR
 * 保证 Vo 字段漏写映射直接编译失败。审计五件套不在任何 Vo 里。
 *
 * @author jiancai.zhong
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface SysLogConverter {

    /**
     * 接口日志实体转列表视图（不含大字段）。
     *
     * @param entity 接口日志实体
     * @return 列表视图
     */
    SysApiLogVo toApiVo(SysApiLog entity);

    /**
     * 接口日志批量转列表视图（分页 records 用）。
     *
     * @param entities 接口日志实体列表
     * @return 列表视图列表
     */
    List<SysApiLogVo> toApiVoList(List<SysApiLog> entities);

    /**
     * 接口日志实体转详情视图（含脱敏后的请求头与出入参原文）。
     *
     * @param entity 接口日志实体
     * @return 详情视图
     */
    SysApiLogDetailVo toApiDetailVo(SysApiLog entity);

    /**
     * 报错日志实体转列表视图（不含堆栈与快照）。
     *
     * @param entity 报错日志实体
     * @return 列表视图
     */
    SysErrorLogVo toErrorVo(SysErrorLog entity);

    /**
     * 报错日志批量转列表视图（分页 records 用）。
     *
     * @param entities 报错日志实体列表
     * @return 列表视图列表
     */
    List<SysErrorLogVo> toErrorVoList(List<SysErrorLog> entities);

    /**
     * 报错日志实体转详情视图（含堆栈、入参快照与主机信息）。
     *
     * @param entity 报错日志实体
     * @return 详情视图
     */
    SysErrorLogDetailVo toErrorDetailVo(SysErrorLog entity);

    /**
     * 审计日志实体转列表视图（不含 before / after 大字段）。
     * 动作枚举按 name() 落 String，出参无枚举耦合。
     *
     * @param entity 审计日志实体
     * @return 列表视图
     */
    SysAuditLogVo toAuditVo(SysAuditLog entity);

    /**
     * 审计日志批量转列表视图（分页 records 用）。
     *
     * @param entities 审计日志实体列表
     * @return 列表视图列表
     */
    List<SysAuditLogVo> toAuditVoList(List<SysAuditLog> entities);

    /**
     * 审计日志实体转详情视图（含 before / after 快照原文）。
     *
     * @param entity 审计日志实体
     * @return 详情视图
     */
    SysAuditLogDetailVo toAuditDetailVo(SysAuditLog entity);
}
