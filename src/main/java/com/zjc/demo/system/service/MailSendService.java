package com.zjc.demo.system.service;

import com.zjc.demo.common.constant.system.MailStatus;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.config.MailProperties;
import com.zjc.demo.system.dto.MailAttachmentRef;
import com.zjc.demo.system.dto.MailSendDto;
import com.zjc.demo.system.entity.SysMailRecord;
import com.zjc.demo.system.entity.SysMailTemplate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * 邮件发送编排服务：校验 → 落 PENDING 记录 → 投递（同步或异步）。
 *
 * <p>
 * 校验顺序：模板存在且启用 → 参数与声明完全一致（缺失 / 多传都 400）→
 * 附件存在性与大小上限。校验全过才落记录，记录里带 params / attachments
 * 快照，重发时按快照回放。{@code async=false} 时返回前已完成投递（记录已是终态），
 * {@code async=true}（默认）时投递进线程池，成败查记录表。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Service
public class MailSendService {

    /**
     * 附件 URL 前缀，与 FileController / MailAsyncSender 一致。
     */
    private static final String FILE_URL_PREFIX = "/api/files/";

    private final SysMailTemplateService templateService;

    private final SysMailRecordService recordService;

    private final MailParamValidator paramValidator;

    private final MailAsyncSender asyncSender;

    private final JsonMapper jsonMapper;

    private final MailProperties properties;

    /**
     * 上传目录根（附件本体都在这里）。
     */
    @Value("${app.file.upload-dir:./data/uploads}")
    private String uploadDir;

    public MailSendService(SysMailTemplateService templateService, SysMailRecordService recordService,
            MailParamValidator paramValidator, MailAsyncSender asyncSender, JsonMapper jsonMapper,
            MailProperties properties) {
        this.templateService = templateService;
        this.recordService = recordService;
        this.paramValidator = paramValidator;
        this.asyncSender = asyncSender;
        this.jsonMapper = jsonMapper;
        this.properties = properties;
    }

