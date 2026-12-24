package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.system.entity.SysRole;
import com.zjc.demo.system.mapper.SysRoleMapper;
import com.zjc.demo.system.service.SysRoleService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * {@link SysRoleService} 实现。
 *
 * @author jiancai.zhong
 */
@Service
public class SysRoleServiceImpl extends ServiceImpl<SysRoleMapper, SysRole> implements SysRoleService {

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> listAllCodes() {
        return list(new LambdaQueryWrapper<SysRole>().select(SysRole::getCode))
                .stream().map(SysRole::getCode).toList();
    }
}
