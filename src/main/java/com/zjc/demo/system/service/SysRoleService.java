package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.system.entity.SysRole;

import java.util.List;

/**
 * 系统角色服务。
 *
 * @author jiancai.zhong
 */
public interface SysRoleService extends IService<SysRole> {

    /**
     * 查询全部有效角色码（未删除），用于绑定时校验角色存在性。
     *
     * @return 角色码列表
     */
    List<String> listAllCodes();
}
