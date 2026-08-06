package com.cherry.framework.openapi.web;

import com.cherry.common.constant.OpenApiConstants;
import com.cherry.framework.core.ratelimit.RateLimiter;
import com.cherry.framework.openapi.CherryOpenApiProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * 开放接口 per-app 限流过滤器（P5 -> framework-openapi，§6.4/§10.4）。
 *
 * <p>{@code /openapi/**} 链、位于授权阶段之后（{@code addFilterAfter(AuthorizationFilter)}，§6.1 链序
 * auth -> authz -> 限流）：仅已鉴权+已授权请求消费 per-app 配额，authz 失败的请求不耗额。
 *
 * <p>双层令牌桶（Bucket4j，经 {@link RateLimiter} SPI，本地/Redis 随 {@code spring.cache.type} 切，§4.3/§10.4）：
 * <ul>
 *   <li><b>QPS</b>：{@code capacity=rate_qps}、{@code rate_qps}/s 补充（突发=rate_qps、稳态 rate_qps/s）。</li>
 *   <li><b>日配额</b>：{@code capacity=rate_day}、{@code rate_day}/24h 补充。</li>
 * </ul>
 * 配额取自 {@link AppAuthFilter} 置的请求属性（{@code sys_app.rate_qps/rate_day}），为空走
 * {@link CherryOpenApiProperties} 默认。超限返 {@code 429 + Retry-After}（§8 限流响应规范）。
 *
 * <p>非 {@code @Component}：由 {@code OpenApiSecurityConfig} 链 bean 内 new。
 */
public class OpenApiRateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter rateLimiter;
    private final CherryOpenApiProperties properties;

    public OpenApiRateLimitFilter(RateLimiter rateLimiter, CherryOpenApiProperties properties) {
        this.rateLimiter = rateLimiter;
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Object appIdAttr = request.getAttribute(OpenApiConstants.ATTR_APP_ID);
        if (!(appIdAttr instanceof Long appId)) {
            // 无 appId（未经 AppAuthFilter）-> 不限流放行（authz 阶段已应拒）
            filterChain.doFilter(request, response);
            return;
        }
        int rateQps = resolveInt(request.getAttribute(OpenApiConstants.ATTR_RATE_QPS), properties.getDefaultRateQps());
        long rateDay = resolveLong(request.getAttribute(OpenApiConstants.ATTR_RATE_DAY), properties.getDefaultRateDay());

        // QPS 桶（capacity=rateQps、rateQps/s）
        if (!rateLimiter.tryAcquire("openapi:qps:" + appId, rateQps, rateQps, Duration.ofSeconds(1))) {
            writeTooManyRequests(response, "请求过于频繁，请稍后再试");
            return;
        }
        // 日配额桶（capacity=rateDay、rateDay/24h）
        int dayCap = (int) Math.min(rateDay, Integer.MAX_VALUE);
        if (dayCap > 0 && !rateLimiter.tryAcquire("openapi:day:" + appId, dayCap, dayCap, Duration.ofDays(1))) {
            writeTooManyRequests(response, "日调用量超限，请明日再试");
            return;
        }
        filterChain.doFilter(request, response);
    }

    /** 429 + Retry-After（§8 限流响应规范：错误走 JSON，不计入 401 refresh 重试链，§9） */
    private void writeTooManyRequests(HttpServletResponse response, String msg) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Retry-After", "60");
        response.getWriter().write("{\"code\":429,\"msg\":\"" + msg + "\"}");
    }

    private static int resolveInt(Object attr, int fallback) {
        if (attr instanceof Integer i && i > 0) {
            return i;
        }
        return fallback;
    }

    private static long resolveLong(Object attr, long fallback) {
        if (attr instanceof Long l && l > 0) {
            return l;
        }
        if (attr instanceof Integer i && i > 0) {
            return i;
        }
        return fallback;
    }
}
