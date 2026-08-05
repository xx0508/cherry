package com.cherry.system.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 密码编码器装配（§6.3）。BCrypt（cost=10，与 {@code V1__init} 种子 admin 哈希口径一致）。
 *
 * <p>仅 AuthController（cherry-system）密码校验与测试种真实用户用之；framework-security 的 TokenService
 * 不验密码（密码校验在 AuthController 编排，§6.3）。bean 定义在 cherry-system（与鉴权逻辑同位），
 * cherry-admin 经依赖传递获得。
 */
@Configuration
public class PasswordEncoderConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
