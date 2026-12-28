package com.zjc.demo.system.service;

import com.zjc.demo.common.constant.system.MailContentType;
import com.zjc.demo.common.constant.system.MailStatus;
import com.zjc.demo.system.config.MailConfig;
import com.zjc.demo.system.config.MailProperties;
import com.zjc.demo.system.dto.MailAttachmentRef;
import com.zjc.demo.system.dto.MailParamDef;
import com.zjc.demo.system.entity.SysMailRecord;
import com.zjc.demo.system.entity.SysMailTemplate;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 邮件异步投递器：渲染（Thymeleaf）+ SMTP 发送 + 记录状态流转。
 *
 * <p>
 * 投递结果只体现在记录状态上（SENT / FAILED + fail_reason），不向上抛异常——
 * 发送是尽力而为的外部交互，成败由记录表说话。{@link #deliver(Long)} 是
 * {@code @Async} 入口（队列满 CallerRuns 退化为同步），同步发送路径调
 * {@link #deliverNow(Long)}：方法返回时状态已是终态，调用方紧接着查即可。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Component
public class MailAsyncSender {

    /**
     * 附件 URL 前缀，与 FileController 的下载路径一致。
     */
    private static final String FILE_URL_PREFIX = "/api/files/";

    /**
     * fail_reason 列长度上限，超长截断。
     */
    private static final int FAIL_REASON_MAX_LENGTH = 1024;

    /**
     * 裸内联表达式：未被 {@code [[ ]]}/{@code [( )]} 标记包裹的 {@code ${x}}，
     * 负向后行断言排除已有标记，渲染前统一补标记（见 {@link #render}）。
     */
    private static final java.util.regex.Pattern BARE_INLINE =
            java.util.regex.Pattern.compile("(?<!\\[\\[)(?<!\\[\\()\\$\\{([^}]+)\\}");

    /**
     * subject 列长度上限（varchar(255)），渲染后快照超长截断。
     */
    private static final int SUBJECT_MAX_LENGTH = 255;

    /**
     * 敏感参数掩码占位。
     */
    private static final String MASK = "***";

    /**
     * 发送参数快照反序列化类型。
     */
    private static final TypeReference<Map<String, Object>> PARAMS_MAP = new TypeReference<>() {
    };

    /**
     * 附件快照反序列化类型。
     */
    private static final TypeReference<List<MailAttachmentRef>> ATTACHMENT_LIST = new TypeReference<>() {
    };

    private final SysMailRecordService recordService;

    private final SysMailTemplateService templateService;

    private final TemplateEngine htmlEngine;

    private final TemplateEngine textEngine;

    private final JavaMailSender mailSender;

    private final JsonMapper jsonMapper;

    private final MailProperties properties;

    /**
     * 发件人（spring.mail.username），空表示 SMTP 配置缺失，投递时直接失败。
     */
    @Value("${spring.mail.username:}")
    private String from;

    /**
     * 上传目录根（附件本体都在这里），与 FileController 同源。
     */
    @Value("${app.file.upload-dir:./data/uploads}")
    private String uploadDir;

    public MailAsyncSender(SysMailRecordService recordService, SysMailTemplateService templateService,
            @Qualifier(MailConfig.HTML_ENGINE) TemplateEngine htmlEngine,
            @Qualifier(MailConfig.TEXT_ENGINE) TemplateEngine textEngine,
            JavaMailSender mailSender, JsonMapper jsonMapper, MailProperties properties) {
        this.recordService = recordService;
        this.templateService = templateService;
        this.htmlEngine = htmlEngine;
        this.textEngine = textEngine;
        this.mailSender = mailSender;
        this.jsonMapper = jsonMapper;
        this.properties = properties;
    }

    /**
     * 异步投递：在 mailExecutor 线程池执行，结果写回记录表。
     *
     * @param recordId 记录主键
     */
    @Async(MailConfig.EXECUTOR)
    public void deliver(Long recordId) {
        deliverNow(recordId);
    }

    /**
     * 同步投递：渲染主题 / 正文 → 组装 MIME（含附件）→ SMTP 发送 → 更新记录终态。
     * 模板被删除或停用（发送间隙被改）也归为 FAILED，fail_reason 说明原因。
     *
     * @param recordId 记录主键
     */
    public void deliverNow(Long recordId) {
        SysMailRecord record = recordService.getById(recordId);
        if (record == null || MailStatus.SENT.getValue() == record.getStatus()) {
            // 记录被删或已发送：幂等返回，不重复投递
            return;
        }
        long start = System.currentTimeMillis();
        try {
            SysMailTemplate template = templateService.getByCode(record.getTemplateCode());
            if (template == null || !Integer.valueOf(1).equals(template.getEnabled())) {
                throw new IllegalStateException("模板不存在或已停用: " + record.getTemplateCode());
            }
            if (!StringUtils.hasText(from)) {
                throw new IllegalStateException("SMTP 发件人未配置（spring.mail.username）");
            }

            Map<String, Object> variables = parseParams(record.getParams());
            String renderedSubject = render(textEngine, template.getSubject(), variables, false);
            // 主题快照落列：模板原文限 255，但变量替换后可能变长，超列长会 SQL 500，防御性截断
            record.setSubject(renderedSubject.length() > SUBJECT_MAX_LENGTH
                    ? renderedSubject.substring(0, SUBJECT_MAX_LENGTH) : renderedSubject);
            String renderedContent = render(
                    MailContentType.HTML.getValue() == template.getContentType() ? htmlEngine : textEngine,
                    template.getContent(), variables,
                    MailContentType.HTML.getValue() == template.getContentType());
            boolean html = MailContentType.HTML.getValue() == template.getContentType();

            MimeMessage message = mailSender.createMimeMessage();
            // 统一 multipart=true：无附件时 multipart 体内为空，同样合法
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(splitEmails(record.getToEmails()));
            if (StringUtils.hasText(record.getCcEmails())) {
                helper.setCc(splitEmails(record.getCcEmails()));
            }
            if (StringUtils.hasText(record.getBccEmails())) {
                helper.setBcc(splitEmails(record.getBccEmails()));
            }
            helper.setSubject(renderedSubject);
            helper.setText(renderedContent, html);
            attachFiles(helper, record.getAttachments());

            mailSender.send(message);
            markSent(record, start, secretParamDefs(template));
            log.info("邮件发送成功: recordId={}, to={}, subject={}", recordId, record.getToEmails(),
                    renderedSubject);
        } catch (Exception e) {
            markFailed(record, start, e);
            log.error("邮件发送失败: recordId={}, to={}", recordId, record.getToEmails(), e);
        }
    }

    /**
     * 模板变量渲染：StringTemplateResolver 直接把字符串当模板内容。
     *
     * <p>
     * Thymeleaf 内联表达式必须有输出标记（{@code [[${x}]]} 转义 / {@code [(${x})]}
     * 不转义），裸 {@code ${x}} 会被原样输出——模板作者直觉就是 {@code ${x}}，
     * 故渲染前做预处理：未被标记包裹的裸 {@code ${x}} 按引擎自动补标记，
     * HTML 正文转义（防参数值注入 HTML），主题与纯文本正文不转义。
     * 已有官方标记的写法（{@code [[${x}]]} / {@code [(${x})]}）原样保留。
     *
     * @param engine       渲染引擎（HTML 或 TEXT）
     * @param template     模板内容
     * @param variables    模板变量
     * @param escapeValues 参数值是否转义（HTML 正文 true，主题 / 纯文本 false）
     * @return 渲染结果
     */
    private String render(TemplateEngine engine, String template, Map<String, Object> variables,
            boolean escapeValues) {
        String prepared = BARE_INLINE.matcher(template).replaceAll(match -> escapeValues
                ? java.util.regex.Matcher.quoteReplacement("[[" + match.group() + "]]")
                : java.util.regex.Matcher.quoteReplacement("[(" + match.group() + ")]"));
        Context context = new Context();
        context.setVariables(variables);
        return engine.process(prepared, context);
    }

    /**
     * 发送入参快照反序列化：脏数据按空变量处理（渲染出原样 ${key}，比直接炸更可排查）。
     *
     * @param paramsJson params 快照
     * @return 变量表
     */
    private Map<String, Object> parseParams(String paramsJson) {
        if (!StringUtils.hasText(paramsJson)) {
            return Map.of();
        }
        try {
            return jsonMapper.readValue(paramsJson, PARAMS_MAP);
        } catch (Exception e) {
            log.warn("发送参数快照解析失败，按空变量渲染: {}", paramsJson, e);
            return Map.of();
        }
    }

    /**
     * 逗号分隔收件人转数组（SMTP API 接收数组）。
     *
     * @param emails 逗号分隔串
     * @return 邮箱数组
     */
    private String[] splitEmails(String emails) {
        return java.util.Arrays.stream(emails.split(",")).map(String::trim).filter(StringUtils::hasText)
                .toArray(String[]::new);
    }

    /**
     * 附加文件：按快照里的 URL 换算磁盘路径，逐个加入 MIME。
     *
     * @param helper            MIME 助手
     * @param attachmentsJson   附件快照 JSON
     * @throws IOException          文件读取失败
     * @throws jakarta.mail.MessagingException MIME 组装失败
     */
    private void attachFiles(MimeMessageHelper helper, String attachmentsJson)
            throws IOException, jakarta.mail.MessagingException {
        if (!StringUtils.hasText(attachmentsJson)) {
            return;
        }
        List<MailAttachmentRef> refs = jsonMapper.readValue(attachmentsJson, ATTACHMENT_LIST);
        for (MailAttachmentRef ref : refs) {
            helper.addAttachment(ref.name(), new FileSystemResource(resolveLocalPath(ref.path())));
        }
    }

    /**
     * 上传 URL 换算磁盘路径：剥离 {@code /api/files/} 前缀后归一化，必须落在上传目录内（防穿越）。
     *
     * @param url 附件 URL
     * @return 磁盘路径
     * @throws IOException 前缀不符或路径越界（统一按不存在处理）
     */
    private Path resolveLocalPath(String url) throws IOException {
        if (!StringUtils.hasText(url) || !url.startsWith(FILE_URL_PREFIX)) {
            throw new IOException("附件路径非法: " + url);
        }
        Path base = Path.of(uploadDir).toAbsolutePath().normalize();
        Path target = base.resolve(url.substring(FILE_URL_PREFIX.length())).normalize();
        if (!target.startsWith(base) || !Files.exists(target)) {
            throw new IOException("附件不存在或路径越界: " + url);
        }
        return target;
    }

    /**
     * 标记发送成功：状态 SENT，记录耗时与成功时间，清空失败原因；
     * params 快照里的 secret 参数同步掩码——终态数据不保留明文密钥，
     * PENDING / FAILED 期间保留原值供重试渲染。
     *
     * @param record  记录
     * @param start   开始时间戳（毫秒）
     * @param secrets 模板声明的敏感参数名集合
     */
    private void markSent(SysMailRecord record, long start, List<MailParamDef> secrets) {
        record.setStatus(MailStatus.SENT.getValue());
        record.setFailReason(null);
        record.setSentTime(LocalDateTime.now());
        record.setCostMs((int) (System.currentTimeMillis() - start));
        if (!secrets.isEmpty()) {
            record.setParams(maskParams(record.getParams(), secrets));
        }
        recordService.updateById(record);
    }

    /**
     * 解析模板声明的敏感参数名：声明 JSON 脏数据降级为空集合（不阻断投递）。
     *
     * @param template 模板实体
     * @return secret 参数名列表
     */
    private List<MailParamDef> secretParamDefs(SysMailTemplate template) {
        if (!StringUtils.hasText(template.getParams())) {
            return List.of();
        }
        try {
            return jsonMapper.readValue(template.getParams(),
                    new TypeReference<List<MailParamDef>>() {
                    }).stream().filter(d -> Boolean.TRUE.equals(d.secret())).toList();
        } catch (Exception e) {
            log.warn("模板参数声明解析失败，secret 掩码跳过: templateCode={}", template.getTemplateCode(), e);
            return List.of();
        }
    }

    /**
     * 掩码 params 快照中的敏感参数值：JSON 脏数据降级原样返回，不阻断状态落库。
     *
     * @param paramsJson params 快照 JSON
     * @param secrets    敏感参数名列表
     * @return 掩码后的 JSON 字符串
     */
    private String maskParams(String paramsJson, List<MailParamDef> secrets) {
        try {
            Map<String, Object> params = jsonMapper.readValue(paramsJson, PARAMS_MAP);
            for (MailParamDef def : secrets) {
                if (params.containsKey(def.name())) {
                    params.put(def.name(), MASK);
                }
            }
            return jsonMapper.writeValueAsString(params);
        } catch (Exception e) {
            log.warn("params 快照掩码失败，保留原值: {}", paramsJson, e);
            return paramsJson;
        }
    }

    /**
     * 标记发送失败：状态 FAILED，异常摘要截断到列长上限。
     *
     * @param record 记录
     * @param start  开始时间戳（毫秒）
     * @param e      失败异常
     */
    private void markFailed(SysMailRecord record, long start, Exception e) {
        record.setStatus(MailStatus.FAILED.getValue());
        String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        record.setFailReason(reason.length() > FAIL_REASON_MAX_LENGTH
                ? reason.substring(0, FAIL_REASON_MAX_LENGTH) : reason);
        record.setCostMs((int) (System.currentTimeMillis() - start));
        recordService.updateById(record);
    }
}
