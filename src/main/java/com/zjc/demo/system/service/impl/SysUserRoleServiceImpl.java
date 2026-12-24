package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.system.entity.SysRole;
import com.zjc.demo.system.entity.SysUserRole;
import com.zjc.demo.system.mapper.SysUserRoleMapper;
import com.zjc.demo.system.service.SysRoleService;
import com.zjc.demo.system.service.SysUserRoleService;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * {@link SysUserRoleService} 实现。
 *
 * <p>
 * 缓存策略：角色码查询是鉴权热路径，{@code sys:user:roles} 用 Caffeine 缓存 60 秒；
 * 一切改变绑定的操作（{@link #assignRoles}、{@link #removeByRoleId}）都同步失效缓存，
 * 正常变更路径不存在权限延迟生效问题。
 *
 * @author jiancai.zhong
 */
@Service
public class SysUserRoleServiceImpl extends ServiceImpl<SysUserRoleMapper, SysUserRole>
        implements SysUserRoleService {

    /**
     * 角色码缓存名，与 CacheConfig 的 Caffeine spec 对应。
     */
    public static final String CACHE_USER_ROLES = "sys:user:roles";

    @Resource
    private SysRoleService sysRoleService;

    /**
     * {@inheritDoc}
     */
    @Override
    @Cacheable(cacheNames = CACHE_USER_ROLES, key = "#userId", unless = "#result.isEmpty()")
    public List<String> listRoleCodesByUserId(Long userId) {
        // 联 sys_role 取角色码：绑定表只存 role_id，权限映射锚点是 code
        List<Long> roleIds = list(new LambdaQueryWrapper<SysUserRole>()
                .select(SysUserRole::getRoleId)
                .eq(SysUserRole::getUserId, userId))
                .stream().map(SysUserRole::getRoleId).toList();
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return sysRoleService.listByIds(roleIds).stream().map(SysRole::getCode).toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(cacheNames = CACHE_USER_ROLES, key = "#userId")
    public void assignRoles(Long userId, List<Long> roleIds) {
        // 旧绑定逻辑删除（remove 走 @TableLogic，等价 UPDATE SET deleted=1），新绑定全量写入
        remove(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId));
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        List<SysUserRole> bindings = roleIds.stream().distinct().map(roleId -> {
            SysUserRole binding = new SysUserRole();
            binding.setUserId(userId);
            binding.setRoleId(roleId);
            return binding;
        }).toList();
        saveBatch(bindings);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @CacheEvict(cacheNames = CACHE_USER_ROLES, allEntries = true)
    public int removeByRoleId(Long roleId) {
        boolean removed = remove(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getRoleId, roleId));
        return removed ? 1 : 0;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @CacheEvict(cacheNames = CACHE_USER_ROLES, key = "#userId")
    public void evictUserRoles(Long userId) {
        // 方法体为空：@CacheEvict 由 AOP 完成，调用方必须从 Spring 代理调用本方法才生效
    }
}
