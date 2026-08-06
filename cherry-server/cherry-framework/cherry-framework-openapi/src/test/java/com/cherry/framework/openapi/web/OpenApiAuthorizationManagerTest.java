package com.cherry.framework.openapi.web;

import com.cherry.common.constant.OpenApiConstants;
import com.cherry.framework.api.OpenApiAuthPort;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link OpenApiAuthorizationManager} 授权断言（P5，§6.4）。
 *
 * <p>{@code extractVersion}（URL 版本解析）+ {@code check}（appId 属性 -> sys_app_api 矩阵委托）。
 * app 鉴权无 SecurityContext（§6.4），appId 取请求属性（AppAuthFilter 置）、授权不经 @PreAuthorize。
 */
class OpenApiAuthorizationManagerTest {

    @Test
    void extractVersion_v1AfterOpenapi() {
        assertThat(OpenApiAuthorizationManager.extractVersion("/openapi/v1/ping")).isEqualTo("v1");
    }

    @Test
    void extractVersion_v2NestedPath() {
        assertThat(OpenApiAuthorizationManager.extractVersion("/openapi/v2/users/123")).isEqualTo("v2");
    }

    @Test
    void extractVersion_noVersionSegment_empty() {
        assertThat(OpenApiAuthorizationManager.extractVersion("/openapi/ping")).isEqualTo("");
        assertThat(OpenApiAuthorizationManager.extractVersion("/openapi/v1a/ping")).isEqualTo("");
    }

    @Test
    void extractVersion_nullOrEmpty_empty() {
        assertThat(OpenApiAuthorizationManager.extractVersion(null)).isEqualTo("");
        assertThat(OpenApiAuthorizationManager.extractVersion("")).isEqualTo("");
    }

    @Test
    void check_appIdPresentAuthorized_granted() {
        OpenApiAuthPort port = mock(OpenApiAuthPort.class);
        when(port.isAuthorized(10L, "/openapi/v1/ping", "GET", "v1")).thenReturn(true);

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setMethod("GET");
        req.setRequestURI("/openapi/v1/ping");
        req.setAttribute(OpenApiConstants.ATTR_APP_ID, 10L);

        OpenApiAuthorizationManager mgr = new OpenApiAuthorizationManager(port);
        AuthorizationResult decision = mgr.authorize(noAuth(), new RequestAuthorizationContext(req));

        assertThat(decision.isGranted()).isTrue();
        verify(port).isAuthorized(10L, "/openapi/v1/ping", "GET", "v1");
    }

    @Test
    void check_appIdPresentUnauthorized_denied() {
        OpenApiAuthPort port = mock(OpenApiAuthPort.class);
        when(port.isAuthorized(10L, "/openapi/v1/echo", "POST", "v1")).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setMethod("POST");
        req.setRequestURI("/openapi/v1/echo");
        req.setAttribute(OpenApiConstants.ATTR_APP_ID, 10L);

        AuthorizationResult decision =
                new OpenApiAuthorizationManager(port).authorize(noAuth(), new RequestAuthorizationContext(req));

        assertThat(decision.isGranted()).isFalse();
    }

    @Test
    void check_appIdMissing_deniedAndPortNeverCalled() {
        // 未经 AppAuthFilter 解析（无 appId 属性）-> 拒、且不查授权矩阵（§6.4 链序保证先 auth 后 authz）
        OpenApiAuthPort port = mock(OpenApiAuthPort.class);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRequestURI("/openapi/v1/ping");

        AuthorizationResult decision =
                new OpenApiAuthorizationManager(port).authorize(noAuth(), new RequestAuthorizationContext(req));

        assertThat(decision.isGranted()).isFalse();
        verify(port, never()).isAuthorized(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    private static Supplier<org.springframework.security.core.Authentication> noAuth() {
        return () -> null; // app 鉴权无 SecurityContext（§6.4），authentication 不被读
    }
}
