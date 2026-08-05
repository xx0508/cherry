package com.cherry.framework.security.session;

import com.cherry.framework.api.LoginUserLoadPort;
import com.cherry.framework.security.CherrySecurityProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * P2a 安全占位 bean 装配（§3.3/§4.2）。
 *
 * <p>仅在缺失真实 {@link LoginUserLoadPort} 时回填 {@link StubLoginUserLoadPort}。
 * {@code @ConditionalOnMissingBean} 置于组件扫描型 {@code @Configuration} 的 {@code @Bean} 方法上：
 * 其条件于所有 @Configuration 解析后求值，能可靠看到 P3 cherry-system 经组件扫描注册的真实 bean 并自动退场。
 * P3 落位后本类（连同 stub）可整体删除，不影响 TokenService。
 */
@Configuration
public class CherrySecurityStubConfiguration {

    @Bean
    @ConditionalOnMissingBean(LoginUserLoadPort.class)
    LoginUserLoadPort stubLoginUserLoadPort(CherrySecurityProperties properties) {
        return new StubLoginUserLoadPort(properties);
    }
}
