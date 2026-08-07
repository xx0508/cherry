package com.cherry.framework.security.web;

import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 请求级 MDC 用户上下文过滤器（§10.1 结构化日志含 userId/tenantId，P10）。
 *
 * <p>挂内网链 {@code TokenAuthFilter} 之后（{@code SecurityConfig.addFilterAfter}）：此时
 * {@link TokenAuthFilter} 已命中 Bearer 并经 {@link UserContextHolder#set} 推送当前
 * {@link UserContext}（含 userId/tenantId）。本过滤器将其写入 SLF4J {@link MDC}，使请求处理期
 * （含 controller/service/审计 listener）日志携 {@code userId}/{@code tenantId}；{@code finally}
 * 移除防虚拟线程 ThreadLocal/MDC 跨载体泄漏（§10.1）。
 *
 * <p>异步传播：{@code @Async}/虚拟线程经 {@code ContextCopyTaskDecorator} 拷贝 MDC（含此处写入的
 * userId/tenantId），故异步审计日志同样携操作者（§10.1 身份上下文同步传递）。
 *
 * <p>无认证（缺/Invalid token）时 {@link UserContextHolder#get()} 为 null -> 不写 MDC（与
 * {@code %X{userId:-}} 缺省 {@code -} 一致）。SecurityContext 生命周期仍交链首
 * {@code SecurityContextHolderFilter} 兜底（同 {@link TokenAuthFilter} 纪律）。
 */
public class MdcUserContextFilter extends OncePerRequestFilter {

    /** MDC 键：当前用户 id（{@link UserContext#userId()}，§10.1 结构化日志） */
    public static final String MDC_USER_ID = "userId";
    /** MDC 键：当前租户 id（{@link UserContext#tenantId()}，§10.1 结构化日志） */
    public static final String MDC_TENANT_ID = "tenantId";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        UserContext ctx = UserContextHolder.get();
        if (ctx != null) {
            if (ctx.userId() != null) {
                MDC.put(MDC_USER_ID, String.valueOf(ctx.userId()));
            }
            if (ctx.tenantId() != null) {
                MDC.put(MDC_TENANT_ID, String.valueOf(ctx.tenantId()));
            }
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_USER_ID);
            MDC.remove(MDC_TENANT_ID);
        }
    }
}
