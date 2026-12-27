package com.zjc.demo.system.controller;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import cn.idev.excel.FastExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zjc.demo.common.constant.system.Gender;
import com.zjc.demo.common.constant.system.RolePermission;
import com.zjc.demo.common.constant.system.UserStatus;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.common.web.PageResult;
import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.core.audit.AuditLog;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.ratelimit.RateLimit;
import com.zjc.demo.core.ratelimit.RepeatSubmit;
import com.zjc.demo.system.dto.LoginDto;
import com.zjc.demo.system.dto.LoginVo;
import com.zjc.demo.system.dto.SysUserDto;
import com.zjc.demo.system.dto.SysUserExportRow;
import com.zjc.demo.system.dto.SysUserImportRow;
import com.zjc.demo.system.dto.SysUserVo;
import com.zjc.demo.system.dto.UserImportResultVo;
import com.zjc.demo.system.converter.SysUserConverter;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.security.RequiresPermission;
import com.zjc.demo.system.service.LoginAttemptService;
import com.zjc.demo.system.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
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
     * DTO / Entity 编译期映射（MapStruct）：出参走白名单 Vo，审计与敏感字段不进契约。
     */
    @Resource
    private SysUserConverter sysUserConverter;

    /**
     * 新增用户，密码必填，BCrypt 密文落库。
     *
     * @param sysUserDto 入参
     * @return 新记录主键
     * @throws BusinessException 密码为空或字典字段取值非法抛 400；登录名已存在抛 409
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
                                                   @RequestParam(required = false) @Size(max = 64, message = "关键字不能超过 64 个字符") String keyword,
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
        return ApiResponse.success(sysUserService.removeById(id));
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
     * 登录：校验密码、刷新最近登录信息并签发 JWT 登录态。
     *
     * <p>
     * 失败锁定按登录名与客户端 IP 两个维度在内存里计数（见 {@link LoginAttemptService}）：
     * 登录名连续失败 5 次锁 15 分钟，IP 窗口内失败过多则限流，均与 {@code UserStatus.LOCKED}
     * 的手工锁号互不影响。用户不存在与密码错误返回同一提示防枚举，用户不存在时对假密文跑一次
     * {@code matches} 抹平时序差异。登录态为 JWT Mixin 模式（见 SaTokenAuthConfig）：token 携带
     * 身份、会话存 Redis，管理员可按账号踢下线（kick 接口），登出 / 换发见 AuthController。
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
            throw new BusinessException(ApiResponseConstant.TOO_MANY_REQUESTS.code(), "请求过于频繁，请稍后再试", "error.429");
        }
        if (loginAttemptService.isLocked(username)) {
            throw new BusinessException(ApiResponseConstant.TOO_MANY_REQUESTS.code(),
                    "失败次数过多，账号已临时锁定，请稍后再试", "error.login.locked");
        }

        SysUser user = sysUserService.getByUsername(username);
        if (user == null) {
            passwordEncoder.matches(loginDto.getPassword(), DUMMY_PASSWORD_HASH);
            recordLoginFailure(username, ip);
            throw new BusinessException(ApiResponseConstant.UNAUTHORIZED.code(), "用户名或密码错误", "error.login.failed");
        }
        if (!passwordEncoder.matches(loginDto.getPassword(), user.getPassword())) {
            recordLoginFailure(username, ip);
            throw new BusinessException(ApiResponseConstant.UNAUTHORIZED.code(), "用户名或密码错误", "error.login.failed");
        }
        if (!Integer.valueOf(UserStatus.ENABLED.getValue()).equals(user.getStatus())) {
            throw new BusinessException(ApiResponseConstant.FORBIDDEN.code(), "账号已被禁用或锁定", "error.login.disabled");
        }

        loginAttemptService.clear(username);
        user.setLastLoginTime(LocalDateTime.now());
        user.setLastLoginIp(ip);
        sysUserService.updateById(user);
        // Mixin 模式：token 是 JWT（携带身份），会话落 Redis——登出/踢人/换发作废都靠会话记录；
        // username 写进 JWT extra，接口日志的 username 冗余列从 token 解析，落库不用查库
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
     * 导出用户 Excel：按分页查询的同一条件全量拉取（不分页），行转导出模型后写响应流。
     *
     * <p>
     * 导出是重操作，挂 {@code @RateLimit} 演示通用限流：同一用户 60 秒最多 5 次，超限 429。
     * 注意本接口返回 {@code void}（响应体是文件流），接口日志的返回值列为空属预期。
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
        // size = -1 时 MyBatis-Plus 不追加 LIMIT，一次拉全量；导出属低频管理操作，量级可控
        IPage<SysUser> page = sysUserService.searchByCondition(new Page<>(1, -1), keyword, status, deptId);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        List<SysUserExportRow> rows = page.getRecords().stream().map(user -> toExportRow(user, formatter)).toList();

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=users.xlsx");
        FastExcel.write(response.getOutputStream(), SysUserExportRow.class).sheet("用户列表").doWrite(rows);
    }

    /**
     * 导入用户 Excel：逐行校验，文件内与库内重复都提前拦截，合法行批量入库（BCrypt 加密）。
     *
     * <p>
     * 不做「整批全有或全无」：失败行收集进结果明细返回，其余行照常入库，导入体验更好；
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
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), "请选择要导入的 Excel 文件");
        }
        List<SysUserImportRow> rows = FastExcel.read(file.getInputStream())
                .head(SysUserImportRow.class).sheet().doReadSync();

        // 第一遍：逐行基础校验（必填 / 格式 / 字典取值），失败的进明细
        record PendingRow(int rowNo, SysUserImportRow source, SysUser user) {
        }
        List<PendingRow> pending = new ArrayList<>();
        List<UserImportResultVo.FailureRow> failures = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            SysUserImportRow row = rows.get(i);
            String error = validateImportRow(row);
            if (error != null) {
                failures.add(new UserImportResultVo.FailureRow(i + 1, row.getUsername(), error));
                continue;
            }
            pending.add(new PendingRow(i + 1, row, toImportUser(row)));
        }

        // 第二遍：文件内查重（同登录名只允许出现一次）+ 库内查重（未删除行唯一索引的语义前置化）
        Set<String> seen = new HashSet<>();
        List<PendingRow> deduped = new ArrayList<>();
        for (PendingRow item : pending) {
            if (!seen.add(item.user().getUsername())) {
                failures.add(new UserImportResultVo.FailureRow(item.rowNo(), item.source().getUsername(),
                        "登录名在文件内重复"));
            } else {
                deduped.add(item);
            }
        }
        List<SysUser> toSave = new ArrayList<>();
        if (!deduped.isEmpty()) {
            Set<String> usernames = deduped.stream().map(item -> item.user().getUsername())
                    .collect(Collectors.toSet());
            Set<String> existing = sysUserService.list(new LambdaQueryWrapper<SysUser>()
                            .in(SysUser::getUsername, usernames))
                    .stream().map(SysUser::getUsername).collect(Collectors.toSet());
            for (PendingRow item : deduped) {
                if (existing.contains(item.user().getUsername())) {
                    failures.add(new UserImportResultVo.FailureRow(item.rowNo(), item.source().getUsername(),
                            "登录名已存在"));
                } else {
                    toSave.add(item.user());
                }
            }
        }
        if (!toSave.isEmpty()) {
            sysUserService.saveBatch(toSave);
        }
        log.info("用户 Excel 导入完成: total={}, success={}, failed={}", rows.size(), toSave.size(), failures.size());
        return ApiResponse.success(new UserImportResultVo(rows.size(), toSave.size(), failures));
    }

    /**
     * 导入行基础校验：必填与格式，返回 {@code null} 表示合法。
     *
     * @param row 导入行
     * @return 失败原因，合法返回 {@code null}
     */
    private String validateImportRow(SysUserImportRow row) {
        if (row.getUsername() == null || row.getUsername().isBlank()) {
            return "登录名不能为空";
        }
        if (row.getUsername().length() > 64) {
            return "登录名不能超过 64 个字符";
        }
        if (row.getPassword() == null || row.getPassword().isBlank()) {
            return "密码不能为空";
        }
        if (row.getPassword().length() > 128) {
            return "密码不能超过 128 个字符";
        }
        if (row.getPhone() != null && !row.getPhone().isBlank()
                && !row.getPhone().matches("^1[3-9]\\d{9}$")) {
            return "手机号格式不正确";
        }
        if (row.getEmail() != null && !row.getEmail().isBlank()
                && !row.getEmail().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            return "邮箱格式不正确";
        }
        if (row.getGender() != null && !Gender.isValid(row.getGender())) {
            return "性别取值非法，可选：" + Gender.describeAll();
        }
        return null;
    }

    /**
     * 导入行转实体：BCrypt 加密，状态固定启用，性别空值交给数据库默认列值。
     *
     * @param row 导入行
     * @return 待入库实体
     */
    private SysUser toImportUser(SysUserImportRow row) {
        SysUser user = new SysUser();
        user.setUsername(row.getUsername());
        user.setPassword(passwordEncoder.encode(row.getPassword()));
        user.setNickname(row.getNickname());
        user.setRealName(row.getRealName());
        user.setPhone(row.getPhone());
        user.setEmail(row.getEmail());
        user.setGender(row.getGender());
        user.setStatus(UserStatus.ENABLED.getValue());
        return user;
    }

    /**
     * 实体转导出行：字典列转文本，密文与审计字段不出现在导出文件里。
     *
     * @param user      用户实体
     * @param formatter 时间格式化器
     * @return 导出行
     */
    private SysUserExportRow toExportRow(SysUser user, DateTimeFormatter formatter) {
        SysUserExportRow row = new SysUserExportRow();
        row.setUsername(user.getUsername());
        row.setNickname(user.getNickname());
        row.setRealName(user.getRealName());
        row.setPhone(user.getPhone());
        row.setEmail(user.getEmail());
        // 文本口径与 Gender / UserStatus 枚举注释一致：0 未知、1 男、2 女；0 禁用、1 启用、2 锁定
        row.setGender(switch (user.getGender() == null ? 0 : user.getGender()) {
            case 1 -> "男";
            case 2 -> "女";
            default -> "未知";
        });
        row.setStatus(switch (user.getStatus() == null ? 1 : user.getStatus()) {
            case 0 -> "禁用";
            case 2 -> "锁定";
            case 1 -> "启用";
            default -> "未知";
        });
        row.setCreateTime(user.getCreateTime() != null ? formatter.format(user.getCreateTime()) : null);
        return row;
    }
}
