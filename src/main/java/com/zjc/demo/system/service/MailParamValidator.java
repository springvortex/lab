package com.zjc.demo.system.service;

import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.MailParamDef;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 邮件模板参数校验器：把模板 {@code params} 声明与发送入参做集合比对。
 *
 * <p>
 * 两条硬规则：{@code required} 参数缺失拒绝（列出缺了哪些）；传入未声明的 key
 * 拒绝（列出多了哪些）——参数「个数」由集合相等天然保证，不用单独数。
 * 声明为空表示无参模板，此时入参必须为空。违规描述按请求语言 i18n，
 * {@code null} 表示通过。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Component
public class MailParamValidator {

    private static final TypeReference<List<MailParamDef>> DECLARED_LIST = new TypeReference<>() {
    };

    private final JsonMapper jsonMapper;

    private final MessageSource messageSource;

    public MailParamValidator(JsonMapper jsonMapper, MessageSource messageSource) {
        this.jsonMapper = jsonMapper;
        this.messageSource = messageSource;
    }

    /**
     * 校验发送入参与模板声明是否一致。
     *
     * @param declaredJson 模板 params 列（jsonb 字符串，空表示无参模板）
     * @param given        发送入参，可为 {@code null}
     * @return 违规描述（i18n）；通过返回 {@code null}
     * @throws BusinessException 声明 JSON 非法抛 400
     */
    public String validate(String declaredJson, Map<String, Object> given) {
        List<MailParamDef> declared = parseDeclared(declaredJson);
        Set<String> givenKeys = given == null ? Set.of() : given.keySet();

        List<String> missing = declared.stream().filter(MailParamDef::required).map(MailParamDef::name)
                .filter(name -> !givenKeys.contains(name)).toList();
        if (!missing.isEmpty()) {
            return message("error.mail.params.missing", String.join("、", missing));
        }

        List<String> declaredNames = declared.stream().map(MailParamDef::name).toList();
        List<String> unknown = givenKeys.stream().filter(key -> !declaredNames.contains(key)).sorted().toList();
        if (!unknown.isEmpty()) {
            return message("error.mail.params.unknown", String.join("、", unknown));
        }
        return null;
    }

    /**
     * 解析模板参数声明；空白视为无参模板，非法 JSON 是模板数据坏了，
     * 属可定位的服务端问题，直接 400 拒绝发送。
     *
     * @param declaredJson params 列
     * @return 声明列表，可能为空列表
     * @throws BusinessException JSON 非法抛 400
     */
    private List<MailParamDef> parseDeclared(String declaredJson) {
        if (!StringUtils.hasText(declaredJson)) {
            return List.of();
        }
        try {
            return jsonMapper.readValue(declaredJson, DECLARED_LIST);
        } catch (Exception e) {
            log.error("邮件模板参数声明解析失败: params={}", declaredJson, e);
            throw new BusinessException(400, message("error.mail.params.invalid", null));
        }
    }

    /**
     * 取 i18n 消息。
     *
     * @param key 消息 key
     * @param arg 插值参数，可为 {@code null}
     * @return 本地化消息
     */
    private String message(String key, Object arg) {
        return messageSource.getMessage(key, arg == null ? null : new Object[]{arg}, key,
                LocaleContextHolder.getLocale());
    }
}
