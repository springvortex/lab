package com.zjc.demo.system.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zjc.demo.common.constant.system.RolePermission;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.common.web.PageResult;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.ratelimit.RateLimit;
import com.zjc.demo.system.dto.MailSendDto;
import com.zjc.demo.system.dto.SysMailRecordDetailVo;
import com.zjc.demo.system.dto.SysMailRecordVo;
import com.zjc.demo.system.entity.SysMailRecord;
import com.zjc.demo.system.security.RequiresPermission;
import com.zjc.demo.system.service.MailSendService;
import com.zjc.demo.system.service.SysMailRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 邮件发送与记录接口：管理端测试发送、记录查询与失败重发。
 *
 * <p>
 * 业务代码内部发邮件直接注入 {@code MailService}（本包的 {@code MailSendService}），
 * 不走 HTTP。发送是重操作挂 {@code @RateLimit} 防滥用；重发按记录参数快照回放。
 *
 * @author jiancai.zhong
 */
@RestController
@Tag(name = "邮件发送记录", description = "发送 / 记录查询 / 失败重发")
public class MailRecordController {

    @Resource
    private SysMailRecordService mailRecordService;

    @Resource
    private MailSendService mailSendService;

    /**
     * 测试发送：走与业务内部一致的完整校验链（模板 / 参数 / 附件），落记录并投递。
     * 默认异步；传 {@code async=false} 时同步等待 SMTP 结果，返回即终态。
     *
     * @param dto 发送入参
     * @return 发送记录主键
     * @throws BusinessException 模板缺失 404 / 停用 400 / 参数不符 400 / 附件非法 400
     * @throws BusinessException 同一用户 60 秒内发送超过 5 次抛 429
     */
    @PostMapping("/api/sys/mail/send")
    @RequiresPermission(RolePermission.SYS_MAIL_SEND)
    @RateLimit(dimension = RateLimit.Dimension.USER, max = 5, windowSeconds = 60)
    @Operation(summary = "发送邮件（管理端测试发送）")
    public ApiResponse<Long> send(@RequestBody @Valid MailSendDto dto) {
        return ApiResponse.success(mailSendService.send(dto));
    }

    /**
     * 分页查询发送记录。
     *
     * @param current      页码，从 1 开始
     * @param size         每页条数
     * @param templateCode 模板代码，不传不过滤
     * @param status       状态，不传不过滤
     * @param receiver     收件人关键字（like），不传不过滤
     * @return 分页结果
     */
    @GetMapping("/api/sys/mail/records")
    @RequiresPermission(RolePermission.SYS_MAIL_RECORD_QUERY)
    @Operation(summary = "分页查询发送记录")
    public ApiResponse<PageResult<SysMailRecordVo>> page(@RequestParam(defaultValue = "1") @Min(1) long current,
            @RequestParam(defaultValue = "10") @Min(1) long size,
            @RequestParam(required = false) String templateCode,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String receiver) {
        IPage<SysMailRecord> page = mailRecordService.searchByCondition(new Page<>(current, size), templateCode,
                status, receiver);
        Page<SysMailRecordVo> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        List<SysMailRecordVo> records = page.getRecords().stream().map(mailRecordService::toVo).toList();
        voPage.setRecords(records);
        return ApiResponse.success(PageResult.of(voPage));
    }

    /**
     * 查询发送记录详情：含 params / attachments 快照与失败原因。
     *
     * @param id 记录主键
     * @return 详情视图
     * @throws BusinessException 记录不存在抛 404
     */
    @GetMapping("/api/sys/mail/records/{id}")
    @RequiresPermission(RolePermission.SYS_MAIL_RECORD_QUERY)
    @Operation(summary = "查询发送记录详情")
    public ApiResponse<SysMailRecordDetailVo> detail(@PathVariable Long id) {
        SysMailRecord record = mailRecordService.getById(id);
        if (record == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        return ApiResponse.success(mailRecordService.toDetailVo(record));
    }

    /**
     * 失败重发：按记录参数快照回放渲染，已发送的记录幂等跳过。
     *
     * @param id 记录主键
     * @return 操作结果提示
     * @throws BusinessException 记录不存在抛 404
     */
    @PostMapping("/api/sys/mail/records/{id}/resend")
    @RequiresPermission(RolePermission.SYS_MAIL_SEND)
    @RateLimit(dimension = RateLimit.Dimension.USER, max = 5, windowSeconds = 60)
    @Operation(summary = "失败重发（按快照回放）")
    public ApiResponse<Void> resend(@PathVariable Long id) {
        mailSendService.requeue(id);
        return ApiResponse.successMessage("已重新投递，结果见发送记录");
    }
}
