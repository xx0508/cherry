package com.cherry.framework.security.web;

import com.cherry.framework.api.LoginUser;
import com.cherry.framework.api.TokenResult;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.api.UserSessionPort;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Bearer token 认证过滤器（§6.1 内网链专用）。纯认证器：解析 Authorization: Bearer -> validateToken ->
 * 命中 {@link LoginUser} 则建 {@link LoginUserAuthentication} + 推 {@link UserContextHolder}；
 * Invalid/缺 token 不设 authentication，交授权阶段（permitAll 放行 / 其余 -> 401 entry point）。
 *
 * <p>非 {@code @Component}：由 {@link SecurityConfig} 内网链 bean 内 new，避 Boot Filter 自动注册重复挂载。
 * 无状态：本过滤器只清自身 {@link UserContextHolder} ThreadLocal；
 * SecurityContext 生命周期交 Spring {@code SecurityContextHolderFilter}（链首 finally 兜底清）。
 * 切勿在此 finally 调 {@code SecurityContextHolder.clearContext()}：本过滤器位于 ExceptionTranslationFilter
 * 与 AuthorizationFilter 之间，AccessDeniedException 上行经 finally 会先被清空，致 entry point 误判 401→403。
 */
public class TokenAuthFilter extends OncePerRequestFilter {

    public static final String BEARER_PREFIX = "Bearer ";

    private final UserSessionPort userSessionPort;

    public TokenAuthFilter(UserSessionPort userSessionPort) {
        this.userSessionPort = userSessionPort;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String tokenId = header.substring(BEARER_PREFIX.length()).trim();
            if (!tokenId.isEmpty()) {
                TokenResult result = userSessionPort.validateToken(tokenId);
                if (result instanceof LoginUser lu) {
                    SecurityContextHolder.getContext().setAuthentication(new LoginUserAuthentication(lu));
                    UserContextHolder.set(lu.userContext());
                }
                // Invalid -> 不设 authentication；授权阶段判未认证 -> 401（entry point）
            }
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            // 仅清自身 ThreadLocal；SecurityContext 交 SecurityContextHolderFilter 兜底（见类注释）
            UserContextHolder.clear();
        }
    }
}
