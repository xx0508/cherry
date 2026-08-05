package com.cherry.framework.security;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.security.web.LoginUserAuthentication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * web 路径 CurrentUserProvider 实现（P2 -> framework-security，接管 core 的 StubCurrentUserProvider）。
 *
 * <p>契约（§3.3）：先查 {@link UserContextHolder}（runAsSystem 推送优先、批处理/定时）-> 再读
 * {@link SecurityContextHolder} 的 {@link LoginUserAuthentication} 取 {@link UserContext}（web 登录用户）。
 * 无上下文返 null（审计 listener 填系统账号、datascope fail-closed 抛错，§3.3/§5.4）。
 *
 * <p>{@link ConditionalOnWebApplication}（SERVLET）--仅 web 上下文装载；非 web 由 core 的
 * StubCurrentUserProvider 接管（{@code @ConditionalOnNotWebApplication}）。web 漏带 framework-security
 * -> 无 CurrentUserProvider bean -> fail-fast 启动报错（§3.3）。
 */
@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityCurrentUserProvider implements CurrentUserProvider {

    @Override
    public UserContext current() {
        // (1) 显式上下文优先：runAsSystem 推送（批处理/定时/异步 TaskDecorator 传播）
        UserContext explicit = UserContextHolder.get();
        if (explicit != null) {
            return explicit;
        }
        // (2) web 登录用户：SecurityContext 的 LoginUserAuthentication
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof LoginUserAuthentication laa) {
            return laa.getLoginUser().userContext();
        }
        // (3) 无上下文：返 null（消费方兜底，§3.3）
        return null;
    }
}
