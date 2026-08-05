package com.cherry.framework.core.tenant;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.api.UserContext;
import org.springframework.stereotype.Component;

/**
 * CurrentUserProvider P0 桩（P2 -> framework-security.SecurityCurrentUserProvider 接管）。
 * 仅查 UserContextHolder（runAsSystem 推送）；无 web 安全链时 web 路径返回 null（审计 listener 填系统账号）。
 * §3.3。
 */
@Component
public class StubCurrentUserProvider implements CurrentUserProvider {

    @Override
    public UserContext current() {
        return UserContextHolder.get();
    }
}
