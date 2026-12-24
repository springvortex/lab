package com.zjc.demo.system.controller;

import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zjc.demo.common.constant.system.Gender;
import com.zjc.demo.common.constant.system.UserStatus;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.common.web.PageResult;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.LoginDto;
import com.zjc.demo.system.dto.LoginVo;
import com.zjc.demo.system.dto.SysUserDto;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.LoginAttemptService;
import com.zjc.demo.system.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import org.springframework.beans.BeanUtils;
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

/**
 * 系统用户接口：CRUD + 分页 + 改状态。
 *
 * <p>
 * 路径完整写在每个方法上，不在类上挂 {@code @RequestMapping}。登录名撞唯一索引时
 * 就地捕获转为 409，否则会走全局兜底被报成 500。
 *
 * @author jiancai.zhong
 */
@RestController
@Slf4j
@Tag(name = "系统用户", description = "sys_user 单表 CRUD 与分页")
public class SysUserController {

    /**
     * 用户不存在时用于抹平时序差异的假 BCrypt 密文，不对应任何真实密码。
     */
    private static final String DUMMY_PASSWORD_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    @Resource
    private SysUserService sysUserService;

    @Resource
    private PasswordEncoder passwordEncoder;

    @Resource
    private LoginAttemptService loginAttemptService;

