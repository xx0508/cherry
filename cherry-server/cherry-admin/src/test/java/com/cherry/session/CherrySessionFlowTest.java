package com.cherry.session;

import com.cherry.framework.api.UserSessionPort;
import com.cherry.system.controller.AuthController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P2a 检查点测试（§13 P2 检查点）：token 机制全链路走通。
 *
 * <p>断言：登录签发 -> 受保护接口 200 -> 无 token 401 -> 失效 token 401 -> 刷新（旧 access 即失效）->
 * 登出 -> 踢人即失效。dev profile + 真实 MySQL（V1+V2 Flyway）+ caffeine 缓存。
 *
 * <p>运行：
 * <pre>{@code
 * DB_PASSWORD=123456 mvn -f cherry-server/cherry-admin/pom.xml test \
 *   -Dtest=CherrySessionFlowTest -DargLine='-Dcherry.test.realmysql=true' -Djacoco.skip=true
 * }</pre>
 * 无 {@code cherry.test.realmysql=true} 自动 skip（不阻断常规 build）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherrySessionFlowTest {

    @LocalServerPort
    int port;

    @Autowired
    UserSessionPort userSessionPort;

    @Autowired
    JdbcTemplate jdbcTemplate;

    private RestClient client;

    @BeforeEach
    void setUp() {
        client = RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void token_lifecycle_checkpoint() {
        // (1) 登录签发：access 入 body、refresh 入 httpOnly cookie
        ResponseEntity<Map> login = postBody("/auth/login",
                new AuthController.LoginRequest(null, "admin", "admin123", null, null), null, null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String accessToken = (String) login.getBody().get("accessToken");
        assertThat(accessToken).as("access token 签发").isNotBlank();
        String refreshCookie = extractRefreshCookie(login);
        assertThat(refreshCookie).as("refresh cookie 下发").isNotBlank();

        // (2) 受保护接口 200（Bearer 命中 auth:token 缓存 -> SecurityContext 建立）
        ResponseEntity<Map> me = get("/auth/userInfo", accessToken, null);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        long adminId = ((Number) me.getBody().get("userId")).longValue();
        assertThat(adminId).isEqualTo(2L);
        assertThat(me.getBody().get("username")).isEqualTo("admin");

        // (3) 无 token -> 401（内网链 authenticated 缺认证 -> entry point）
        assertThat(get("/auth/userInfo", null, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // (4) 无效 token -> 401（validateToken -> DB 未找到 -> Invalid(NOT_FOUND) -> 不建 SecurityContext）
        assertThat(get("/auth/userInfo", "garbage-token", null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        // (5) 刷新：refresh cookie -> 新 access 对；旧 access 撤销 + 旧 refresh CAS 置 used=1
        ResponseEntity<Map> refresh = postNoBody("/auth/refresh", null, refreshCookie);
        assertThat(refresh.getStatusCode()).isEqualTo(HttpStatus.OK);
        String newAccessToken = (String) refresh.getBody().get("accessToken");
        assertThat(newAccessToken).as("刷新签发新 access").isNotEqualTo(accessToken);
        assertThat(extractRefreshCookie(refresh)).as("刷新滚动新 refresh cookie").isNotEqualTo(refreshCookie);

        // (6) 旧 access 已撤销 -> 401（refresh 撤销 old token + 驱逐缓存 -> miss -> DB revoked=1）
        assertThat(get("/auth/userInfo", accessToken, null).getStatusCode())
                .as("旧 access 刷新后即失效（§4.2 仅本设备）").isEqualTo(HttpStatus.UNAUTHORIZED);

        // (7) 新 access 200
        assertThat(get("/auth/userInfo", newAccessToken, null).getStatusCode()).isEqualTo(HttpStatus.OK);

        // (8) 登出
        assertThat(postNoBody("/auth/logout", newAccessToken, null).getStatusCode()).isEqualTo(HttpStatus.OK);

        // (9) 登出后 -> 401（logout 撤销 token + 驱逐缓存 -> miss -> DB revoked=1）
        assertThat(get("/auth/userInfo", newAccessToken, null).getStatusCode())
                .as("登出后 token 即失效").isEqualTo(HttpStatus.UNAUTHORIZED);

        // (10) 踢人即失效：重新登录 -> 自踢 -> token 立即 401（DB revoke all + 驱逐枚举）
        ResponseEntity<Map> login2 = postBody("/auth/login",
                new AuthController.LoginRequest(null, "admin", "admin123", null, null), null, null);
        String kickedToken = (String) login2.getBody().get("accessToken");
        assertThat(get("/auth/userInfo", kickedToken, null).getStatusCode())
                .as("踢前 token 有效").isEqualTo(HttpStatus.OK);
        userSessionPort.kickUser(adminId);   // 全设备踢（§4.2 唯一 kick 入口；P3a 不经 HTTP /auth/kick）
        assertThat(get("/auth/userInfo", kickedToken, null).getStatusCode())
                .as("踢人后 token 即失效（§4.2 全踢）").isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    /** §11 #4 refresh 时序不变量：refresh 自然过期（expires_at<now）先于 CAS 触发 EXPIRED 分支 ->
     *  401 且**不踢人**（access 仍有效）。区别于 REPLAYED（CAS 失配）才全踢（§4.2/§6.3）。 */
    @Test
    void refresh_expired_before_cas_returns_401_without_kicking_access() {
        // (1) 登录签发
        ResponseEntity<Map> login = postBody("/auth/login",
                new AuthController.LoginRequest(null, "admin", "admin123", null, null), null, null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String accessToken = (String) login.getBody().get("accessToken");
        String refreshCookie = extractRefreshCookie(login);
        assertThat(accessToken).as("access token 签发").isNotBlank();
        assertThat(refreshCookie).as("refresh cookie 下发").isNotBlank();

        // access 前置有效 + 取 adminId（清理用）
        ResponseEntity<Map> me = get("/auth/userInfo", accessToken, null);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        long adminId = ((Number) me.getBody().get("userId")).longValue();

        try {
            // (2) 篡改 refresh 过期时间为 epoch（1970，无时区歧义地「已过期」），模拟 refresh 自然过期
            jdbcTemplate.update("UPDATE sys_refresh_token SET expires_at = ? WHERE refresh_id = ?",
                    Timestamp.from(Instant.EPOCH), refreshCookie);

            // (3) refresh -> 401：expires_at<now 先于 CAS 触发 EXPIRED 分支（§4.2 no-kick）
            assertThat(postNoBody("/auth/refresh", null, refreshCookie).getStatusCode())
                    .as("refresh 过期 -> EXPIRED 401（§4.2 不踢人分支）")
                    .isEqualTo(HttpStatus.UNAUTHORIZED);

            // (4) access 仍 200：EXPIRED 不踢人、不撤销 access（§4.2 时序不变量：仅 REPLAYED 才全踢）
            assertThat(get("/auth/userInfo", accessToken, null).getStatusCode())
                    .as("refresh EXPIRED 不踢人 -> access 仍有效（§4.2 no-kick）")
                    .isEqualTo(HttpStatus.OK);
        } finally {
            // 清理：踢掉本测试遗留的 admin 会话，避免污染同 context 其他测试的会话状态
            userSessionPort.kickUser(adminId);
        }
    }

    // ---------------- helpers ----------------

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResponseEntity<Map> get(String path, String bearer, String cookie) {
        try {
            return client.get().uri(path)
                    .headers(h -> applyHeaders(h, bearer, cookie))
                    .retrieve().toEntity(Map.class);
        } catch (RestClientResponseException e) {
            return ResponseEntity.status(e.getStatusCode()).build();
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
            return ResponseEntity.status(e.getStatusCode()).build();
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ResponseEntity<Map> postNoBody(String path, String bearer, String cookie) {
        try {
            return client.post().uri(path)
                    .headers(h -> applyHeaders(h, bearer, cookie))
                    .retrieve().toEntity(Map.class);
        } catch (RestClientResponseException e) {
            return ResponseEntity.status(e.getStatusCode()).build();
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

    private String extractRefreshCookie(ResponseEntity<?> resp) {
        List<String> setCookies = resp.getHeaders().get(HttpHeaders.SET_COOKIE);
        if (setCookies == null) {
            return null;
        }
        String prefix = AuthController.REFRESH_COOKIE + "=";
        for (String c : setCookies) {
            if (c.startsWith(prefix)) {
                return c.substring(prefix.length()).split(";")[0];
            }
        }
        return null;
    }
}
