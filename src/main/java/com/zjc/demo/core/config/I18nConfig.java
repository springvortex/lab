package com.zjc.demo.core.config;

import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

/**
 * 国际化装配：Locale 解析 + 校验消息的 Locale 跟随。
 *
 * <p>
 * 排序声明 {@code before}：两个 bean 必须抢在 Boot 默认实现之前注册——
 * {@code localeResolver} 与 {@code WebMvcAutoConfiguration$EnableWebMvcConfiguration} 里的
 * 同名 bean 同名（Boot 的按名条件评估在我们之后，后注册会触发
 * {@code BeanDefinitionOverrideException}），{@code validator} 与
 * {@code ValidationAutoConfiguration#defaultValidator} 同类型同理。
 * 自动配置注册只能覆盖全量上下文（@SpringBootTest、生产）；@WebMvcTest 切片走
 * 另一套导入选择器、不加载应用 imports，切片测试需显式 {@code @Import(I18nConfig.class)}。
 *
 * <p>
 * Locale 来源：请求头 {@code Accept-Language}（API 服务的标准做法），由 DispatcherServlet
 * 每请求写入 {@code LocaleContextHolder}，MessageSource 与 Bean Validation 都从这里取。
 * 无该头或语言未识别时回退 {@link Locale#SIMPLIFIED_CHINESE}（fork 开箱即用中文）。
 *
 * <p>
 * 校验消息：Boot 默认的 validator 用 Hibernate 自带的 interpolator，按 JVM 默认 Locale
 * 选语言、消息文件是 ValidationMessages.properties——与请求语言脱节。这里以
 * {@link LocalValidatorFactoryBean#setValidationMessageSource(MessageSource)} 把校验消息并进
 * Spring {@code i18n/messages*.properties}：注解里写 {@code {validation.xxx}} 占位符，
 * 按 {@code LocaleContextHolder} 解析，业务消息与校验消息共用一套文件。
 *
 * <p>
 * 消息文件与 key 约定见 {@code resources/i18n/messages.properties} 头部注释，英文文件
 * {@code messages_en.properties} 必须与中文 key 集合一致。
 *
 * @author jiancai.zhong
 */
@AutoConfiguration(before = {WebMvcAutoConfiguration.class, ValidationAutoConfiguration.class})
public class I18nConfig {

    /**
     * API 场景的 Locale 解析器：Accept-Language 头，未识别回退简体中文。
     *
     * @return Locale 解析器
     */
    @Bean
    public LocaleResolver localeResolver() {
        AcceptHeaderLocaleResolver resolver = new AcceptHeaderLocaleResolver();
        resolver.setDefaultLocale(Locale.SIMPLIFIED_CHINESE);
        return resolver;
    }

    /**
     * 覆盖 Boot 默认 validator：校验消息从 Spring MessageSource 解析、按请求 Locale 选语言。
     *
     * @param messageSource Boot 消息源（i18n/messages.properties）
     * @return 校验器工厂
     */
    @Bean
    public LocalValidatorFactoryBean validator(MessageSource messageSource) {
        LocalValidatorFactoryBean bean = new LocalValidatorFactoryBean();
        // Spring 7 起该能力的入口由 setMessageSource 改名为 setValidationMessageSource
        bean.setValidationMessageSource(messageSource);
        return bean;
    }
}
