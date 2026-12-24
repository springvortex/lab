package com.zjc.demo.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zjc.demo.system.entity.SysRole;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统角色 Mapper。
 *
 * <p>
 * 查询复杂度低（单表 + 唯一码），不写 XML，全部走 MyBatis-Plus 通用方法。
 *
 * @author jiancai.zhong
 */
@Mapper
public interface SysRoleMapper extends BaseMapper<SysRole> {
}
