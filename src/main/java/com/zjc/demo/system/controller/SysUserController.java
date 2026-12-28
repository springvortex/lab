package com.zjc.demo.system.controller;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zjc.demo.core.security.CurrentUser;
import com.zjc.demo.common.constant.system.Gender;
import com.zjc.demo.common.constant.system.RolePermission;
import com.zjc.demo.common.constant.system.UserStatus;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.common.web.PageResult;
import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.core.audit.AuditLog;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.ratelimit.RateLimit;
import com.zjc.demo.core.ratelimit.RepeatSubmit;
import com.zjc.demo.system.dto.LoginDto;
import com.zjc.demo.system.dto.LoginVo;
import com.zjc.demo.system.dto.SysUserDto;
import com.zjc.demo.system.dto.SysUserVo;
import com.zjc.demo.system.dto.UserImportResultVo;
import com.zjc.demo.system.converter.SysUserConverter;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.security.RequiresPermission;
import com.zjc.demo.system.service.AuthService;
import com.zjc.demo.system.service.SysUserImportExportService;
import com.zjc.demo.system.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 系统用户接口：CRUD + 分页 + 改状态 + 登录 + 导入导出。
 *
 * <p>
 * Controller 只做路由、参数绑定与权限注解，业务逻辑下沉到
 * {@code AuthService}（登录）/ {@code SysUserImportExportService}（导入导出），
 * 保持薄壳。路径完整写在每个方法上，不在类上挂 {@code @RequestMapping}；
 * 登录名撞唯一索引时就地捕获转为 409，否则会走全局兜底被报成 500。
 *
 * @author jiancai.zhong
 */
@RestController
@Slf4j
@Tag(name = "系统用户", description = "sys_user 单表 CRUD 与分页")
public class SysUserController {

    @Resource
    private SysUserService sysUserService;

    @Resource
    private PasswordEncoder passwordEncoder;

    @Resource
    private AuthService authService;

    @Resource
    private SysUserImportExportService sysUserImportExportService;

    @Resource
    private SysUserConverter sysUserConverter;

    /**
     * 登录：校验密码、刷新最近登录信息并签发 JWT 登录态。业务逻辑见
     * {@link AuthService}（限流、锁定、时序抹平都在服务层）。
     *
     * @param loginDto 登录入参
     * @param request  请求，取客户端 IP 刷 last_login_ip 并做 IP 维度限流
     * @return 登录态：token 请求头名、token 值与用户主键
     * @throws BusinessException IP 被限流或锁定期内抛 429；账号密码不符抛 401；状态非启用抛 403
     */
    @PostMapping("/api/sys/login")
    @Operation(summary = "登录")
    public ApiResponse<LoginVo> login(@RequestBody @Valid LoginDto loginDto, HttpServletRequest request) {
        return ApiResponse.success(authService.login(loginDto, CurrentUser.clientIp(request)));
    }

