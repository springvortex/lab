package com.zjc.demo.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.MailParamDef;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link MailParamValidator} 纯单元测试：集合比对的四种结果与声明解析兜底。
 *
 * @author jiancai.zhong
 */
@DisplayName("邮件模板参数校验")
class MailParamValidatorTest {

    /**
     * 单测线程没有请求上下文，Locale 是系统默认；消息断言按简中写，统一固定。
     */
    @BeforeAll
    static void setUpLocale() {
        org.springframework.context.i18n.LocaleContextHolder.setDefaultLocale(java.util.Locale.SIMPLIFIED_CHINESE);
    }

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private final MailParamValidator validator =
            new MailParamValidator(jsonMapper, newMessageSource());

    /**
     * 注册错误消息 key（按当前 Locale 默认注册，测试不依赖请求语言）。
     *
     * @return 消息源
     */
    private StaticMessageSource newMessageSource() {
        StaticMessageSource source = new StaticMessageSource();
        source.addMessage("error.mail.params.missing", java.util.Locale.SIMPLIFIED_CHINESE,
                "缺少必填参数：{0}");
        source.addMessage("error.mail.params.unknown", java.util.Locale.SIMPLIFIED_CHINESE,
                "未声明的参数：{0}");
        source.addMessage("error.mail.params.invalid", java.util.Locale.SIMPLIFIED_CHINESE,
                "模板参数声明不是合法的 JSON");
        return source;
    }

    @Test
    @DisplayName("required 参数缺失：返回缺失清单")
    void missingRequiredIsRejected() {
        String declared = jsonMapper.writeValueAsString(List.of(
                new MailParamDef("username", "用户名", true, false),
                new MailParamDef("code", "验证码", true, false)));
        Map<String, Object> given = new HashMap<>();
        given.put("username", "x");

        String violation = validator.validate(declared, given);

        assertThat(violation).contains("缺少必填参数").contains("code");
    }

    @Test
    @DisplayName("传入未声明 key：返回多余清单")
    void unknownKeyIsRejected() {
        String declared = jsonMapper.writeValueAsString(List.of(
                new MailParamDef("username", "用户名", true, false)));
        Map<String, Object> given = new HashMap<>();
        given.put("username", "x");
        given.put("extra", 1);

        String violation = validator.validate(declared, given);

        assertThat(violation).contains("未声明的参数").contains("extra");
    }

    @Test
    @DisplayName("参数与声明完全一致：通过")
    void exactMatchPasses() {
        String declared = jsonMapper.writeValueAsString(List.of(
                new MailParamDef("username", "用户名", true, false),
                new MailParamDef("ref", "推荐码", false, false)));
        Map<String, Object> given = new HashMap<>();
        given.put("username", "x");
        given.put("ref", "R1");

        assertThat(validator.validate(declared, given)).isNull();
    }

    @Test
    @DisplayName("无参模板：空入参通过、传参被拒")
    void noParamTemplateChecksGivenEmpty() {
        Map<String, Object> empty = Map.of();

        assertThat(validator.validate(null, empty)).isNull();
        assertThat(validator.validate("", empty)).isNull();

        Map<String, Object> given = new HashMap<>();
        given.put("anything", 1);
        assertThat(validator.validate(null, given)).contains("未声明的参数");
    }

    @Test
    @DisplayName("声明 JSON 非法：400 拒绝发送")
    void invalidDeclarationJsonIsRejected() {
        Map<String, Object> given = Map.of();

        assertThatThrownBy(() -> validator.validate("not-json", given))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("模板参数声明");
    }
}
