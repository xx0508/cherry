package com.cherry.system.controller;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.TokenPair;
import com.cherry.framework.api.TokenRefreshException;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserSessionPort;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.framework.security.captcha.CaptchaService;
import com.cherry.framework.security.login.LoginAttemptService;
import com.cherry.framework.security.session.ConcurrentSessionLimitException;
import com.cherry.system.domain.SysTenant;
import com.cherry.system.domain.SysUser;
import com.cherry.system.domain.vo.RouterVo;
import com.cherry.system.domain.vo.UserInfoVo;
import com.cherry.system.service.SysMenuService;
import com.cherry.system.service.SysTenantService;
import com.cherry.system.service.SysUserService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 认证控制器（§6.3，P3 落 cherry-system、controller+service 内聚）。不透明 token 全链路编排：
 * 登录（tenant 解析 + captcha 升级 + BCrypt 校验 + 等时化 + 签发）/ 刷新 / 登出 / userInfo / getRouters。
 *
 * <p>登录流程（§6.3）：
 * <ol>
 *   <li>captcha 升级：失败 &gt;= 阈值后强制校验（{@link LoginAttemptService} 渐进摩擦，非硬锁）。</li>
 *   <li>取 tenant：{@code tenantCode} 解析 {@code sys_tenant} + 校验 status 启用/expire_time 未过期。</li>
 *   <li>{@code runAsTenant(tenantId)} 下 {@link SysUserService#loadForLogin} 取候选 SysUser（停用/无密码/未找到返 null）。</li>
 *   <li>BCrypt 校验：候选为 null 时跑固定 dummy BCrypt（等 cost=10、等时化、消除存在性时序侧信道，§6.3）。</li>
 *   <li>失败统一泛化 401 + 计数（对全部 username 一致、不判存在，§6.3）；成功清计数 +
 *       {@link SysUserService#buildUserContext} 组装 UserContext -> {@link UserSessionPort#login} 签发。</li>
 * </ol>
 * access token 入响应体、refresh token 入 httpOnly + SameSite=Strict cookie（不入体防 XSS，§6.3）。
 *
 * <p>P4 datascope 落地后：登录 {@code loadForLogin/buildUserContext} 须推送 auth-lookup 作用域
 * UserContext(dataScope=ALL) 避 sys_user 受约束表触发 fail-closed（§3.3/§5.4 auth-lookup 例外）；P3 未注册 dialect、暂不涉。
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    public static final String REFRESH_COOKIE = "cherry_refresh";
    /** captcha 升级响应头：缺失 captcha 时置 true，客户端据此拉 /auth/captcha（§6.3） */
    public static final String CAPTCHA_REQUIRED_HEADER = "X-Captcha-Required";

    /** 默认租户编码（单租户部署恒为 'default' = V1__init 种子租户 id=1，§5.3） */
    private static final String DEFAULT_TENANT_CODE = "default";

    private final SysTenantService tenantService;
    private final SysUserService userService;
    private final SysMenuService menuService;
    private final UserSessionPort userSessionPort;
    private final CurrentUserProvider currentUserProvider;
    private final CherrySecurityProperties properties;
    private final CaptchaService captchaService;
    private final LoginAttemptService loginAttemptService;
    private final PasswordEncoder passwordEncoder;

    /** 等时化 dummy BCrypt 哈希（cost=10 与生产一致，用户不存在时跑等长比对，§6.3） */
    private final String dummyHash;

    public AuthController(SysTenantService tenantService, SysUserService userService, SysMenuService menuService,
                          UserSessionPort userSessionPort, CurrentUserProvider currentUserProvider,
                          CherrySecurityProperties properties, CaptchaService captchaService,
                          LoginAttemptService loginAttemptService, PasswordEncoder passwordEncoder) {
        this.tenantService = tenantService;
        this.userService = userService;
        this.menuService = menuService;
        this.userSessionPort = userSessionPort;
        this.currentUserProvider = currentUserProvider;
        this.properties = properties;
        this.captchaService = captchaService;
        this.loginAttemptService = loginAttemptService;
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode("dummy-never-match");
    }

    public record LoginRequest(String tenantCode, String username, String password,
                               String captchaId, String captcha) {
    }

    public record LoginResponse(String accessToken, Instant expiresAt) {
    }

    // ---------------- captcha ----------------

    /** GET /auth/captcha：生成验证码（permitAll，§6.3） */
    @GetMapping("/captcha")
    public CaptchaService.CaptchaVo captcha() {
        return captchaService.generate();
    }

    // ---------------- login ----------------

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody LoginRequest req) {
        String tenantCode = (req.tenantCode() == null || req.tenantCode().isBlank())
                ? DEFAULT_TENANT_CODE : req.tenantCode();
        String username = req.username();

        // (1) tenant 解析 + status/expire 校验（§6.3）
        SysTenant tenant = tenantService.findByCode(tenantCode);
        if (!tenantService.isUsable(tenant)) {
            return ResponseEntity.status(401).build();   // 租户不存在/停用/过期（泛化、不细化泄漏存在性）
        }
        Long tenantId = tenant.getId();
        String password = req.password();

        // (2) captcha 升级：失败 >= 阈值后强制校验（§6.3）
        if (properties.isCaptchaEnabled() && loginAttemptService.requiresCaptcha(tenantId, username)) {
            if (req.captchaId() == null || req.captcha() == null) {
                return captchaRequired();
            }
            if (!captchaService.validate(req.captchaId(), req.captcha())) {
                return ResponseEntity.status(401).build();   // captcha 失配（校验即消费，§4.1）
            }
        }

        // (3) 加载候选（runAsTenant 自闭环，§6.3）
        SysUser user = userService.loadForLogin(tenantId, username);

        // (4) BCrypt 校验：候选为 null 时跑 dummy 等时化（§6.3）
        boolean ok = user != null && password != null
                && passwordEncoder.matches(password, user.getPassword());
        if (!ok) {
            // 等时化：候选为 null 亦跑等 cost BCrypt 比对（dummy 必返 false、仅消耗等量时间）
            if (user == null) {
                passwordEncoder.matches(password, dummyHash);
            }
            loginAttemptService.recordFailure(tenantId, username);   // 对全部 username 一致计数（§6.3）
            return ResponseEntity.status(401).build();
        }

        // (5) 成功：清计数 + 组装 UserContext + 签发
        loginAttemptService.clearOnSuccess(tenantId, username);
        UserContext uc = TenantContextHolder.runAsTenant(tenantId, () -> userService.buildUserContext(user));
        TokenPair pair;
        try {
            pair = userSessionPort.login(uc);
        } catch (ConcurrentSessionLimitException e) {
            return ResponseEntity.status(409).build();   // REJECT_NEW 策略 -> 409（§6.2）
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(pair.refreshToken()).toString())
                .body(new LoginResponse(pair.accessToken(), pair.expiresAt()));
    }

    // ---------------- refresh ----------------

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshId) throws TokenRefreshException {
        if (refreshId == null) {
            return ResponseEntity.status(401).build();
        }
        TokenPair pair = userSessionPort.refresh(refreshId);   // CAS 失配抛 REPLAYED -> 500（P3a 不细分映射，§6.3）
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(pair.refreshToken()).toString())  // 滚动新 refresh cookie
                .body(new LoginResponse(pair.accessToken(), pair.expiresAt()));
    }

    // ---------------- logout ----------------

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            userSessionPort.logout(authHeader.substring("Bearer ".length()).trim());
        }
        return ResponseEntity.ok().build();
    }

    // ---------------- userInfo / getRouters ----------------

    /** GET /auth/userInfo：当前用户信息（roles/perms，供前端菜单与按钮级鉴权，§6.3） */
    @GetMapping("/userInfo")
    public ResponseEntity<UserInfoVo> userInfo() {
        UserContext uc = currentUserProvider.current();
        if (uc == null) {
            return ResponseEntity.status(401).build();
        }
        return ResponseEntity.ok(new UserInfoVo(
                uc.userId(), uc.username(), uc.tenantId(), uc.roles(), uc.perms()));
    }

    /** GET /auth/getRouters：当前用户路由树（超管见全量，§6.2） */
    @GetMapping("/getRouters")
    public ResponseEntity<List<RouterVo>> getRouters() {
        UserContext uc = currentUserProvider.current();
        if (uc == null) {
            return ResponseEntity.status(401).build();
        }
        boolean superAdmin = uc.tenantId() != null
                && uc.tenantId().equals(properties.getPlatformTenantId())
                && uc.roles() != null
                && uc.roles().contains(properties.getSuperAdminRoleKey());
        return ResponseEntity.ok(menuService.getRouters(uc.userId(), superAdmin));
    }

    // ---------------- helpers ----------------

    private ResponseEntity<LoginResponse> captchaRequired() {
        return ResponseEntity.status(401).header(CAPTCHA_REQUIRED_HEADER, "true").build();
    }

    private ResponseCookie refreshCookie(String refreshId) {
        return ResponseCookie.from(REFRESH_COOKIE, refreshId)
                .httpOnly(true)
                .secure(false)            // dev HTTP；prod secure(true) + SameSite=Strict 防 CSRF（§6.3）
                .path("/auth")
                .sameSite("Strict")
                .maxAge(Duration.ofDays(7))
                .build();
    }
}
