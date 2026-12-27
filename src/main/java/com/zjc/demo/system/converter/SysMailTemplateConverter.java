package com.zjc.demo.system.converter;

import com.zjc.demo.system.dto.MailTemplateDto;
import com.zjc.demo.system.dto.SysMailTemplateVo;
import com.zjc.demo.system.entity.SysMailTemplate;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/**
 * 邮件模板 DTO / Entity 编译期映射（MapStruct，Spring bean）。
 *
 * <p>
 * 白名单语义同 SysUserConverter。{@code params} 的 jsonb 字符串 ↔ 结构化列表
 * 是 JSON 转换不是字段搬运，一律 {@code @Mapping(ignore)}，由 Service 用
 * {@code JsonMapper} 显式转换（出错时的报错点也更清晰）；locale 是服务端默认值。
 *
 * @author jiancai.zhong
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface SysMailTemplateConverter {

    /**
     * 实体转视图：params 由 Service 反序列化后填充（这里忽略）。
     *
     * @param entity 模板实体
     * @return 白名单视图
     */
    @Mapping(target = "params", ignore = true)
    SysMailTemplateVo toVo(SysMailTemplate entity);

    /**
     * 入参转新增实体：params / locale 由 Service 转换与填充默认值；
     * 审计五件套方法级放宽，由自动填充器处理。
     *
     * @param dto 新增入参
     * @return 待入库实体
     */
    @BeanMapping(unmappedTargetPolicy = ReportingPolicy.IGNORE)
    @Mapping(target = "params", ignore = true)
    @Mapping(target = "locale", ignore = true)
    SysMailTemplate toEntity(MailTemplateDto dto);

    /**
     * 入参覆盖既有实体（updateById 用），口径同 {@link #toEntity}。
     *
     * @param dto    修改入参
     * @param entity 数据库取出的既有实体
     */
    @BeanMapping(unmappedTargetPolicy = ReportingPolicy.IGNORE)
    @Mapping(target = "params", ignore = true)
    @Mapping(target = "locale", ignore = true)
    void updateEntity(MailTemplateDto dto, @MappingTarget SysMailTemplate entity);
}
