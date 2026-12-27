package com.zjc.demo.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.zjc.demo.common.constant.system.MailContentType;
import com.zjc.demo.common.constant.system.MailStatus;
import com.zjc.demo.system.config.MailProperties;
import com.zjc.demo.system.entity.SysMailRecord;
import com.zjc.demo.system.entity.SysMailTemplate;
import jakarta.mail.BodyPart;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link MailAsyncSender} MIME 组装集成测试：内嵌 GreenMail SMTP 真实收信。
 *
 * <p>
 * 纯单元装配（不起 Spring 上下文、不连数据库），覆盖 {@code deliverNow} 的
 * 渲染 + MIME 组装 + 真实 SMTP 传输全链路：主题 / 正文渲染、收件人 / 抄送 /
 * 密送、附件本体、发件人，以及模板停用、SMTP 不可达、幂等三个边界路径。
 *
 * @author jiancai.zhong
 */
class MailAsyncSenderTest {

    /**
     * 发件人地址，与 spring.mail.username 注入值一致。
     */
    private static final String FROM = "noreply@springvortex.dev";

    private GreenMail greenMail;

    private JavaMailSenderImpl mailSender;

    private SysMailRecordService recordService;

    private SysMailTemplateService templateService;

    private MailAsyncSender sender;

    private JsonMapper jsonMapper;

    @TempDir
    Path uploadDir;

    /**
     * 装配真实发送链路：GreenMail 随机端口 SMTP + 真 Thymeleaf 引擎 + mock 落库。
     */
    @BeforeEach
    void setUp() {
        // 端口 0 = 随机空闲端口，避免 CI 端口冲突
        greenMail = new GreenMail(new ServerSetup(0, "127.0.0.1", "smtp"));
        greenMail.start();

        mailSender = new JavaMailSenderImpl();
        mailSender.setHost("127.0.0.1");
        mailSender.setPort(greenMail.getSmtp().getPort());
        mailSender.setUsername(FROM);

        recordService = Mockito.mock(SysMailRecordService.class);
        templateService = Mockito.mock(SysMailTemplateService.class);
        jsonMapper = JsonMapper.builder().build();

        sender = new MailAsyncSender(recordService, templateService,
                engine(TemplateMode.HTML), engine(TemplateMode.TEXT),
                mailSender, jsonMapper, new MailProperties());
        ReflectionTestUtils.setField(sender, "from", FROM);
        ReflectionTestUtils.setField(sender, "uploadDir", uploadDir.toString());
    }

    @AfterEach
    void tearDown() {
        greenMail.stop();
    }

