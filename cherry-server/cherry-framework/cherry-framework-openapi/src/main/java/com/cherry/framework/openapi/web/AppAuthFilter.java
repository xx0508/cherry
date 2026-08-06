package com.cherry.framework.openapi.web;

import com.cherry.common.constant.CacheConstants;
import com.cherry.common.constant.OpenApiConstants;
import com.cherry.framework.api.AppCredential;
import com.cherry.framework.api.AppCredentialPort;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.openapi.CherryOpenApiProperties;
import com.cherry.framework.openapi.util.OpenApiSignatures;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;

/**
 * 开放接口鉴权过滤器（P5 -> framework-openapi，§6.4）。
 *
 * <p>{@code /openapi/**} 链专用（{@code @Order(2)} SecurityFilterChain）。校验流程：
 * <ol>
 *   <li>取 {@code X-App-Key}/{@code X-Timestamp}/{@code X-Nonce}/{@code X-Signature} 头；缺一 -> 401。</li>
 *   <li><b>跨租户</b>查 {@code sys_app} by app_key（全局唯一，{@code runCrossTenant}，§6.4）-> app 凭证
 *       （{@link AppCredentialPort}，明文 app_secret）；停用/不存在 -> 401。</li>
 *   <li>时间戳窗口（±{@code timestampWindow}，§6.4）；超窗 -> 401。</li>
 *   <li>HMAC-SHA256 签名校验（app_secret 明文重算、{@code MessageDigest.isEqual} 常量时间比对，§6.4）；
 *       失配 -> 401。<b>签名先于 nonce</b>：坏签名不消费 nonce，允许同 nonce 重签重试。</li>
 *   <li>nonce 去重（{@code openapi:nonce} 缓存 {@code putIfAbsent} 原子 check-and-set，§4.1/§6.4）；
 *       命中即重放 -> 401。</li>
 *   <li>通过 -> 切 {@code runAsTenant(app.tenantId)} + 推 app 作用域 {@link UserContext}（{@code dataScope=ALL}
 *       短路 dept 注入、{@code userId=appId} 供审计，§6.4）+ 置 appId/tenantId 请求属性供下游。</li>
 * </ol>
 *
 * <p>非 {@code @Component}：由 {@code OpenApiSecurityConfig} 链 bean 内 new（避 Boot Filter 自动注册重复挂载，
 * 同 {@code TokenAuthFilter}）。finally 清 {@code TenantContextHolder}/{@code UserContextHolder} ThreadLocal（§10.1）。
 */
