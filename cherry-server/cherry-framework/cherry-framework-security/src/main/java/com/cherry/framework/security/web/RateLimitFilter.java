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
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * per-IP 限流过滤器（§6.3，P2b-2）：/auth/login、/auth/captcha、/auth/refresh 三端点按
 * {@code cherry.security.rate-limit.{login,captcha,refresh}} 令牌桶配额限流；超限返 429 JSON。
 *
 * <p>位于 {@link TokenAuthFilter} 之前（限流先于认证、及早拒压、不做 token 校验），由 {@link SecurityConfig} 内网链
 * {@code addFilterBefore(new RateLimitFilter(...), TokenAuthFilter.class)} 挂载。
 * 非 {@code @Component}：链内 new（避 Boot Filter 自动注册重复挂载，同 {@link TokenAuthFilter}）。
 *
 * <p><b>client IP（防 X-Forwarded-For 伪造绕过限流，§6.3）</b>：见 {@link #resolveClientIp}。
 * 默认（无可信代理）忽略 XFF、用 TCP {@code remoteAddr}（不可伪造）-> 限流不可被 header 轮换绕过；
 * 反代后配 {@code cherry.security.rate-limit.trusted-proxies}（或 loopback 自动可信）才采信 XFF，
 * 且取右起首个非可信 IP（反代在右追加真实 peer、左首可伪造值弃之）。
 *
 * <p><b>loopback 豁免</b>：解析出的 client IP 为 {@code 127.}/{@code ::1}/{@code 0:0:0:0:0:0:0:1}/{@code localhost}
 * 不限流（dev/测试本机访问、内部可信；rate-limit 面向外部流量）。限流 429 测试须带非 loopback 的
 * {@code X-Forwarded-For} 触发（loopback peer 自动可信、采信 XFF）。
 *
 * <p><b>key 维度</b>：{@code {endpoint}:{ip}}（如 {@code login:1.2.3.4}），各端点独立桶、同 IP 不同端点不共享配额。
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter rateLimiter;
    private final CherrySecurityProperties.RateLimit rateLimit;
    /** 可信代理 IP 集（{@link CherrySecurityProperties.RateLimit#getTrustedProxies()} 归一化、小写、去空）。 */
    private final Set<String> trustedProxies;

    public RateLimitFilter(RateLimiter rateLimiter, CherrySecurityProperties.RateLimit rateLimit) {
        this.rateLimiter = rateLimiter;
        this.rateLimit = rateLimit;
        this.trustedProxies = rateLimit.getTrustedProxies() == null
                ? Set.of()
                : rateLimit.getTrustedProxies().stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .map(String::toLowerCase)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        EndpointSpec spec = resolveSpec(request.getRequestURI());
        if (spec == null) {
            filterChain.doFilter(request, response);
            return;
        }
        String ip = resolveClientIp(request.getRemoteAddr(), request.getHeader("X-Forwarded-For"), trustedProxies);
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

    /**
     * 解析客户端真实 IP（防 X-Forwarded-For 伪造绕过限流，§6.3）。
     *
     * <p>规则：
     * <ul>
     *   <li>TCP {@code remoteAddr} 为可信代理（命中 {@code trustedProxies} 或 {@link #isLoopback}）
     *       -> 采信 XFF，取<b>右起首个非可信 IP</b>：可信反代在链右追加真实 peer、左首可被客户端伪造故弃之；
     *       XFF 缺省/全可信 -> 退回 {@code remoteAddr}。</li>
     *   <li>{@code remoteAddr} 非可信 -> 直接用 {@code remoteAddr}、忽略 XFF
     *       （默认直连部署即此态，客户端无法借轮换 XFF 分散到不同桶绕过限流）。</li>
     * </ul>
     *
     * <p>两道防线：默认忽略 XFF（伪造无从生效）；即便采信亦取反代追加的右首真实值（左首伪造值弃之）。
     *
     * @param remoteAddr TCP 对端地址（不可被 header 伪造，仅网络层可控）
     * @param xffHeader  {@code X-Forwarded-For} 头（可为空；客户端可任意伪造）
     * @param trustedProxies 可信代理 IP 集（小写归一）；loopback 始终视为可信
     * @return 用于限流桶 key 的客户端 IP
     */
    static String resolveClientIp(String remoteAddr, String xffHeader, Set<String> trustedProxies) {
        if (remoteAddr != null && (isLoopback(remoteAddr) || trustedProxies.contains(remoteAddr.toLowerCase(Locale.ROOT)))) {
            if (xffHeader != null && !xffHeader.isBlank()) {
                String[] hops = xffHeader.split(",");
                for (int i = hops.length - 1; i >= 0; i--) {
                    String hop = hops[i].trim();
                    if (hop.isEmpty() || isLoopback(hop) || trustedProxies.contains(hop.toLowerCase(Locale.ROOT))) {
                        continue; // 可信跳：反代追加的自身 peer，跳过、继续向左找原始客户端
                    }
                    return hop; // 右起首个非可信 = 反代记录的真实客户端（左首伪造值不会到达此点）
                }
                // XFF 全为可信跳/空：无可定位客户端，退回 remoteAddr
            }
        }
        // 非可信 peer，或无可采信 XFF：用 TCP remoteAddr（XFF 被忽略，伪造无从绕过）
        return remoteAddr;
    }

    /** loopback 豁免；字符串比对避 {@code InetAddress.getByName} 的 DNS 风险（XFF 可能为任意串）。 */
    static boolean isLoopback(String ip) {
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
