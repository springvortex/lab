package com.zjc.demo.system.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.StringTemplateResolver;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 电邮模块装配：DB 字符串渲染引擎（Thymeleaf）与异步发送线程池。
 *
 * <p>
 * 模板存 DB（sys_mail_template.content），用 {@link StringTemplateResolver} 直接渲染
 * 字符串，不需要文件资源。主题与纯文本正文共用 TEXT 引擎（不转义），HTML 正文用
 * HTML 引擎（按模板语法转义变量值）。发送默认异步，{@code mailExecutor} 队列满时
 * CallerRuns 退化为调用线程直发——邮件不能像日志那样「满了就丢」。
 *
 * @author jiancai.zhong
 */
@Configuration
@EnableAsync
@EnableConfigurationProperties(MailProperties.class)
public class MailConfig {

    /**
     * HTML 渲染引擎 bean 名。
     */
    public static final String HTML_ENGINE = "mailHtmlEngine";

    /**
     * 纯文本渲染引擎 bean 名。
     */
    public static final String TEXT_ENGINE = "mailTextEngine";

    /**
     * 异步发送线程池 bean 名。
     */
    public static final String EXECUTOR = "mailExecutor";

    /**
     * HTML 渲染引擎：渲染 sys_mail_template.content（HTML 模板），
     * 参数值转义（MailAsyncSender 渲染前把裸 {@code ${param}} 补成转义内联标记）。
     *
     * @return Thymeleaf 引擎
     */
    @Bean(HTML_ENGINE)
    public TemplateEngine mailHtmlEngine() {
        StringTemplateResolver resolver = new StringTemplateResolver();
        resolver.setTemplateMode(TemplateMode.HTML);
        TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    /**
     * 纯文本渲染引擎：渲染主题与 TEXT 正文，{@code ${param}} 替换不做 HTML 转义
     * （MailAsyncSender 渲染前把裸 {@code ${param}} 补成不转义内联标记）。
     *
     * @return Thymeleaf 引擎
     */
    @Bean(TEXT_ENGINE)
    public TemplateEngine mailTextEngine() {
        StringTemplateResolver resolver = new StringTemplateResolver();
        resolver.setTemplateMode(TemplateMode.TEXT);
        TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    /**
     * 异步发送线程池：小池即可（SMTP 是 IO 等待型且外部限速），
     * 队列满 CallerRuns 让提交线程直发，保证任务不丢。
     *
     * @return 发送线程池
     */
    @Bean(EXECUTOR)
    public ThreadPoolTaskExecutor mailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("mail-sender-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        return executor;
    }
}
