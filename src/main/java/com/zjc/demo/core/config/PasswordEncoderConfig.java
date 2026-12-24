package com.zjc.demo.core.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 密码加密器：BCrypt（默认强度 10），供业务模块把明文密码转成密文落库。
 *
 * <p>
 * 只引 spring-security-crypto 工具包，不含安全过滤器链，不会给接口加鉴权。
 * BCrypt 每次哈希带随机盐，同一明文两次结果不同，校验密码须用 {@code matches(明文, 密文)}，
 * 不能拿密文做等值比对。
 *
 * @author jiancai.zhong
 */
@Configuration
public class PasswordEncoderConfig {

    /**
     * BCrypt 密码加密器，默认强度 10，输出的 {@code $2a$} 密文固定 60 字符。
     *
     * @return 密码加密器
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
