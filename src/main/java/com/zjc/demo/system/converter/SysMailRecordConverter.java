package com.zjc.demo.system.converter;

import com.zjc.demo.system.dto.SysMailRecordDetailVo;
import com.zjc.demo.system.dto.SysMailRecordVo;
import com.zjc.demo.system.entity.SysMailRecord;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 邮件发送记录 Entity / Vo 编译期映射（MapStruct，Spring bean）。
 *
 * <p>
 * {@code params} 与 {@code attachments} 的 jsonb 字符串 ↔ 结构化对象由 Service
 * 用 {@code JsonMapper} 转换后填充（这里忽略），渲染正文没有快照列，天然不外露。
 *
 * @author jiancai.zhong
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface SysMailRecordConverter {

    /**
     * 实体转列表视图。
     *
     * @param entity 记录实体
     * @return 列表视图
     */
    SysMailRecordVo toVo(SysMailRecord entity);

    /**
     * 批量转列表视图（分页 records 用）。
     *
     * @param records 记录实体列表
     * @return 视图列表
     */
    List<SysMailRecordVo> toVoList(List<SysMailRecord> records);

    /**
     * 实体转详情视图：params / attachments 由 Service 反序列化后填充（这里忽略）。
     *
     * @param entity 记录实体
     * @return 详情视图
     */
    @Mapping(target = "params", ignore = true)
    @Mapping(target = "attachments", ignore = true)
    SysMailRecordDetailVo toDetailVo(SysMailRecord entity);
}
