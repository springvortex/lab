package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.system.entity.SysUserRole;

import java.util.List;

/**
 * 用户角色绑定服务。
 *
 * <p>
 * {@link #listRoleCodesByUserId} 是每个带 {@code @RequiresPermission} 注解请求的必经路径，
 * 加了本地缓存；改绑定 / 删角色时必须失效，否则权限变更最长延迟一个 TTL 才生效。
 *
 * @author jiancai.zhong
 */
public interface SysUserRoleService extends IService<SysUserRole> {

    /**
     * 查询用户的有效角色码（未删除行，联 sys_role 取 code）。
     *
     * <p>
     * 缓存 60 秒（Caffeine，见 CacheConfig 的 spec）：鉴权请求频率高、角色变更低频，
     * 用短 TTL 换简单性，变更延迟以秒计可接受；要即时生效就调 {@code evictUserRoles}。
     *
     * @param userId 用户主键
     * @return 角色码列表，未绑定任何角色返回空列表
     */
    List<String> listRoleCodesByUserId(Long userId);

    /**
     * 全量替换用户的角色绑定：先逻辑删除旧绑定，再写入新绑定。
     *
     * @param userId  用户主键
     * @param roleIds 目标角色主键集合，空集合表示清空角色
     */
    void assignRoles(Long userId, List<Long> roleIds);

    /**
     * 删除角色时清掉该角色的全部绑定（逻辑删除）。
     *
     * @param roleId 角色主键
     * @return 删除的绑定行数
     */
    int removeByRoleId(Long roleId);

    /**
     * 手动失效指定用户的角色缓存（权限变更要即时生效时调用）。
     *
     * @param userId 用户主键
     */
    void evictUserRoles(Long userId);
}