public class AppAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AppAuthFilter.class);

    private final AppCredentialPort appCredentialPort;
    private final CacheManager cacheManager;
    private final CherryOpenApiProperties properties;

    public AppAuthFilter(AppCredentialPort appCredentialPort, CacheManager cacheManager,
                         CherryOpenApiProperties properties) {
        this.appCredentialPort = appCredentialPort;
        this.cacheManager = cacheManager;
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        // 缓存请求体（算 bodyHash + 供 controller 重复读，§6.4）
        CachedBodyHttpServletRequest cachedReq = new CachedBodyHttpServletRequest(request);

        String appKey = cachedReq.getHeader(OpenApiConstants.HEADER_APP_KEY);
        String timestamp = cachedReq.getHeader(OpenApiConstants.HEADER_TIMESTAMP);
        String nonce = cachedReq.getHeader(OpenApiConstants.HEADER_NONCE);
        String signature = cachedReq.getHeader(OpenApiConstants.HEADER_SIGNATURE);

        if (isBlank(appKey) || isBlank(timestamp) || isBlank(nonce) || isBlank(signature)) {
            writeUnauthorized(response, "缺少鉴权头（app-key/timestamp/nonce/signature）");
            return;
        }

        // app_key 跨租户解析（全局唯一；AppCredentialPort impl 内 runCrossTenant 旁路查 sys_app，§6.4）
        AppCredential cred = appCredentialPort.lookup(appKey).orElse(null);
        if (cred == null || !cred.enabled()) {
            writeUnauthorized(response, "无效或已停用的 app_key");
            return;
        }

        // 时间戳窗口校验（§6.4 ±5min）
        long ts;
        try {
            ts = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            writeUnauthorized(response, "时间戳格式非法");
            return;
        }
        long now = Instant.now().getEpochSecond();
        long windowSec = properties.getTimestampWindow().toSeconds();
        if (Math.abs(now - ts) > windowSec) {
            writeUnauthorized(response, "请求时间戳超出允许窗口");
            return;
        }

        // 签名校验（§6.4：HMAC-SHA256 常量时间比对；签名先于 nonce，坏签名不消费 nonce）
        String bodyHash = OpenApiSignatures.sha256Hex(cachedReq.cachedBody());
        String sigString = OpenApiSignatures.buildSignatureString(cachedReq, timestamp, nonce, bodyHash);
        String expected = OpenApiSignatures.hmacSha256Hex(cred.appSecret(), sigString);
        if (!OpenApiSignatures.constantTimeEquals(expected, signature)) {
            writeUnauthorized(response, "签名校验失败");
            return;
        }

        // nonce 去重（§4.1/§6.4：Cache.putIfAbsent 原子 check-and-set，命中即重放）
        if (nonce.length() < properties.getNonceMinLength()) {
            writeUnauthorized(response, "nonce 长度不足");
            return;
        }
        Cache nonceCache = cacheManager.getCache(CacheConstants.NONCE);
        if (nonceCache == null) {
            // openapi:nonce 缺失（cache type=none 关停）-> 防重放失效，prod 守卫已拒 none（§4.1）；此处置 500
            writeError(response, HttpStatus.INTERNAL_SERVER_ERROR, 500, "防重放缓存不可用");
            return;
        }
        Cache.ValueWrapper existing = nonceCache.putIfAbsent(nonce, Boolean.TRUE);
        if (existing != null) {
            writeUnauthorized(response, "请求已重放（nonce 已用）");
            return;
        }

        // 通过：切 app 租户 + 推 app 作用域 UserContext（§6.4 dataScope=ALL 短路 dept、userId=appId 供审计）
        cachedReq.setAttribute(OpenApiConstants.ATTR_APP_ID, cred.appId());
        cachedReq.setAttribute(OpenApiConstants.ATTR_TENANT_ID, cred.tenantId());
        cachedReq.setAttribute(OpenApiConstants.ATTR_RATE_QPS, cred.rateQps());
        cachedReq.setAttribute(OpenApiConstants.ATTR_RATE_DAY, cred.rateDay());
        TenantContextHolder.set(new Object[]{cred.tenantId()});
        UserContextHolder.set(UserContext.appScope(cred.appId(), cred.tenantId()));
        // Mark authenticated (non-anonymous) so an authz denial routes to accessDeniedHandler -> 403
        // instead of being misread as "unauthenticated" -> 401. SecurityContext is NOT cleared here:
        // SecurityContextHolderFilter (chain head) clears it in its finally; clearing in this filter's
        // finally would race ahead of ExceptionTranslationFilter and restore the 401 misroute (see TokenAuthFilter).
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(cred.appId(), null, java.util.Collections.emptyList()));
        try {
            filterChain.doFilter(cachedReq, response);
        } finally {
            // 仅清本过滤器推送的 ThreadLocal（§10.1 防虚拟线程泄漏）
            UserContextHolder.clear();
            TenantContextHolder.clear();
        }
    }

    private void writeUnauthorized(HttpServletResponse response, String msg) throws IOException {
        writeError(response, HttpStatus.UNAUTHORIZED, 401, msg);
    }

    private void writeError(HttpServletResponse response, HttpStatus status, int code, String msg) throws IOException {
        log.debug("开放接口鉴权拒绝: {}", msg);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"code\":" + code + ",\"msg\":\"" + msg + "\"}");
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
