package com.zjc.demo.system.converter;

import com.zjc.demo.system.dto.SysRoleVo;
import com.zjc.demo.system.entity.SysRole;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/**
 * 角色 Entity → 出参视图的编译期映射（MapStruct，Spring bean）。
 *
 * <p>
 * {@link SysRoleVo} 只声明 id/code/name/remark 四列，审计五件套天然不进契约；
 * 白名单语义说明见 {@link SysUserConverter}。
 *
 * @author jiancai.zhong
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface SysRoleConverter {

    /**
     * 实体转视图。
     *
     * @param role 角色实体
     * @return 出参视图
     */
    SysRoleVo toVo(SysRole role);

    /**
     * 批量转视图（分页 records 用）。
     *
     * @param roles 角色实体列表
     * @return 视图列表
     */
    List<SysRoleVo> toVoList(List<SysRole> roles);
}
