package com.cherry.session;

import com.cherry.framework.api.TokenPair;
import com.cherry.framework.api.TokenRefreshException;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserSessionPort;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.framework.security.captcha.CaptchaService;
import com.cherry.framework.security.login.LoginAttemptService;
import com.cherry.framework.security.session.ConcurrentSessionLimitException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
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
 * P2b stub 登录控制器（test sources，§13 P2 检查点）。最小登录/刷新/登出/踢人/验证码端点，
 * 验证 {@link UserSessionPort} 全链路 + @pms + captcha 升级 + 会话上限。
 *
 * <p>P2b stub 口径（§6.3）：
 * <ul>
 *   <li>两 stub 账号：admin/admin123（平台超管，§5.3 种子 userId=2）、user/user123（普通用户 perms={test:perm}，userId=3）。</li>
 *   <li>登录失败 N 次（{@code login-fail-threshold}）后强制 captcha（{@link LoginAttemptService} 渐进摩擦，§6.3）。</li>
 *   <li>captcha 经 {@link CaptchaService}（手写 BufferedImage，§6.3）；GET /auth/captcha permitAll。</li>
 *   <li>refresh 走 httpOnly + SameSite=Strict cookie；logout/kick 经 Bearer。</li>
 * </ul>
 * P3 真实 AuthController 落 cherry-system 后本类删。
 */
@RestController
@RequestMapping("/auth")
public class StubAuthController {

    public static final String REFRESH_COOKIE = "cherry_refresh";
    /** captcha 升级响应头：缺失 captcha 时置 true，客户端据此拉 /auth/captcha（§6.3） */
    public static final String CAPTCHA_REQUIRED_HEADER = "X-Captcha-Required";

    /** V1__init admin 账号 id（=2，§5.3 种子） */
    private static final long ADMIN_USER_ID = 2L;
    /** stub 普通用户 id（P2b：验 @pms 放行/拒绝；P3 真实 sys_user 替换） */
    private static final long USER_USER_ID = 3L;

    private final UserSessionPort userSessionPort;
    private final CherrySecurityProperties properties;
    private final CaptchaService captchaService;
    private final LoginAttemptService loginAttemptService;

    public StubAuthController(UserSessionPort userSessionPort,
                              CherrySecurityProperties properties,
                              CaptchaService captchaService,
                              LoginAttemptService loginAttemptService) {
        this.userSessionPort = userSessionPort;
        this.properties = properties;
        this.captchaService = captchaService;
        this.loginAttemptService = loginAttemptService;
    }

    public record LoginRequest(String username, String password, String captchaId, String captcha) {}

    public record LoginResponse(String accessToken, Instant expiresAt) {}

    /** GET /auth/captcha：生成验证码（permitAll，§6.3） */
    @GetMapping("/captcha")
    public CaptchaService.CaptchaVo captcha() {
        return captchaService.generate();
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody LoginRequest req, HttpServletResponse resp) {
        Long tenantId = properties.getPlatformTenantId();
        String username = req.username();

        // §6.3 captcha 升级：失败 >= 阈值后强制校验
        if (properties.isCaptchaEnabled() && loginAttemptService.requiresCaptcha(tenantId, username)) {
            if (req.captchaId() == null || req.captcha() == null) {
                return captchaRequired();
            }
            if (!captchaService.validate(req.captchaId(), req.captcha())) {
                return ResponseEntity.status(401).build();   // captcha 失配（校验即消费）
            }
        }

        // 解析 stub 账号（admin/user；密码错或未知用户均 401）
        UserContext uc = resolveStubAccount(username, req.password());
        if (uc == null) {
            // 仅已知用户记失败（防枚举 + 避对不存在账号刷 captcha，§6.3）
            if (isKnownStubUser(username)) {
                loginAttemptService.recordFailure(tenantId, username);
            }
            return ResponseEntity.status(401).build();
        }

        // 成功：清失败计数 + 签发
        loginAttemptService.clearOnSuccess(tenantId, username);
        TokenPair pair;
        try {
            pair = userSessionPort.login(uc);
        } catch (ConcurrentSessionLimitException e) {
            return ResponseEntity.status(409).build();   // REJECT_NEW 策略 -> 409
        }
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

    /** P2b stub：踢人（admin 自踢验失效；P3 加 @PreAuthorize 超管门，§6.2） */
    @PostMapping("/kick")
    public ResponseEntity<Void> kick(@RequestParam Long userId) {
        userSessionPort.kickUser(userId);
        return ResponseEntity.ok().build();
    }

    // ---- stub 账号解析 ----

    private UserContext resolveStubAccount(String username, String password) {
        if ("admin".equals(username) && "admin123".equals(password)) {
            return new UserContext(
                    ADMIN_USER_ID, properties.getPlatformTenantId(), "admin",
                    null, Set.of(), UserContext.DATA_SCOPE_ALL,
                    Set.of(properties.getSuperAdminRoleKey()), Set.of(), false);
        }
        if ("user".equals(username) && "user123".equals(password)) {
            return new UserContext(
                    USER_USER_ID, properties.getPlatformTenantId(), "user",
                    null, Set.of(), UserContext.DATA_SCOPE_ALL,
                    Set.of("user"), Set.of("test:perm"), false);
        }
        return null;
    }

    private boolean isKnownStubUser(String username) {
        return "admin".equals(username) || "user".equals(username);
    }

    private ResponseEntity<LoginResponse> captchaRequired() {
        return ResponseEntity.status(401).header(CAPTCHA_REQUIRED_HEADER, "true").build();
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
