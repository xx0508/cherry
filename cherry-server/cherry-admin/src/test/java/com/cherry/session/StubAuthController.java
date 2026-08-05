package com.cherry.session;

import com.cherry.framework.api.TokenPair;
import com.cherry.framework.api.TokenRefreshException;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserSessionPort;
import com.cherry.framework.security.CherrySecurityProperties;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * P2a 检查点 stub 登录控制器（test sources，§13 P2 检查点）。最小登录/刷新/登出/踢人端点，
 * 验证 {@link UserSessionPort} 全链路（签发→受保护接口→刷新→登出→踢人）。
 *
 * <p>P2a stub 口径（§6.3）：
 * <ul>
 *   <li>登录明文校验 admin/admin123（P3 真实路径：sys_user 查询 + BCrypt + tenantCode 解析租户，§6.3）。</li>
 *   <li>refresh 走 httpOnly + SameSite=Strict cookie（§6.3）；access 不入 cookie。</li>
 *   <li>logout/kick 经 Bearer（内网链 authenticated，非 permitAll）。</li>
 * </ul>
 * P3 真实 AuthController 落 cherry-system 后本类删。
 */
@RestController
@RequestMapping("/auth")
public class StubAuthController {

    public static final String REFRESH_COOKIE = "cherry_refresh";

    /** V1__init admin 账号 id（=2，§5.3 种子；P2a stub 钉死，P3 真实路径由 sys_user 查询得） */
    private static final long ADMIN_USER_ID = 2L;

    private final UserSessionPort userSessionPort;
    private final CherrySecurityProperties properties;

    public StubAuthController(UserSessionPort userSessionPort, CherrySecurityProperties properties) {
        this.userSessionPort = userSessionPort;
        this.properties = properties;
    }

    public record LoginRequest(String username, String password) {}

    public record LoginResponse(String accessToken, Instant expiresAt) {}

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody LoginRequest req, HttpServletResponse resp) {
        // P2a stub：明文校验（P3 BCrypt + sys_user，§6.3）
        if (!"admin".equals(req.username()) || !"admin123".equals(req.password())) {
            return ResponseEntity.status(401).build();
        }
        UserContext uc = new UserContext(
                ADMIN_USER_ID, properties.getPlatformTenantId(), "admin",
                null, Set.of(), UserContext.DATA_SCOPE_ALL,
                Set.of(properties.getSuperAdminRoleKey()), Set.of(), false);
        TokenPair pair = userSessionPort.login(uc);
        setRefreshCookie(resp, pair.refreshToken());
        return ResponseEntity.ok(new LoginResponse(pair.accessToken(), pair.expiresAt()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshId,
            HttpServletResponse resp) throws TokenRefreshException {
        if (refreshId == null) {
            return ResponseEntity.status(401).build();
        }
        TokenPair pair = userSessionPort.refresh(refreshId);   // CAS 失配抛 REPLAYED -> 500（stub 不细分映射，§6.3）
        setRefreshCookie(resp, pair.refreshToken());           // 滚动新 refresh cookie
        return ResponseEntity.ok(new LoginResponse(pair.accessToken(), pair.expiresAt()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            userSessionPort.logout(authHeader.substring("Bearer ".length()).trim());
        }
        return ResponseEntity.ok().build();
    }

    /** P2a stub：踢人（admin 自踢验失效；P3 加 @PreAuthorize 超管门，§6.2） */
    @PostMapping("/kick")
    public ResponseEntity<Void> kick(@RequestParam Long userId) {
        userSessionPort.kickUser(userId);
        return ResponseEntity.ok().build();
    }

    private void setRefreshCookie(HttpServletResponse resp, String refreshId) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, refreshId)
                .httpOnly(true)
                .secure(false)            // dev HTTP；prod secure(true) + SameSite=Strict 防 CSRF（§6.3）
                .path("/auth")
                .sameSite("Strict")
                .maxAge(Duration.ofDays(7))
                .build();
        resp.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
