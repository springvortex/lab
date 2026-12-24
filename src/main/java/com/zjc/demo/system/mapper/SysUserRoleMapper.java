package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysUserRole;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户角色绑定 Mapper。
 *
 * <p>
 * 只做单表增删查（角色码集合查询在 Service 用 QueryWrapper 拼接），不写 XML。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysUserRoleMapper extends BaseMapper<SysUserRole> {
}