    /**
     * 新增用户，密码必填，BCrypt 密文落库。
     *
     * @param sysUserDto 入参
     * @return 新记录主键
     * @throws BusinessException 密码为空或强度不足、字典字段取值非法抛 400；登录名已存在抛 409
     */
    @PostMapping("/api/sys/users")
    @RequiresPermission(RolePermission.SYS_USER_CREATE)
    @AuditLog(action = AuditAction.CREATE, objectType = "SysUser")
    @Operation(summary = "新增用户")
    public ApiResponse<Long> create(@RequestBody @Valid SysUserDto sysUserDto) {
        if (!StringUtils.hasText(sysUserDto.getPassword())) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), "密码不能为空", "validation.password.blank");
        }
        validateDictFields(sysUserDto.getGender(), sysUserDto.getStatus());

        // toEntity 不映射 password（明文转密文是业务规则），也不映射服务端掌管的列
        SysUser user = sysUserConverter.toEntity(sysUserDto);
        user.setPassword(passwordEncoder.encode(sysUserDto.getPassword()));
        if (user.getStatus() == null) {
            user.setStatus(UserStatus.ENABLED.getValue());
        }

        try {
            sysUserService.save(user);
        } catch (DuplicateKeyException e) {
            log.warn("新增用户失败，登录名已存在: username={}", user.getUsername(), e);
            throw new BusinessException(ApiResponseConstant.CONFLICT.code(),
                    "登录名「" + user.getUsername() + "」已存在", "error.username.exists", user.getUsername());
        }
        return ApiResponse.success(user.getId());
    }

    /**
     * 查询用户详情。
     *
     * @param id 主键
     * @return 用户白名单视图，密码 / 最近登录 IP / 审计字段不在契约里
     * @throws BusinessException 记录不存在抛 404
     */
    @GetMapping("/api/sys/users/{id}")
    @RequiresPermission(RolePermission.SYS_USER_QUERY)
    @Operation(summary = "查询用户详情")
    public ApiResponse<SysUserVo> detail(@PathVariable Long id) {
        return ApiResponse.success(sysUserConverter.toVo(requireUser(id)));
    }

    /**
     * 分页查询用户。
     *
     * @param current 页码，从 1 开始
     * @param size    每页条数
     * @param keyword 登录名 / 昵称 / 手机号关键字，不传不过滤
     * @param status  状态，不传不过滤
     * @param deptId  部门主键，不传不过滤
     * @return 分页结果
     */
    @GetMapping("/api/sys/users")
    @RequiresPermission(RolePermission.SYS_USER_QUERY)
    @Operation(summary = "分页查询用户")
    public ApiResponse<PageResult<SysUserVo>> page(@RequestParam(defaultValue = "1") @Min(1) long current,
                                                   @RequestParam(defaultValue = "10") @Min(1) long size,
                                                   @RequestParam(required = false) @Size(max = 64, message = "{validation.user.keyword.size}") String keyword,
                                                   @RequestParam(required = false) Integer status, @RequestParam(required = false) Long deptId) {

        IPage<SysUser> page = sysUserService.searchByCondition(new Page<>(current, size), keyword, status, deptId);
        Page<SysUserVo> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(sysUserConverter.toVoList(page.getRecords()));
        return ApiResponse.success(PageResult.of(voPage));
    }

    /**
     * 修改用户。{@code password} 留空表示不改密码，非空时经 BCrypt 加密后落库。
     *
     * <p>
     * 本接口没有并发保护：表没有乐观锁字段，同时改同一行是后写覆盖先写。
     *
     * @param id         主键
     * @param sysUserDto 入参
     * @return 是否更新成功
     * @throws BusinessException 记录不存在抛 404；字典字段取值非法抛 400；登录名冲突抛 409
     */
    @PutMapping("/api/sys/users/{id}")
    @RequiresPermission(RolePermission.SYS_USER_UPDATE)
    @AuditLog(action = AuditAction.UPDATE, objectType = "SysUser", objectIdParam = "id")
    @Operation(summary = "修改用户")
    public ApiResponse<Boolean> update(@PathVariable Long id, @RequestBody @Valid SysUserDto sysUserDto) {
        SysUser existing = requireUser(id);
        validateDictFields(sysUserDto.getGender(), sysUserDto.getStatus());

        // updateEntity 不碰 password：留空表示不改，密文保持原样；非空明文在这里加密覆盖
        sysUserConverter.updateEntity(sysUserDto, existing);
        if (StringUtils.hasText(sysUserDto.getPassword())) {
            existing.setPassword(passwordEncoder.encode(sysUserDto.getPassword()));
        }

        try {
            if (!sysUserService.updateById(existing)) {
                throw new BusinessException(ApiResponseConstant.CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            log.warn("修改用户失败，登录名已存在: id={}, username={}", id, sysUserDto.getUsername(), e);
            throw new BusinessException(ApiResponseConstant.CONFLICT.code(),
                    "登录名「" + sysUserDto.getUsername() + "」已存在");
        }
        if (StringUtils.hasText(sysUserDto.getPassword())) {
            kickSilently(id);
        }
        return ApiResponse.success(Boolean.TRUE);
    }

    /**
     * 修改用户状态。
     *
     * @param id     主键
     * @param status 0 禁用 / 1 启用 / 2 锁定
     * @return 是否更新成功
     * @throws BusinessException 状态取值非法抛 400；记录不存在抛 404
     */
    @PutMapping("/api/sys/users/{id}/status")
    @RequiresPermission(RolePermission.SYS_USER_UPDATE)
    @AuditLog(action = AuditAction.UPDATE, objectType = "SysUser", objectIdParam = "id")
    @Operation(summary = "修改用户状态")
    public ApiResponse<Boolean> changeStatus(@PathVariable Long id, @RequestParam Integer status) {
        if (!UserStatus.isValid(status)) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                    "状态取值非法，可选：" + UserStatus.describeAll());
        }

        SysUser existing = requireUser(id);
        existing.setStatus(status);
        if (!sysUserService.updateById(existing)) {
            throw new BusinessException(ApiResponseConstant.CONFLICT);
        }
        if (status != UserStatus.ENABLED.getValue()) {
            // 禁用 / 锁定立即生效：已登录会话全部失效，不踢则状态形同虚设
            kickSilently(id);
        }
        return ApiResponse.success(Boolean.TRUE);
    }

    /**
     * 删除用户（逻辑删除），行仍在库里。
     *
     * @param id 主键
     * @return 是否删除成功
     * @throws BusinessException 记录不存在抛 404
     */
    @DeleteMapping("/api/sys/users/{id}")
    @RequiresPermission(RolePermission.SYS_USER_DELETE)
    @AuditLog(action = AuditAction.DELETE, objectType = "SysUser", objectIdParam = "id")
    @Operation(summary = "删除用户（逻辑删除）")
    public ApiResponse<Boolean> delete(@PathVariable Long id) {
        requireUser(id);
        Boolean removed = sysUserService.removeById(id);
        if (Boolean.TRUE.equals(removed)) {
            kickSilently(id);
        }
        return ApiResponse.success(removed);
    }

    /**
     * 踢人下线：管理员强制让指定账号的全部登录端立即失效（Mixin 模式下删除 Redis 会话）。
     *
     * <p>
     * 幂等语义：账号本就不在线时返回成功提示，不报错——管理员在列表页反复点击无需区分。
     *
     * @param id 目标用户主键
     * @return 操作结果描述
     * @throws BusinessException 用户不存在抛 404
     */
    @PostMapping("/api/sys/users/{id}/kick")
    @RequiresPermission(RolePermission.SYS_USER_KICK)
    @AuditLog(action = AuditAction.KICK, objectType = "SysUser", objectIdParam = "id")
    @Operation(summary = "踢人下线（强制该账号全部端失效）")
    public ApiResponse<Void> kick(@PathVariable Long id) {
        requireUser(id);
        try {
            StpUtil.kickout(id);
            return ApiResponse.successMessage("已踢下线");
        } catch (NotLoginException e) {
            return ApiResponse.successMessage("该账号当前无在线会话");
        }
    }

    /**
     * 导出用户 Excel：全量导出（不分页），行转导出模型后写响应流。
     * 导出是重操作，挂 {@code @RateLimit} 演示通用限流：同一用户 60 秒最多 5 次，超限 429。
     *
     * @param response 响应，Excel 直接写入
     * @param keyword  登录名 / 昵称 / 手机号关键字，不传不过滤
     * @param status   状态，不传不过滤
     * @param deptId   部门主键，不传不过滤
     * @throws IOException 响应流写入失败
     * @throws BusinessException 60 秒内导出超过 5 次抛 429
     */
    @GetMapping("/api/sys/users/export")
    @RequiresPermission(RolePermission.SYS_USER_EXPORT)
    @RateLimit(dimension = RateLimit.Dimension.USER, max = 5, windowSeconds = 60)
    @Operation(summary = "导出用户 Excel")
    public void export(HttpServletResponse response, @RequestParam(required = false) @Size(max = 64) String keyword,
                       @RequestParam(required = false) Integer status, @RequestParam(required = false) Long deptId)
            throws IOException {
        sysUserImportExportService.export(response, keyword, status, deptId);
    }

    /**
     * 导入用户 Excel：逐行校验，文件内与库内重复都提前拦截，合法行批量入库。
     * 挂了 {@code @RepeatSubmit} 演示防重复提交（同一用户 10 秒内相同文件重复提交直接 400）。
     *
     * @param file 上传的 xlsx（multipart 字段名固定 file，表头与 SysUserImportRow 一致）
     * @return 总行数、成功行数与失败行明细
     * @throws IOException 文件读取失败
     * @throws BusinessException 空文件抛 400；并发唯一键冲突抛 409
     */
    @PostMapping("/api/sys/users/import")
    @RequiresPermission(RolePermission.SYS_USER_IMPORT)
    @RepeatSubmit(intervalSeconds = 10)
    @Operation(summary = "导入用户 Excel")
    public ApiResponse<UserImportResultVo> importUsers(@RequestParam("file") MultipartFile file) throws IOException {
        return ApiResponse.success(sysUserImportExportService.importUsers(file));
    }

    /**
     * 校验字典字段取值：{@code null} 表示不传（新增时由服务端给默认值），非空必须落在枚举范围内。
     *
     * @param gender 性别
     * @param status 状态
     * @throws BusinessException 取值非法抛 400
     */
    private void validateDictFields(Integer gender, Integer status) {
        if (gender != null && !Gender.isValid(gender)) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                    "性别取值非法，可选：" + Gender.describeAll());
        }
        if (status != null && !UserStatus.isValid(status)) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                    "状态取值非法，可选：" + UserStatus.describeAll());
        }
    }


    /**
     * 幂等踢下线：写操作（改密 / 禁用 / 锁定 / 删除）后让目标账号全部登录端立即失效。
     * 账号本就不在线时静默跳过——与 kick 接口的幂等语义一致，但不产生响应文案。
     *
     * @param id 目标用户主键
     */
    private void kickSilently(Long id) {
        try {
            StpUtil.kickout(id);
            log.info("写操作后已踢下线: userId={}", id);
        } catch (NotLoginException e) {
            // 无在线会话：预期路径，静默跳过
        }
    }

    /**
     * 取用户记录，不存在时抛 404。
     *
     * @param id 主键
     * @return 用户实体
     * @throws BusinessException 记录不存在抛 404
     */
    private SysUser requireUser(Long id) {
        SysUser user = sysUserService.getById(id);
        if (user == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        return user;
    }
}