    /**
     * 发送邮件：全量校验通过后落 PENDING 记录并投递。
     *
     * @param dto 发送入参
     * @return 记录主键（成败查记录表；同步模式返回时已是终态）
     * @throws BusinessException 模板缺失 404 / 停用 400 / 参数不符 400 / 附件非法 400
     */
    public Long send(MailSendDto dto) {
        SysMailTemplate template = requireEnabledTemplate(dto.templateCode());
        Map<String, Object> params = dto.params() == null ? Map.of() : dto.params();
        String violation = paramValidator.validate(template.getParams(), params);
        if (violation != null) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(), violation);
        }
        List<MailAttachmentRef> attachments = resolveAttachments(dto.attachments());

        SysMailRecord record = new SysMailRecord();
        record.setTemplateCode(template.getTemplateCode());
        record.setToEmails(String.join(",", dto.to()));
        record.setCcEmails(joinOrNull(dto.cc()));
        record.setBccEmails(joinOrNull(dto.bcc()));
        record.setParams(jsonMapper.writeValueAsString(params));
        record.setAttachments(attachments.isEmpty() ? null : jsonMapper.writeValueAsString(attachments));
        record.setStatus(MailStatus.PENDING.getValue());
        record.setRetryCount(0);
        recordService.save(record);

        if (Boolean.FALSE.equals(dto.async())) {
            asyncSender.deliverNow(record.getId());
        } else {
            asyncSender.deliver(record.getId());
        }
        return record.getId();
    }

    /**
     * 重新投递：已发送的记录幂等跳过；其余置回 PENDING、重试计数 +1 后异步投递。
     * 渲染参数取记录里的快照，与首次发送完全一致。
     *
     * @param recordId 记录主键
     * @throws BusinessException 记录不存在抛 404
     */
    public void requeue(Long recordId) {
        SysMailRecord record = recordService.getById(recordId);
        if (record == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND);
        }
        Integer fromStatus = record.getStatus();
        if (MailStatus.SENT.getValue() == fromStatus) {
            // 已发送：幂等跳过
            return;
        }
        // 状态 CAS（乐观锁）：只允许从读到的那一态迁移到 PENDING，谁更新成功谁投递——
        // 多实例重试任务与人工重发并发触发时，输掉 CAS 的一方直接放弃，同一记录只会投一次
        boolean won = recordService.lambdaUpdate()
                .set(SysMailRecord::getStatus, MailStatus.PENDING.getValue())
                .set(SysMailRecord::getFailReason, null)
                .setSql("retry_count = COALESCE(retry_count, 0) + 1")
                .eq(SysMailRecord::getId, recordId)
                .eq(SysMailRecord::getStatus, fromStatus)
                .update();
        if (!won) {
            return;
        }
        asyncSender.deliver(recordId);
    }

    /**
     * 取启用中的模板。
     *
     * @param code 业务代码
     * @return 模板实体
     * @throws BusinessException 不存在 404 / 停用 400
     */
    private SysMailTemplate requireEnabledTemplate(String code) {
        SysMailTemplate template = templateService.getByCode(code);
        if (template == null) {
            throw new BusinessException(ApiResponseConstant.NOT_FOUND.code(),
                    "邮件模板不存在：" + code, "error.mail.template.not-found", code);
        }
        if (!Integer.valueOf(1).equals(template.getEnabled())) {
            throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                    "邮件模板已停用：" + code, "error.mail.template.disabled", code);
        }
        return template;
    }

    /**
     * 附件校验与快照构建：URL 前缀合法、路径在上传目录内、文件存在、大小不超上限。
     *
     * @param urls 附件 URL 列表，可为 {@code null}
     * @return 附件快照列表
     * @throws BusinessException 路径非法 / 文件缺失 / 超上限抛 400
     */
    private List<MailAttachmentRef> resolveAttachments(List<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return List.of();
        }
        long maxBytes = properties.getAttachment().getMaxSizeMb() * 1024L * 1024L;
        long maxTotalBytes = properties.getAttachment().getMaxTotalMb() * 1024L * 1024L;
        long totalBytes = 0;
        Path base = Path.of(uploadDir).toAbsolutePath().normalize();
        List<MailAttachmentRef> refs = new ArrayList<>();
        for (String url : urls) {
            if (!StringUtils.hasText(url) || !url.startsWith(FILE_URL_PREFIX)) {
                throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                        "附件路径非法：" + url, "error.mail.attachment.not-found", url);
            }
            Path target = base.resolve(url.substring(FILE_URL_PREFIX.length())).normalize();
            if (!target.startsWith(base) || !Files.exists(target)) {
                throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                        "附件不存在或路径越界：" + url, "error.mail.attachment.not-found", url);
            }
            long size;
            try {
                size = Files.size(target);
            } catch (Exception e) {
                throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                        "附件读取失败：" + url, "error.mail.attachment.not-found", url);
            }
            if (size > maxBytes) {
                throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                        "附件超过大小上限 " + properties.getAttachment().getMaxSizeMb() + "MB：" + url,
                        "error.mail.attachment.too-large", properties.getAttachment().getMaxSizeMb(), url);
            }
            totalBytes += size;
            if (totalBytes > maxTotalBytes) {
                throw new BusinessException(ApiResponseConstant.PARAM_INVALID.code(),
                        "附件总量超过上限 " + properties.getAttachment().getMaxTotalMb() + "MB",
                        "error.mail.attachment.total-too-large", properties.getAttachment().getMaxTotalMb());
            }
            refs.add(new MailAttachmentRef(target.getFileName().toString(), url, size));
        }
        return refs;
    }

    /**
     * 列表转逗号分隔串，空列表返回 {@code null}（列保持空，不存空串）。
     *
     * @param emails 邮箱列表
     * @return 逗号分隔串或 {@code null}
     */
    private String joinOrNull(List<String> emails) {
        return emails == null || emails.isEmpty() ? null : String.join(",", emails);
    }
}
