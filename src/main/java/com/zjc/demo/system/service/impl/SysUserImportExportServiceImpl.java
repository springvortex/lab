package com.zjc.demo.system.service.impl;

import cn.idev.excel.FastExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zjc.demo.common.constant.system.Gender;
import com.zjc.demo.common.constant.system.UserStatus;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.security.PasswordPolicy;
import com.zjc.demo.system.dto.SysUserExportRow;
import com.zjc.demo.system.dto.SysUserImportRow;
import com.zjc.demo.system.dto.UserImportResultVo;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.SysUserImportExportService;
import com.zjc.demo.system.service.SysUserService;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户导入导出业务服务实现。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Service
public class SysUserImportExportServiceImpl implements SysUserImportExportService {

    /**
     * 导出列的时间格式化器，文本口径与导出模板一致。
     */
    private static final DateTimeFormatter EXPORT_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SysUserService sysUserService;

    private final PasswordEncoder passwordEncoder;

    private final PasswordPolicy passwordPolicy;

    public SysUserImportExportServiceImpl(SysUserService sysUserService,
            PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy) {
        this.sysUserService = sysUserService;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
    }

    /**
     * 导入主流程：第一遍逐行基础校验（必填 / 格式 / 字典取值 / 密码强度）；
     * 第二遍文件内查重 + 库内查重；合法行批量入库。
     *
     * @param file 上传的 xlsx
     * @return 导入结果明细
     * @throws IOException 文件读取失败
     */
    @Override
    public UserImportResultVo importUsers(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), "请选择要导入的 Excel 文件");
        }
        List<SysUserImportRow> rows = FastExcel.read(file.getInputStream())
                .head(SysUserImportRow.class).sheet().doReadSync();

        // 第一遍：逐行基础校验（必填 / 格式 / 字典取值 / 密码强度），失败的进明细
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
        return new UserImportResultVo(rows.size(), toSave.size(), failures);
    }

    /**
     * 导出主流程：size = -1 一次拉全量（导出属低频管理操作，量级可控），
     * 行转导出模型后写响应流。
     *
     * @param response 响应
     * @param keyword  关键字
     * @param status   状态
     * @param deptId   部门主键
     * @throws IOException 响应流写入失败
     */
    @Override
    public void export(HttpServletResponse response, String keyword, Integer status, Long deptId)
            throws IOException {
        IPage<SysUser> page = sysUserService.searchByCondition(new Page<>(1, -1), keyword, status, deptId);
        List<SysUserExportRow> rows = page.getRecords().stream().map(this::toExportRow).toList();

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=users.xlsx");
        FastExcel.write(response.getOutputStream(), SysUserExportRow.class).sheet("用户列表").doWrite(rows);
    }

    /**
     * 导入行基础校验：必填与格式与密码强度，返回 {@code null} 表示合法。
     * 密码强度复用 {@link PasswordPolicy}（与接口入参同一份规则）。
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
        String policyViolation = passwordPolicy.validate(row.getPassword());
        if (policyViolation != null) {
            return policyViolation;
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
     * @param user 用户实体
     * @return 导出行
     */
    private SysUserExportRow toExportRow(SysUser user) {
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
        row.setCreateTime(user.getCreateTime() != null
                ? EXPORT_TIME_FORMATTER.format(user.getCreateTime()) : null);
        return row;
    }
}
