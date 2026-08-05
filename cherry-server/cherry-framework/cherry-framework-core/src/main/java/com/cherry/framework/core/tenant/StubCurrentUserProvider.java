package com.cherry.framework.core.tenant;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.api.UserContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.stereotype.Component;

/**
 * CurrentUserProvider P0 桩（**P2 -> framework-security.SecurityCurrentUserProvider 接管 web 路径**）。
 * 仅查 UserContextHolder（runAsSystem 推送）；无 web 安全链时 web 路径返回 null（审计 listener 填系统账号）。§3.3。
 *
 * <p><b>非 web fallback（P2）</b>：本类 {@link ConditionalOnNotWebApplication}--仅非 web 上下文装载；
 * web 上下文由 framework-security 的 SecurityCurrentUserProvider 接管（读 SecurityContextHolder 的 LoginUser），
 * <b>web 漏带 framework-security 即无 CurrentUserProvider bean -> fail-fast 启动报错</b>（§3.3 同口径）。
 */
@Component
@ConditionalOnNotWebApplication
public class StubCurrentUserProvider implements CurrentUserProvider {

    @Override
    public UserContext current() {
        return UserContextHolder.get();
    }
}
