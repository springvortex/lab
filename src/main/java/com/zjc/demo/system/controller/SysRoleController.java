package com.zjc.demo.system.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zjc.demo.common.constant.system.RolePermission;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.common.web.PageResult;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.SysRoleDto;
import com.zjc.demo.system.dto.SysRoleVo;
import com.zjc.demo.system.converter.SysRoleConverter;
import com.zjc.demo.system.entity.SysRole;
import com.zjc.demo.system.security.RequiresPermission;
import com.zjc.demo.system.service.SysRoleService;
import com.zjc.demo.system.service.SysUserRoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 角色与用户角色绑定接口：角色 CRUD（最小集）+ 用户角色分配。
 *
 * <p>
 * 权限点见 {@link RolePermission}；角色码是权限映射锚点，删除内置 admin 角色会让所有
 * 靠它的账号失去全量权限，代码不做保护（脚手架信任管理员操作），fork 有审计诉求再加。
 *
 * @author jiancai.zhong
 */
@RestController
@Slf4j
@Tag(name = "系统角色", description = "sys_role / sys_user_role 管理")
public class SysRoleController {

    @Resource
    private SysRoleService sysRoleService;

    @Resource
    private SysUserRoleService sysUserRoleService;

    /**
     * Entity / 出参视图的编译期映射（MapStruct 白名单语义）。
     */
    @Resource
    private SysRoleConverter sysRoleConverter;

    /**
     * 新建角色。角色码撞唯一索引时就地捕获转 409。
     *
     * @param sysRoleDto 入参
     * @return 新角色主键
     * @throws BusinessException 角色码已存在抛 409
     */
    @PostMapping("/api/sys/roles")
    @RequiresPermission(RolePermission.SYS_ROLE_MANAGE)
    @Operation(summary = "新建角色")
    public ApiResponse<Long> create(@RequestBody @Valid SysRoleDto sysRoleDto) {
        SysRole role = new SysRole();
        role.setCode(sysRoleDto.code());
        role.setName(sysRoleDto.name());
        role.setRemark(sysRoleDto.remark());
        try {
            sysRoleService.save(role);
        } catch (DuplicateKeyException e) {
            log.warn("新建角色失败，角色码已存在: code={}", role.getCode(), e);
            throw new BusinessException(ApiResponseConstant.CONFLICT.code(),
                    "角色码「" + role.getCode() + "」已存在");
        }
        return ApiResponse.success(role.getId());
    }

    /**
     * 删除角色（逻辑删除），并清掉该角色的全部用户绑定（同步失效角色码缓存）。
     *
     * <p>
     * 两步操作未加事务：跨 Service 的级联删除在脚手架层暂不引入分布式事务，
     * 失败重跑即可收敛（均为幂等的逻辑删除）；fork 有强一致诉求再聚合。
     *
     * @param id 角色主键
     * @return 是否删除成功
     * @throws BusinessException 角色不存在抛 404
     */
    @DeleteMapping("/api/sys/roles/{id}")
    @RequiresPermission(RolePermission.SYS_ROLE_MANAGE)
    @Operation(summary = "删除角色（逻辑删除，级联解绑）")
    public ApiResponse<Boolean> delete(@PathVariable Long id) {
        SysRole existing = sysRoleService.getById(id);
        if (existing == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        sysUserRoleService.removeByRoleId(id);
        return ApiResponse.success(sysRoleService.removeById(id));
    }

    /**
     * 分页查询角色。
     *
     * @param current 页码，从 1 开始
     * @param size    每页条数
     * @return 分页结果
     */
    @GetMapping("/api/sys/roles")
    @RequiresPermission(RolePermission.SYS_ROLE_MANAGE)
    @Operation(summary = "分页查询角色")
    public ApiResponse<PageResult<SysRoleVo>> page(@RequestParam(defaultValue = "1") @Min(1) long current,
                                                   @RequestParam(defaultValue = "10") @Min(1) long size) {
        IPage<SysRole> page = sysRoleService.page(new Page<>(current, size));
        Page<SysRoleVo> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(sysRoleConverter.toVoList(page.getRecords()));
        return ApiResponse.success(PageResult.of(voPage));
    }

    /**
     * 全量替换用户角色绑定：传空集合即清空该用户全部角色。
     *
     * <p>
     * 绑定变更会失效该用户的角色码缓存（SysUserRoleService 内处理），权限即时生效。
     *
     * @param id      用户主键
     * @param roleIds 目标角色主键集合
     * @return 是否成功
     * @throws BusinessException 存在无效角色抛 400
     */
    @PutMapping("/api/sys/users/{id}/roles")
    @RequiresPermission(RolePermission.SYS_USER_ROLE_ASSIGN)
    @Operation(summary = "分配用户角色（全量替换）")
    public ApiResponse<Boolean> assign(@PathVariable Long id, @RequestBody List<Long> roleIds) {
        if (roleIds != null && !roleIds.isEmpty()) {
            List<Long> validIds = sysRoleService.listByIds(roleIds).stream().map(SysRole::getId).toList();
            if (validIds.size() != roleIds.stream().distinct().count()) {
                throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), "存在无效的角色 ID");
            }
        }
        sysUserRoleService.assignRoles(id, roleIds);
        return ApiResponse.success(Boolean.TRUE);
    }

    /**
     * 查询用户的角色码列表。
     *
     * @param id 用户主键
     * @return 角色码列表
     */
    @GetMapping("/api/sys/users/{id}/roles")
    @RequiresPermission(RolePermission.SYS_USER_QUERY)
    @Operation(summary = "查询用户角色码")
    public ApiResponse<List<String>> userRoles(@PathVariable Long id) {
        return ApiResponse.success(sysUserRoleService.listRoleCodesByUserId(id));
    }
}
