package com.zjc.demo.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.mapper.SysUserMapper;
import com.zjc.demo.system.service.SysUserService;
import org.springframework.stereotype.Service;

/**
 * {@link SysUserService} 的实现，需要 Mapper 时直接用父类的 {@code baseMapper}。
 *
 * @author jiancai.zhong
 */
@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements SysUserService {

    /**
     * {@inheritDoc}
     *
     * @param username 登录名
     * @return 用户；不存在返回 {@code null}
     */
    @Override
    public SysUser getByUsername(String username) {
        // lambdaQuery 自动拼 deleted = 0，已逻辑删除的账号查不到
        return lambdaQuery().eq(SysUser::getUsername, username).one();
    }

    /**
     * {@inheritDoc}
     *
     * @param page    分页参数
     * @param keyword 登录名 / 昵称 / 手机号关键字，为空不过滤
     * @param status  状态，为空不过滤
     * @param deptId  部门主键，为空不过滤
     * @return 分页结果
     */
    @Override
    public IPage<SysUser> searchByCondition(IPage<SysUser> page, String keyword, Integer status, Long deptId) {
        return baseMapper.selectByCondition(page, escapeLike(keyword), status, deptId);
    }

    /**
     * 转义 LIKE / ILIKE 通配符，避免用户输入 {@code %} / {@code _} 触发全表模糊。
     * XML 里配套 {@code ESCAPE '\'}。
     *
     * @param keyword 原始关键字
     * @return 转义后的关键字，入参 {@code null} 原样返回
     */
    static String escapeLike(String keyword) {
        return keyword == null ? null
                : keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
