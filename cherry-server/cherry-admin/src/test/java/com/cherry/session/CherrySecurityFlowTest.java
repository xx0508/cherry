package com.cherry.session;

import com.cherry.common.constant.CacheConstants;
import com.cherry.framework.api.UserSessionPort;
import com.cherry.system.controller.AuthController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P2b-1 检查点测试（§13 P2 检查点）：RBAC @pms + captcha 升级 + 会话上限。
 *
 * <p>断言：
 * <ul>
 *   <li>captcha：GET /auth/captcha -> 200（captchaId + image）。</li>
 *   <li>@pms 放行：user(perms={system:user:query}) -> GET /system/user/3 200。</li>
 *   <li>@pms 拒绝：user(缺 system:role:list) -> GET /system/role/list 403。</li>
 *   <li>超管短路：admin(缺 system:user:query) -> GET /system/user/3 200（@pms 不读 perms 直接放行，§6.2）。</li>
 *   <li>失败升级：密码错 N 次（loginFailThreshold=3）后强制 captcha（X-Captcha-Required）。</li>
 *   <li>会话上限：concurrentSessionLimit=2、KICK_OLDEST，登录 3 次 -> 第 1 个 token 即失效 401。</li>
 * </ul>
 * dev profile + 真实 MySQL（V1+V2 Flyway）+ caffeine 缓存。
 *
 * <p>运行：
 * <pre>{@code
 * DB_PASSWORD=123456 mvn -f cherry-server/cherry-admin/pom.xml test \
 *   -Dtest=CherrySecurityFlowTest -DargLine='-Dcherry.test.realmysql=true' -Djacoco.skip=true
 * }</pre>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "cherry.security.concurrent-session-limit=2",
                "cherry.security.login-fail-threshold=3"
        })
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherrySecurityFlowTest {

    /** 测试账号：admin=种子超管(id=2)、user=@BeforeEach 种真实账号(id=3,tenant=1,role_key='user' 非超管,perms='system:user:query') */
    private static final long ADMIN_ID = 2L;
    private static final long USER_ID = 3L;
    private static final Long PLATFORM_TENANT_ID = 1L;

    @LocalServerPort
    int port;

    @Autowired
    CacheManager cacheManager;

    @Autowired
    UserSessionPort userSessionPort;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private RestClient client;

    @BeforeEach
    void setUp() {
        client = RestClient.builder().baseUrl("http://localhost:" + port).build();
        seedTestUser();
    }

    /** 隔离：每测试后踢两 stub 账号全量会话 + 清 loginfail 计数（避跨测试污染计数/会话上限） */
    @AfterEach
    void cleanup() {
        userSessionPort.kickUser(ADMIN_ID);
        userSessionPort.kickUser(USER_ID);
        var lf = cacheManager.getCache(CacheConstants.LOGIN_FAIL);
        if (lf != null) {
            lf.evict(PLATFORM_TENANT_ID + ":admin");
            lf.evict(PLATFORM_TENANT_ID + ":user");
        }
        cleanupTestUser();
    }

    /**
     * 种真实 'user/user123' 账号（tenant_id=1，role_key='user' 非超管键 + perms='system:user:query'，§6.2 验 @pms 放行/拒绝）。
     * 替代 P2b stub 固定 UserContext：密码经应用 {@link PasswordEncoder} 编码（不硬编码哈希）。
     */
    private void seedTestUser() {
        String hash = passwordEncoder.encode("user123");
        // sys_menu（全局，无 tenant_id）：F 按钮 perms='system:user:query'
        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, order_num, path, component, menu_type, visible, status, perms, icon, is_cache,
                                      create_by, update_by, create_time, update_time, deleted, version)
                VALUES (2000, 0, '测试权限', 0, NULL, NULL, 'F', 0, 0, 'system:user:query', NULL, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
                ON DUPLICATE KEY UPDATE perms = VALUES(perms), menu_type = VALUES(menu_type), status = VALUES(status), deleted = 0
                """);
        // sys_role（tenant_id=1，role_key='user' 非超管键、data_scope=1）
        jdbc.update("""
                INSERT INTO sys_role (id, tenant_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status,
                                      create_by, update_by, create_time, update_time, deleted, version)
                VALUES (3000, 1, '测试角色', 'user', 99, 1, 1, 1, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
                ON DUPLICATE KEY UPDATE role_key = VALUES(role_key), data_scope = VALUES(data_scope), status = VALUES(status), deleted = 0
                """);
        // sys_user（tenant_id=1，user_name='user'，password=BCrypt('user123')）
        jdbc.update("""
                INSERT INTO sys_user (id, tenant_id, dept_id, user_name, nick_name, email, phone, sex, password, status, remark,
                                      create_by, update_by, create_time, update_time, deleted, version)
                VALUES (3, 1, NULL, 'user', '测试用户', NULL, NULL, 0, ?, 0, 'P3a-2 测试用户', 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
                ON DUPLICATE KEY UPDATE password = VALUES(password), status = VALUES(status), deleted = 0
                """, hash);
        // sys_user_role（user=3 <-> role=3000）
        jdbc.update("""
                INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, create_by, update_by, create_time, update_time, deleted, version)
                VALUES (3001, 1, 3, 3000, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
                ON DUPLICATE KEY UPDATE role_id = VALUES(role_id), deleted = 0
                """);
        // sys_role_menu（role=3000 <-> menu=2000 perms='system:user:query'）
        jdbc.update("""
                INSERT INTO sys_role_menu (id, tenant_id, role_id, menu_id, create_by, update_by, create_time, update_time, deleted, version)
                VALUES (3002, 1, 3000, 2000, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
                ON DUPLICATE KEY UPDATE menu_id = VALUES(menu_id), deleted = 0
                """);
    }

    /** 硬删测试行（保 id 跨 run 可复用；无 FK、删序无关，§5.1） */
    private void cleanupTestUser() {
        jdbc.update("DELETE FROM sys_role_menu WHERE id = 3002");
        jdbc.update("DELETE FROM sys_user_role WHERE id = 3001");
        jdbc.update("DELETE FROM sys_role WHERE id = 3000");
        jdbc.update("DELETE FROM sys_menu WHERE id = 2000");
        jdbc.update("DELETE FROM sys_token WHERE user_id = 3");
        jdbc.update("DELETE FROM sys_refresh_token WHERE user_id = 3");
        jdbc.update("DELETE FROM sys_user WHERE id = 3");
    }

    @Test
    void captcha_endpoint_returns_id_and_image() {
        ResponseEntity<Map> resp = get("/auth/captcha", null, null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get("captchaId")).asString().isNotBlank();
        assertThat(resp.getBody().get("image")).asString().isNotBlank();
    }

    @Test
    void pms_allow_for_user_with_perm() {
        String token = login("user", "user123", null, null);
        assertThat(token).as("user 登录签发").isNotBlank();
        assertThat(get("/system/user/3", token, null).getStatusCode())
                .as("user 含 system:user:query -> @pms 放行 200").isEqualTo(HttpStatus.OK);
    }

    @Test
    void pms_deny_for_user_without_perm() {
        String token = login("user", "user123", null, null);
        assertThat(get("/system/role/list", token, null).getStatusCode())
                .as("user 缺 system:role:list -> @pms 拒绝 403").isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void pms_super_admin_bypass() {
        String token = login("admin", "admin123", null, null);
        assertThat(get("/system/user/3", token, null).getStatusCode())
                .as("超管短路 -> /system/user/3 200（admin 缺 system:user:query 但 @pms 不读 perms，§6.2）")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void login_fail_upgrades_to_captcha() {
        // (1) 密码错 N 次（threshold=3）-> 累计失败计数
        for (int i = 0; i < 3; i++) {
            assertThat(loginStatus("user", "wrong-password", null, null))
                    .as("第 " + (i + 1) + " 次失败 -> 401").isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        // (2) 正确密码但无 captcha -> 401 + X-Captcha-Required（升级强制）
        ResponseEntity<Map> noCap = postBody("/auth/login",
                new AuthController.LoginRequest(null,"user", "user123", null, null), null, null);
        assertThat(noCap.getStatusCode()).as("升级后无 captcha -> 401").isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(noCap.getHeaders().getFirst(AuthController.CAPTCHA_REQUIRED_HEADER))
                .as("X-Captcha-Required 头置 true").isEqualTo("true");

        // (3) 取 captcha -> 白盒读缓存 code -> 带正确 captcha 登录 -> 200
        ResponseEntity<Map> cap = get("/auth/captcha", null, null);
        String captchaId = (String) cap.getBody().get("captchaId");
        String code = readCaptchaCode(captchaId);
        assertThat(code).as("缓存命中 captcha code").isNotBlank();
        assertThat(loginStatus("user", "user123", captchaId, code))
                .as("带正确 captcha 登录 -> 200").isEqualTo(HttpStatus.OK);
    }

    @Test
    void concurrent_session_limit_kicks_oldest() {
        // limit=2、KICK_OLDEST：连续登录 3 次 -> 第 1 个 token 被踢 -> 401
        String token1 = login("user", "user123", null, null);
        assertThat(get("/auth/userInfo", token1, null).getStatusCode())
                .as("第 1 个 token 有效").isEqualTo(HttpStatus.OK);
        login("user", "user123", null, null);   // token2（未超限）
        login("user", "user123", null, null);   // token3（超限 -> 踢 token1）
        assertThat(get("/auth/userInfo", token1, null).getStatusCode())
                .as("第 3 次登录踢最旧 -> token1 即失效 401（§6.2 KICK_OLDEST）")
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // ---------------- helpers ----------------

    private String login(String username, String password, String captchaId, String captcha) {
        ResponseEntity<Map> resp = postBody("/auth/login",
                new AuthController.LoginRequest(null,username, password, captchaId, captcha), null, null);
        assertThat(resp.getStatusCode())
                .as("login(" + username + ") 期望 200 实得 " + resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (String) resp.getBody().get("accessToken");
    }

    private HttpStatus loginStatus(String username, String password, String captchaId, String captcha) {
        // Spring7 getStatusCode() 返 HttpStatusCode；经 HttpStatus.resolve(int) 归一为 HttpStatus 枚举便于断言
        int code = postBody("/auth/login",
                new AuthController.LoginRequest(null,username, password, captchaId, captcha), null, null)
                .getStatusCode().value();
        return HttpStatus.resolve(code);
    }

    /** 白盒读 auth:captcha 缓存中的 code（测试专用、不 OCR；CaptchaService 存 code=String） */
    private String readCaptchaCode(String captchaId) {
        var cache = cacheManager.getCache(CacheConstants.CAPTCHA);
        if (cache == null) {
            return null;
        }
        var w = cache.get(captchaId);
        return w == null || w.get() == null ? null : (String) w.get();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResponseEntity<Map> get(String path, String bearer, String cookie) {
        try {
            return client.get().uri(path)
                    .headers(h -> applyHeaders(h, bearer, cookie))
                    .retrieve().toEntity(Map.class);
        } catch (RestClientResponseException e) {
            return ResponseEntity.status(e.getStatusCode())
                    .headers(copyHeaders(e))
                    .build();
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResponseEntity<Map> postBody(String path, Object body, String bearer, String cookie) {
        try {
            return client.post().uri(path)
                    .headers(h -> applyHeaders(h, bearer, cookie))
                    .body(body)
                    .retrieve().toEntity(Map.class);
        } catch (RestClientResponseException e) {
            // 保留响应头（X-Captcha-Required 等），不止状态码
            return ResponseEntity.status(e.getStatusCode())
                    .headers(copyHeaders(e))
                    .build();
        }
    }

    private void applyHeaders(HttpHeaders h, String bearer, String cookie) {
        if (bearer != null) {
            h.setBearerAuth(bearer);
        }
        if (cookie != null) {
            h.set(HttpHeaders.COOKIE, AuthController.REFRESH_COOKIE + "=" + cookie);
        }
    }

    private java.util.function.Consumer<HttpHeaders> copyHeaders(RestClientResponseException e) {
        return h -> {
            HttpHeaders rh = e.getResponseHeaders();
            if (rh != null) {
                h.putAll(rh);
            }
        };
    }
}
