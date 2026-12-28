package com.zjc.demo.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.MailSendDto;
import com.zjc.demo.system.entity.SysMailRecord;
import com.zjc.demo.system.entity.SysMailTemplate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link MailSendService} 纯单元测试：校验链与投递编排（Mockito mock 外部依赖）。
 * 发送走同步模式（async=false）验证 deliverNow 被调，不做异步时序等待（仓库约定）。
 *
 * @author jiancai.zhong
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("邮件发送编排")
class MailSendServiceTest {

    /**
     * 单测线程没有请求上下文，Locale 是系统默认；消息断言按简中写，统一固定。
     */
    @BeforeAll
    static void setUpLocale() {
        org.springframework.context.i18n.LocaleContextHolder.setDefaultLocale(java.util.Locale.SIMPLIFIED_CHINESE);
    }

    @Mock
    private SysMailTemplateService templateService;

    @Mock
    private SysMailRecordService recordService;

    @Mock
    private MailAsyncSender asyncSender;

    private MailSendService mailSendService;

    /**
     * 装配被测对象：MailParamValidator 用真实现（纯函数），属性用默认值。
     */
    @BeforeEach
    void setUp() {
        JsonMapper jsonMapper = JsonMapper.builder().build();
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("error.mail.params.missing", java.util.Locale.SIMPLIFIED_CHINESE,
                "缺少必填参数：{0}");
        messageSource.addMessage("error.mail.template.not-found", java.util.Locale.SIMPLIFIED_CHINESE,
                "邮件模板不存在：{0}");
        messageSource.addMessage("error.mail.template.disabled", java.util.Locale.SIMPLIFIED_CHINESE,
                "邮件模板已停用：{0}");
        mailSendService = new MailSendService(templateService, recordService,
                new MailParamValidator(jsonMapper, messageSource), asyncSender, jsonMapper,
                new com.zjc.demo.system.config.MailProperties());
    }

    /**
     * 构造启用中的双参数模板。
     *
     * @return 模板实体
     */
    private SysMailTemplate enabledTemplate() {
        SysMailTemplate template = new SysMailTemplate();
        template.setTemplateCode("WELCOME");
        template.setContentType(1);
        template.setEnabled(1);
        template.setParams(new JsonMapper().writeValueAsString(List.of(
                new com.zjc.demo.system.dto.MailParamDef("username", "用户名", true, false))));
        return template;
    }

    /**
     * 构造合法发送入参。
     *
     * @return 入参
     */
    private MailSendDto validDto() {
        Map<String, Object> params = new HashMap<>();
        params.put("username", "x");
        return new MailSendDto("WELCOME", List.of("a@b.com"), null, null, params, null, false);
    }

    @Test
    @DisplayName("模板不存在：404")
    void unknownTemplateIsRejected() {
        given(templateService.getByCode("WELCOME")).willReturn(null);

        assertThatThrownBy(() -> mailSendService.send(validDto()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("邮件模板不存在");
    }

    @Test
    @DisplayName("模板停用：400")
    void disabledTemplateIsRejected() {
        SysMailTemplate template = enabledTemplate();
        template.setEnabled(0);
        given(templateService.getByCode("WELCOME")).willReturn(template);

        assertThatThrownBy(() -> mailSendService.send(validDto()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已停用");
    }

    @Test
    @DisplayName("required 参数缺失：400 且不落记录")
    void missingParamIsRejected() {
        given(templateService.getByCode("WELCOME")).willReturn(enabledTemplate());
        Map<String, Object> params = new HashMap<>();
        MailSendDto dto = new MailSendDto("WELCOME", List.of("a@b.com"), null, null, params, null, false);

        assertThatThrownBy(() -> mailSendService.send(dto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("缺少必填参数");
        then(recordService).should(never()).save(any(SysMailRecord.class));
    }

    @Test
    @DisplayName("校验通过（同步模式）：落 PENDING 记录并同步投递")
    void validSendSavesPendingRecordAndDelivers() {
        given(templateService.getByCode("WELCOME")).willReturn(enabledTemplate());
        // 雪花 ID 由 MP 在真实 insert 时生成，mock save 不触发，这里模拟主键回填
        given(recordService.save(any(SysMailRecord.class))).willAnswer(invocation -> {
            invocation.getArgument(0, SysMailRecord.class).setId(100L);
            return true;
        });

        Long id = mailSendService.send(validDto());

        assertThat(id).isNotNull();
        ArgumentCaptor<SysMailRecord> captor = ArgumentCaptor.forClass(SysMailRecord.class);
        then(recordService).should().save(captor.capture());
        SysMailRecord saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(com.zjc.demo.common.constant.system.MailStatus.PENDING.getValue());
        assertThat(saved.getToEmails()).isEqualTo("a@b.com");
        assertThat(saved.getParams()).contains("username");
        then(asyncSender).should().deliverNow(id);
        then(asyncSender).should(never()).deliver(any());
    }

    @Test
    @DisplayName("校验通过（默认异步）：投递进线程池")
    void validSendDefaultsToAsyncDelivery() {
        given(templateService.getByCode("WELCOME")).willReturn(enabledTemplate());
        given(recordService.save(any(SysMailRecord.class))).willAnswer(invocation -> {
            invocation.getArgument(0, SysMailRecord.class).setId(101L);
            return true;
        });
        MailSendDto dto = new MailSendDto("WELCOME", List.of("a@b.com"), null, null,
                Map.of("username", "x"), null, null);

        Long id = mailSendService.send(dto);

        then(asyncSender).should().deliver(id);
        then(asyncSender).should(never()).deliverNow(any());
    }
}