    /**
     * HTML 模板 + 变量 + 抄送 / 密送 + 附件：收到的报文逐项断言，
     * 状态流转为 SENT。
     */
    @Test
    void deliverNowHtmlWithCcBccAndAttachment() throws Exception {
        SysMailTemplate template = htmlTemplate();
        when(templateService.getByCode("welcome")).thenReturn(template);

        Files.writeString(uploadDir.resolve("report.txt"), "季度报表内容");
        SysMailRecord record = pendingRecord("""
                [{"name":"report.txt","path":"/api/files/report.txt","size":15}]""");
        when(recordService.getById(1L)).thenReturn(record);

        sender.deliverNow(1L);

        // GreenMail 按收件人存信：一封报文 4 个收件人（2 to + 1 cc + 1 bcc）→ 4 份副本，内容一致
        MimeMessage[] received = greenMail.getReceivedMessages();
        assertThat(received).hasSize(4);
        MimeMessage message = received[0];
        assertThat(message.getFrom()[0].toString()).isEqualTo(FROM);
        assertThat(recipients(message, RecipientType.TO))
                .containsExactly("to1@x.dev", "to2@x.dev");
        assertThat(recipients(message, RecipientType.CC)).containsExactly("cc@x.dev");
        // SMTP 传输会剥离 BCC 头：密送地址不出现在报文中（不泄露给其他收件人），
        // 密送用户确实收到由 4 份副本（2 to + 1 cc + 1 bcc）保证
        assertThat(recipients(message, RecipientType.BCC)).isEmpty();
        assertThat(message.getSubject()).isEqualTo("欢迎 张三");
        assertThat(extractText(message))
                .contains("您好 张三").contains("金额 128 元");
        assertThat(attachment(message, "report.txt")).isPresent();
        try (InputStream in = attachment(message, "report.txt").orElseThrow().getInputStream()) {
            assertThat(new String(in.readAllBytes())).isEqualTo("季度报表内容");
        }

        ArgumentCaptor<SysMailRecord> captor = ArgumentCaptor.forClass(SysMailRecord.class);
        verify(recordService).updateById(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(MailStatus.SENT.getValue());
        assertThat(captor.getValue().getFailReason()).isNull();
        assertThat(captor.getValue().getSentTime()).isNotNull();
    }

    /**
     * TEXT 模板无附件无抄送密送：正文纯文本且报文不含附件 part。
     */
    @Test
    void deliverNowTextPlainWithoutAttachment() throws Exception {
        SysMailTemplate template = new SysMailTemplate();
        template.setTemplateCode("notice");
        template.setSubject("余额提醒 ${name}");
        template.setContent("亲爱的 ${name}，您的余额不足。");
        template.setContentType(MailContentType.TEXT.getValue());
        template.setEnabled(1);
        when(templateService.getByCode("notice")).thenReturn(template);

        SysMailRecord record = new SysMailRecord();
        record.setTemplateCode("notice");
        record.setToEmails("only@x.dev");
        record.setParams("{\"name\":\"李四\"}");
        record.setStatus(MailStatus.PENDING.getValue());
        when(recordService.getById(2L)).thenReturn(record);

        sender.deliverNow(2L);

        assertThat(greenMail.getReceivedMessages()).hasSize(1);
        MimeMessage message = greenMail.getReceivedMessages()[0];
        assertThat(recipients(message, RecipientType.TO)).containsExactly("only@x.dev");
        assertThat(recipients(message, RecipientType.CC)).isEmpty();
        assertThat(recipients(message, RecipientType.BCC)).isEmpty();
        assertThat(message.getSubject()).isEqualTo("余额提醒 李四");
        assertThat(extractText(message)).isEqualTo("亲爱的 李四，您的余额不足。");

        ArgumentCaptor<SysMailRecord> captor = ArgumentCaptor.forClass(SysMailRecord.class);
        verify(recordService).updateById(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(MailStatus.SENT.getValue());
    }

    /**
     * 模板已停用：不发信（SMTP 零收信），状态 FAILED 且 fail_reason 说明原因。
     */
    @Test
    void deliverNowTemplateDisabledMarksFailed() throws Exception {
        SysMailTemplate template = htmlTemplate();
        template.setEnabled(0);
        when(templateService.getByCode("welcome")).thenReturn(template);

        SysMailRecord record = pendingRecord(null);
        when(recordService.getById(3L)).thenReturn(record);

        sender.deliverNow(3L);

        assertThat(greenMail.getReceivedMessages()).isEmpty();
        ArgumentCaptor<SysMailRecord> captor = ArgumentCaptor.forClass(SysMailRecord.class);
        verify(recordService).updateById(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(MailStatus.FAILED.getValue());
        assertThat(captor.getValue().getFailReason()).contains("停用");
    }

    /**
     * SMTP 不可达（服务器已停止）：状态 FAILED 且 fail_reason 非空。
     */
    @Test
    void deliverNowSmtpUnavailableMarksFailed() {
        greenMail.stop();
        SysMailRecord record = pendingRecord(null);
        when(recordService.getById(4L)).thenReturn(record);

        sender.deliverNow(4L);

        assertThat(greenMail.getReceivedMessages()).isEmpty();
        ArgumentCaptor<SysMailRecord> captor = ArgumentCaptor.forClass(SysMailRecord.class);
        verify(recordService).updateById(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(MailStatus.FAILED.getValue());
        assertThat(captor.getValue().getFailReason()).isNotBlank();
    }

    /**
     * 记录已是 SENT：幂等返回，不发信、不更新落库。
     */
    @Test
    void deliverNowAlreadySentIsIdempotent() {
        SysMailRecord record = pendingRecord(null);
        record.setStatus(MailStatus.SENT.getValue());
        when(recordService.getById(5L)).thenReturn(record);

        sender.deliverNow(5L);

        assertThat(greenMail.getReceivedMessages()).isEmpty();
        verify(recordService, never()).updateById(Mockito.any(SysMailRecord.class));
    }

    /**
     * HTML 正文参数值转义 + 官方内联标记与裸 {@code ${}} 混写：参数值中的
     * HTML 被转义（防注入），两种写法均正确替换。
     */
    @Test
    void deliverNowHtmlEscapesParamAndSupportsMixedInlineSyntax() throws Exception {
        SysMailTemplate template = new SysMailTemplate();
        template.setTemplateCode("mixed");
        template.setSubject("通知");
        // [[${name}]] 为官方标记原样保留，${amount} 为裸表达式渲染前补转义标记
        template.setContent("<p>[[${name}]] 下单，金额 ${amount}</p>");
        template.setContentType(MailContentType.HTML.getValue());
        template.setEnabled(1);
        when(templateService.getByCode("mixed")).thenReturn(template);

        SysMailRecord record = new SysMailRecord();
        record.setTemplateCode("mixed");
        record.setToEmails("to@x.dev");
        record.setParams("{\"name\":\"<b>张三</b>\",\"amount\":128}");
        record.setStatus(MailStatus.PENDING.getValue());
        when(recordService.getById(6L)).thenReturn(record);

        sender.deliverNow(6L);

        assertThat(greenMail.getReceivedMessages()).hasSize(1);
        String body = extractText(greenMail.getReceivedMessages()[0]);
        assertThat(body).contains("&lt;b&gt;张三&lt;/b&gt;").doesNotContain("<b>张三");
        assertThat(body).contains("金额 128");
    }

    /**
     * 构造启用中的 HTML 模板（含两个变量位）。
     *
     * @return 模板实体
     */
    private static SysMailTemplate htmlTemplate() {
        SysMailTemplate template = new SysMailTemplate();
        template.setTemplateCode("welcome");
        template.setSubject("欢迎 ${name}");
        template.setContent("<p>您好 ${name}，金额 ${amount} 元</p>");
        template.setContentType(MailContentType.HTML.getValue());
        template.setEnabled(1);
        return template;
    }

    /**
     * 构造待发送记录：主键 1-4 对应各用例，附件快照可为空。
     *
     * @param attachmentsJson 附件快照 JSON，可为 null
     * @return 记录实体
     */
    private static SysMailRecord pendingRecord(String attachmentsJson) {
        SysMailRecord record = new SysMailRecord();
        record.setTemplateCode("welcome");
        record.setToEmails("to1@x.dev,to2@x.dev");
        record.setCcEmails("cc@x.dev");
        record.setBccEmails("bcc@x.dev");
        record.setParams("{\"name\":\"张三\",\"amount\":128}");
        record.setAttachments(attachmentsJson);
        record.setStatus(MailStatus.PENDING.getValue());
        return record;
    }

    /**
     * 照 MailConfig 生产配置手工构造引擎，保证测试与真实渲染行为一致。
     *
     * @param mode 模板模式（HTML / TEXT）
     * @return 引擎
     */
    private static TemplateEngine engine(TemplateMode mode) {
        StringTemplateResolver resolver = new StringTemplateResolver();
        resolver.setTemplateMode(mode);
        TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    /**
     * 递归提取报文全部 text part 内容：兼容单 part 与嵌套 multipart（mixed/alternative）。
     *
     * @param message 收到的报文
     * @return 拼接后的文本
     * @throws Exception MIME 解析失败
     */
    private static String extractText(MimeMessage message) throws Exception {
        Object content = message.getContent();
        if (content instanceof MimeMultipart mm) {
            return multipartText(mm);
        }
        return String.valueOf(content);
    }

    /**
     * 遍历 multipart：嵌套继续递归，text part 拼接（附件 part 按 disposition 跳过）。
     *
     * @param mm multipart 体
     * @return 拼接后的文本
     * @throws Exception MIME 解析失败
     */
    private static String multipartText(MimeMultipart mm) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < mm.getCount(); i++) {
            BodyPart part = mm.getBodyPart(i);
            if (Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())) {
                continue;
            }
            if (part.getContent() instanceof MimeMultipart nested) {
                sb.append(multipartText(nested));
            } else if (part.isMimeType("text/*")) {
                sb.append(part.getContent().toString());
            }
        }
        return sb.toString();
    }

    /**
     * 递归查找指定文件名的附件 part。
     *
     * @param message 收到的报文
     * @param name    附件文件名
     * @return 命中的附件 part
     * @throws Exception MIME 解析失败
     */
    private static Optional<Part> attachment(MimeMessage message, String name) throws Exception {
        Object content = message.getContent();
        return content instanceof MimeMultipart mm ? findAttachment(mm, name) : Optional.empty();
    }

    /**
     * 递归实现：嵌套 multipart 继续深入，命中 disposition=attachment 且同名即返回。
     *
     * @param mm   multipart 体
     * @param name 附件文件名
     * @return 命中的附件 part
     * @throws Exception MIME 解析失败
     */
    private static Optional<Part> findAttachment(MimeMultipart mm, String name) throws Exception {
        for (int i = 0; i < mm.getCount(); i++) {
            BodyPart part = mm.getBodyPart(i);
            if (Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())
                    && name.equals(part.getFileName())) {
                return Optional.of(part);
            }
            if (part.getContent() instanceof MimeMultipart nested) {
                Optional<Part> hit = findAttachment(nested, name);
                if (hit.isPresent()) {
                    return hit;
                }
            }
        }
        return Optional.empty();
    }

    /**
     * 取报文指定类型的收件人地址字符串列表。
     *
     * @param message 收到的报文
     * @param type    收件人类型（TO / CC / BCC）
     * @return 地址列表（未设置时为空列表）
     * @throws Exception MIME 解析失败
     */
    private static List<String> recipients(MimeMessage message, RecipientType type) throws Exception {
        jakarta.mail.Address[] received = message.getRecipients(type);
        if (received == null) {
            return List.of();
        }
        return Arrays.stream(received).map(InternetAddress.class::cast)
                .map(InternetAddress::toString).toList();
    }
}
