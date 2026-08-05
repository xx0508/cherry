package com.cherry.framework.security.web;

import com.cherry.framework.core.ratelimit.RateLimiter;
import com.cherry.framework.security.CherrySecurityProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * per-IP 限流过滤器（§6.3，P2b-2）：/auth/login、/auth/captcha、/auth/refresh 三端点按
 * {@code cherry.security.rate-limit.{login,captcha,refresh}} 令牌桶配额限流；超限返 429 JSON。
 *
 * <p>位于 {@link TokenAuthFilter} 之前（限流先于认证、及早拒压、不做 token 校验），由 {@link SecurityConfig} 内网链
 * {@code addFilterBefore(new RateLimitFilter(...), TokenAuthFilter.class)} 挂载。
 * 非 {@code @Component}：链内 new（避 Boot Filter 自动注册重复挂载，同 {@link TokenAuthFilter}）。
 *
 * <p><b>client IP</b>：取 {@code X-Forwarded-For} 左首（trusted proxy 追加的原始客户端；⚠ 客户端可伪造 XFF，
 * 生产应在可信代理后部署并覆写 XFF；scaffold 取左首 best-effort），无则 {@link HttpServletRequest#getRemoteAddr()}。
 *
 * <p><b>loopback 豁免</b>：{@code 127.}/{@code ::1}/{@code 0:0:0:0:0:0:0:1}/{@code localhost} 不限流
 * （dev/测试本机访问、内部可信；rate-limit 面向外部流量，与 prod 反代后真实客户端 IP 区分）。
 * 限流 429 测试须带非 loopback 的 {@code X-Forwarded-For} 触发。
 *
 * <p><b>key 维度</b>：{@code {endpoint}:{ip}}（如 {@code login:1.2.3.4}），各端点独立桶、同 IP 不同端点不共享配额。
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter rateLimiter;
    private final CherrySecurityProperties.RateLimit rateLimit;

    public RateLimitFilter(RateLimiter rateLimiter, CherrySecurityProperties.RateLimit rateLimit) {
        this.rateLimiter = rateLimiter;
        this.rateLimit = rateLimit;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        EndpointSpec spec = resolveSpec(request.getRequestURI());
        if (spec == null) {
            filterChain.doFilter(request, response);
            return;
        }
        String ip = extractClientIp(request);
        if (isLoopback(ip)) {
            filterChain.doFilter(request, response);
            return;
        }
        String key = spec.name() + ":" + ip;
        CherrySecurityProperties.BucketSpec bucket = spec.bucket();
        if (!rateLimiter.tryAcquire(key, bucket.getCapacity(), bucket.getRefillTokens(), bucket.getRefillPeriod())) {
            writeJson(response, HttpStatus.TOO_MANY_REQUESTS, 429, "请求过于频繁，请稍后再试");
            return;
        }
        filterChain.doFilter(request, response);
    }

    /** 三端点 -> 配额；其余路径返 {@code null}（不限流，直接放行）。 */
    private EndpointSpec resolveSpec(String path) {
        if ("/auth/login".equals(path)) {
            return new EndpointSpec("login", rateLimit.getLogin());
        }
        if ("/auth/captcha".equals(path)) {
            return new EndpointSpec("captcha", rateLimit.getCaptcha());
        }
        if ("/auth/refresh".equals(path)) {
            return new EndpointSpec("refresh", rateLimit.getRefresh());
        }
        return null;
    }

    /** X-Forwarded-For 左首（trusted proxy 追加的原始客户端）；无则 remoteAddr。 */
    private String extractClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String first = xff.split(",")[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        return request.getRemoteAddr();
    }

    /** loopback 豁免；字符串比对避 {@code InetAddress.getByName} 的 DNS 风险（XFF 可能为任意串）。 */
    private boolean isLoopback(String ip) {
        if (ip == null || ip.isEmpty()) {
            return false;
        }
        return ip.startsWith("127.")
                || "::1".equals(ip)
                || "0:0:0:0:0:0:0:1".equals(ip)
                || "localhost".equalsIgnoreCase(ip);
    }

    private void writeJson(HttpServletResponse response, HttpStatus status, int code, String msg) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"code\":" + code + ",\"msg\":\"" + msg + "\"}");
    }

    private record EndpointSpec(String name, CherrySecurityProperties.BucketSpec bucket) {}
}