    /**
     * 新增用户，密码必填，BCrypt 密文落库。
     *
     * @param sysUserDto 入参
     * @return 新记录主键
     * @throws BusinessException 密码为空或字典字段取值非法抛 400；登录名已存在抛 409
     */
    @PostMapping("/api/sys/users")
    @Operation(summary = "新增用户")
    public ApiResponse<Long> create(@RequestBody @Valid SysUserDto sysUserDto) {
        if (!StringUtils.hasText(sysUserDto.getPassword())) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), "密码不能为空");
        }
        validateDictFields(sysUserDto.getGender(), sysUserDto.getStatus());

        SysUser user = new SysUser();
        // 入参不含 id / deleted / 审计字段，这里拷不到服务端掌管的值
        BeanUtils.copyProperties(sysUserDto, user);
        user.setPassword(passwordEncoder.encode(sysUserDto.getPassword()));
        if (user.getStatus() == null) {
            user.setStatus(UserStatus.ENABLED.getValue());
        }

        try {
            sysUserService.save(user);
        } catch (DuplicateKeyException e) {
            log.warn("新增用户失败，登录名已存在: username={}", user.getUsername(), e);
            throw new BusinessException(ApiResponseConstant.CONFLICT.code(), "登录名「" + user.getUsername() + "」已存在");
        }
        return ApiResponse.success(user.getId());
    }

    /**
     * 查询用户详情。
     *
     * @param id 主键
     * @return 用户信息，不含密码
     * @throws BusinessException 记录不存在抛 404
     */
    @GetMapping("/api/sys/users/{id}")
    @Operation(summary = "查询用户详情")
    public ApiResponse<SysUser> detail(@PathVariable Long id) {
        return ApiResponse.success(withoutPassword(requireUser(id)));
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
    @Operation(summary = "分页查询用户")
    public ApiResponse<PageResult<SysUser>> page(@RequestParam(defaultValue = "1") @Min(1) long current,
                                                 @RequestParam(defaultValue = "10") @Min(1) long size,
                                                 @RequestParam(required = false) @Size(max = 64, message = "关键字不能超过 64 个字符") String keyword,
                                                 @RequestParam(required = false) Integer status, @RequestParam(required = false) Long deptId) {

        IPage<SysUser> page = sysUserService.searchByCondition(new Page<>(current, size), keyword, status, deptId);
        page.getRecords().forEach(user -> user.setPassword(null));
        return ApiResponse.success(PageResult.of(page));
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
    @Operation(summary = "修改用户")
    public ApiResponse<Boolean> update(@PathVariable Long id, @RequestBody @Valid SysUserDto sysUserDto) {
        SysUser existing = requireUser(id);
        validateDictFields(sysUserDto.getGender(), sysUserDto.getStatus());
        String originalPassword = existing.getPassword();

        // 入参覆盖不到 createBy / createTime，它们天然保持原样
        BeanUtils.copyProperties(sysUserDto, existing);
        if (!StringUtils.hasText(sysUserDto.getPassword())) {
            existing.setPassword(originalPassword);
        } else {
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
    @Operation(summary = "删除用户（逻辑删除）")
    public ApiResponse<Boolean> delete(@PathVariable Long id) {
        requireUser(id);
        return ApiResponse.success(sysUserService.removeById(id));
    }

    /**
     * 登录：校验密码、刷新最近登录信息并签发 JWT 登录态。
     *
     * <p>
     * 失败锁定按登录名与客户端 IP 两个维度在内存里计数（见 {@link LoginAttemptService}）：
     * 登录名连续失败 5 次锁 15 分钟，IP 窗口内失败过多则限流，均与 {@code UserStatus.LOCKED}
     * 的手工锁号互不影响。用户不存在与密码错误返回同一提示防枚举，用户不存在时对假密文跑一次
     * {@code matches} 抹平时序差异。登录态用 Sa-Token 的无状态 JWT（见 SaTokenAuthConfig）：
     * 服务端不存会话，不能踢人下线、不能续期，登出由前端丢弃 token 完成。
     *
     * @param loginDto 登录入参
     * @param request  请求，取客户端 IP 刷 last_login_ip 并做 IP 维度限流
     * @return 登录态：token 请求头名、token 值与用户主键
     * @throws BusinessException IP 被限流或锁定期内抛 429；账号密码不符抛 401；状态非启用抛 403
     */
    @PostMapping("/api/sys/login")
    @Operation(summary = "登录")
    public ApiResponse<LoginVo> login(@RequestBody @Valid LoginDto loginDto, HttpServletRequest request) {
        String username = loginDto.getUsername();
        String ip = clientIp(request);
        if (loginAttemptService.isIpThrottled(ip)) {
            throw new BusinessException(ApiResponseConstant.TOO_MANY_REQUESTS.code(), "请求过于频繁，请稍后再试");
        }
        if (loginAttemptService.isLocked(username)) {
            throw new BusinessException(ApiResponseConstant.TOO_MANY_REQUESTS.code(),
                    "失败次数过多，账号已临时锁定，请稍后再试");
        }

        SysUser user = sysUserService.getByUsername(username);
        if (user == null) {
            passwordEncoder.matches(loginDto.getPassword(), DUMMY_PASSWORD_HASH);
            recordLoginFailure(username, ip);
            throw new BusinessException(ApiResponseConstant.UNAUTHORIZED.code(), "用户名或密码错误");
        }
        if (!passwordEncoder.matches(loginDto.getPassword(), user.getPassword())) {
            recordLoginFailure(username, ip);
            throw new BusinessException(ApiResponseConstant.UNAUTHORIZED.code(), "用户名或密码错误");
        }
        if (!Integer.valueOf(UserStatus.ENABLED.getValue()).equals(user.getStatus())) {
            throw new BusinessException(ApiResponseConstant.FORBIDDEN.code(), "账号已被禁用或锁定");
        }

        loginAttemptService.clear(username);
        user.setLastLoginTime(LocalDateTime.now());
        user.setLastLoginIp(ip);
        sysUserService.updateById(user);
        // 无状态 JWT：签发即返回，服务端不落会话；username 写进 JWT extra，
        // 接口日志的 username 冗余列从 token 解析，落库不用查库
        StpUtil.login(user.getId(), new SaLoginParameter().setExtra(SaTokenAuthConfig.USERNAME_EXTRA,
                user.getUsername()));
        SaTokenInfo tokenInfo = StpUtil.getTokenInfo();
        return ApiResponse.success(new LoginVo(tokenInfo.getTokenName(), tokenInfo.getTokenValue(), user.getId()));
    }

    /**
     * 登录失败同时记用户名与 IP 两个维度的计数。
     *
     * @param username 登录名
     * @param ip       客户端 IP
     */
    private void recordLoginFailure(String username, String ip) {
        loginAttemptService.recordFailure(username);
        loginAttemptService.recordIpFailure(ip);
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
     * 取客户端 IP：走网关时优先 X-Forwarded-For 的第一个值，否则取直连地址。
     *
     * @param request 当前请求
     * @return 客户端 IP
     */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return StringUtils.hasText(forwarded) ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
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

    /**
     * 剥离密码后再返回，密文也不该出现在接口契约里。
     *
     * @param user 用户实体
     * @return 同一个对象，密码已置空
     */
    private SysUser withoutPassword(SysUser user) {
        user.setPassword(null);
        return user;
    }
}
