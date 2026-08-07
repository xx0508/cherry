package com.cherry.framework.openapi.web;

import com.cherry.common.constant.OpenApiConstants;
import com.cherry.framework.api.OpenApiAuthPort;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * 开放接口授权管理器（P5 -> framework-openapi，§6.4）。
 *
 * <p>{@code /openapi/**} 链的授权阶段（AuthorizationFilter 调用）。app 鉴权无 SecurityContext（§6.4），
 * 授权不经 {@code @PreAuthorize}/{@code @pms}（开放接口控制器禁 {@code @PreAuthorize}），而经本管理器
 * 查 {@code sys_app_api} 授权矩阵：{@link OpenApiAuthPort#isAuthorized(Long, String, String, String)}。
 *
 * <p>appId 取自 {@link AppAuthFilter} 置的请求属性（{@link OpenApiConstants#ATTR_APP_ID}）；
 * path/method 取自请求；version 从路径解析（{@code /openapi/v1/ping -> v1}，§8 URL 版本）。
 * 拒绝时 Spring Security 抛 {@code AccessDeniedException} -> 链 accessDeniedHandler 置 403。
 */
public class OpenApiAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {

    private static final Logger log = LoggerFactory.getLogger(OpenApiAuthorizationManager.class);

    private final OpenApiAuthPort openApiAuthPort;

    public OpenApiAuthorizationManager(OpenApiAuthPort openApiAuthPort) {
        this.openApiAuthPort = openApiAuthPort;
    }

    @Override
    public AuthorizationResult authorize(Supplier<? extends Authentication> authentication, RequestAuthorizationContext context) {
        HttpServletRequest request = context.getRequest();
        Object appIdAttr = request.getAttribute(OpenApiConstants.ATTR_APP_ID);
        if (!(appIdAttr instanceof Long appId)) {
            // 未经 AppAuthFilter 解析（理论上链顺序保证先 auth 后 authz）-> 拒
            log.debug("开放接口授权拒绝: 缺 appId 请求属性（AppAuthFilter 未通过?）");
            return new AuthorizationDecision(false);
        }
        String path = request.getRequestURI();
        String method = request.getMethod().toUpperCase(Locale.ROOT);
        String version = extractVersion(path);
        boolean granted = openApiAuthPort.isAuthorized(appId, path, method, version);
        if (!granted) {
            log.debug("开放接口授权拒绝: app={} path={} {} v={}", appId, path, method, version);
        }
        return new AuthorizationDecision(granted);
    }

    /**
     * 从路径解析 API 版本（§8 URL 版本 {@code /v1/}）。
     * {@code /openapi/v1/ping -> v1}；取 {@code openapi} 段之后首个 {@code v\d+} 段；无则空串。
     */
    static String extractVersion(String path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        String[] segments = path.split("/");
        for (String seg : segments) {
            if (seg.length() > 1 && (seg.charAt(0) == 'v' || seg.charAt(0) == 'V')
                    && seg.substring(1).matches("\\d+")) {
                return seg;
            }
        }
        return "";
    }
}
