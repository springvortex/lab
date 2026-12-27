package com.zjc.demo.system.converter;

import com.zjc.demo.system.dto.SysUserDto;
import com.zjc.demo.system.dto.SysUserVo;
import com.zjc.demo.system.entity.SysUser;
import java.util.List;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/**
 * 用户 DTO / Entity 编译期映射（MapStruct，Spring bean）。
 *
 * <p>
 * 白名单语义：出参 {@link SysUserVo} 里没声明的字段（password、lastLoginIp、审计五件套）
 * 永远不会进接口响应，Entity 新增字段也不会自动泄漏；入参 DTO 同理，客户端塞不进
 * 服务端掌管的列。映射代码由 mapstruct-processor 编译期生成（见 pom 的
 * annotationProcessorPaths，Lombok → lombok-mapstruct-binding → MapStruct 的顺序不能动）。
 *
 * <p>
 * 密码约定：明文到密文是业务规则（BCrypt）而不是字段搬运，{@code password} 一律
 * {@code @Mapping(ignore)}，由 Controller 调 {@code passwordEncoder} 后显式赋值。
 * unmapped source（Entity 比 Vo 多出的敏感列）保持默认忽略，不生成告警噪音。
 *
 * @author jiancai.zhong
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface SysUserConverter {

    /**
     * 实体转详情视图：审计与敏感字段天然不映射（Vo 未声明）。
     *
     * @param user 用户实体
     * @return 出参视图
     */
    SysUserVo toVo(SysUser user);

    /**
     * 批量转视图（分页 records 用）。
     *
     * @param users 用户实体列表
     * @return 视图列表
     */
    List<SysUserVo> toVoList(List<SysUser> users);

    /**
     * 入参转新增实体。password 忽略（Controller 加密后赋值），status 为空时
     * 由 Controller 补默认启用；审计字段由 MetaObjectHandler 在 insert 时填充。
     * 实体上服务端掌管的列（lastLoginTime、lastLoginIp、审计）不由入参填充，
     * 方法级放宽 unmapped target 检查——toVo 的 ERROR 策略不受影响。
     *
     * @param dto 新增入参
     * @return 待入库实体
     */
    @BeanMapping(unmappedTargetPolicy = ReportingPolicy.IGNORE)
    @Mapping(target = "password", ignore = true)
    SysUser toEntity(SysUserDto dto);

    /**
     * 入参覆盖既有实体（updateById 用）。password 忽略——保持库中密文，
     * 需要改密码时由 Controller 对非空明文加密后覆盖；其余服务端列同 toEntity 放宽。
     *
     * @param dto    修改入参
     * @param entity 数据库取出的既有实体
     */
    @BeanMapping(unmappedTargetPolicy = ReportingPolicy.IGNORE)
    @Mapping(target = "password", ignore = true)
    void updateEntity(SysUserDto dto, @MappingTarget SysUser entity);
}
