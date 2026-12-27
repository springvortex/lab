package com.zjc.demo.system.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zjc.demo.common.constant.system.RolePermission;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.common.web.PageResult;
import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.core.audit.AuditLog;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.ratelimit.RepeatSubmit;
import com.zjc.demo.system.dto.MailTemplateDto;
import com.zjc.demo.system.dto.SysMailTemplateVo;
import com.zjc.demo.system.entity.SysMailTemplate;
import com.zjc.demo.system.security.RequiresPermission;
import com.zjc.demo.system.service.SysMailTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 邮件模板接口：CRUD 与分页。模板的 params 是参数契约（发送时校验的依据），
 * 修改模板等于改契约，挂操作审计记录 before/after。
 *
 * <p>
 * Controller 只做路由、参数绑定与权限注解，业务逻辑在 {@code SysMailTemplateServiceImpl}
 * （contentType 校验、params 序列化、唯一键冲突转 409）。
 *
 * @author jiancai.zhong
 */
@RestController
@Slf4j
@Tag(name = "邮件模板", description = "sys_mail_template 单表 CRUD 与分页")
public class MailTemplateController {

    @Resource
    private SysMailTemplateService mailTemplateService;

    /**
     * 新增邮件模板。
     *
     * @param dto 入参
     * @return 新记录主键
     * @throws BusinessException 代码重复抛 409；正文类型非法抛 400
     */
    @PostMapping("/api/sys/mail/templates")
    @RequiresPermission(RolePermission.SYS_MAIL_TEMPLATE_CREATE)
    @AuditLog(action = AuditAction.CREATE, objectType = "SysMailTemplate")
    @RepeatSubmit(intervalSeconds = 2)
    @Operation(summary = "新增邮件模板")
    public ApiResponse<Long> create(@RequestBody @Valid MailTemplateDto dto) {
        return ApiResponse.success(mailTemplateService.createFrom(dto));
    }

    /**
     * 修改邮件模板。
     *
     * @param id  主键
     * @param dto 入参
     * @return 是否更新成功
     * @throws BusinessException 记录不存在抛 404；代码冲突抛 409
     */
    @PutMapping("/api/sys/mail/templates/{id}")
    @RequiresPermission(RolePermission.SYS_MAIL_TEMPLATE_UPDATE)
    @AuditLog(action = AuditAction.UPDATE, objectType = "SysMailTemplate", objectIdParam = "id")
    @Operation(summary = "修改邮件模板")
    public ApiResponse<Boolean> update(@PathVariable Long id, @RequestBody @Valid MailTemplateDto dto) {
        mailTemplateService.updateFrom(id, dto);
        return ApiResponse.success(Boolean.TRUE);
    }

    /**
     * 查询邮件模板详情（params 反序列化为结构化参数声明）。
     *
     * @param id 主键
     * @return 模板白名单视图
     * @throws BusinessException 记录不存在抛 404
     */
    @GetMapping("/api/sys/mail/templates/{id}")
    @RequiresPermission(RolePermission.SYS_MAIL_TEMPLATE_QUERY)
    @Operation(summary = "查询邮件模板详情")
    public ApiResponse<SysMailTemplateVo> detail(@PathVariable Long id) {
        SysMailTemplateVo vo = mailTemplateService.toVoWithParams(mailTemplateService.requireById(id));
        return ApiResponse.success(vo);
    }

    /**
     * 分页查询邮件模板。
     *
     * @param current 页码，从 1 开始
     * @param size    每页条数
     * @param keyword 代码 / 主题关键字，不传不过滤
     * @param enabled 启停状态，不传不过滤
     * @return 分页结果
     */
    @GetMapping("/api/sys/mail/templates")
    @RequiresPermission(RolePermission.SYS_MAIL_TEMPLATE_QUERY)
    @Operation(summary = "分页查询邮件模板")
    public ApiResponse<PageResult<SysMailTemplateVo>> page(@RequestParam(defaultValue = "1") @Min(1) long current,
            @RequestParam(defaultValue = "10") @Min(1) long size,
            @RequestParam(required = false) @Size(max = 64) String keyword,
            @RequestParam(required = false) Integer enabled) {
        IPage<SysMailTemplate> page = mailTemplateService.searchByCondition(new Page<>(current, size), keyword,
                enabled);
        Page<SysMailTemplateVo> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream()
                .<SysMailTemplateVo>map(mailTemplateService::toVoWithParams).toList());
        return ApiResponse.success(PageResult.of(voPage));
    }

    /**
     * 删除邮件模板（逻辑删除）。发送记录保留 template_code 快照，历史不受影响。
     *
     * @param id 主键
     * @return 是否删除成功
     * @throws BusinessException 记录不存在抛 404
     */
    @DeleteMapping("/api/sys/mail/templates/{id}")
    @RequiresPermission(RolePermission.SYS_MAIL_TEMPLATE_DELETE)
    @AuditLog(action = AuditAction.DELETE, objectType = "SysMailTemplate", objectIdParam = "id")
    @Operation(summary = "删除邮件模板（逻辑删除）")
    public ApiResponse<Boolean> delete(@PathVariable Long id) {
        mailTemplateService.requireById(id);
        return ApiResponse.success(mailTemplateService.removeById(id));
    }
}
