package com.cherry.session;

import com.cherry.framework.api.UserSessionPort;
import com.cherry.system.controller.AuthController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P2b-2 redis 模式检查点测试（§13 P2 检查点）：L2 token 缓存 + 反向索引踢人 + 分布式限流 429 + 序列化 round-trip。
 *
 * <p>断言：
 * <ul>
 *   <li>登录 -> token 写入 redis L2（{@code cherry:auth:token::{tokenId}}）+ 反向索引 SET 含 tokenId。</li>
 *   <li>validateToken 经 L2 反序列化回 LoginUser（字段全保留：userId/username 等 round-trip，§4.2）。</li>
 *   <li>踢人 -> 反向索引移除 tokenId + token 即失效 401（枚举 revoke + L2 unlink）。</li>
 *   <li>per-IP 限流：非 loopback XFF 超 captcha 桶容量（test 调 capacity=2）-> 429；loopback 豁免不限流。</li>
 * </ul>
 * dev profile + 真实 MySQL（V1+V2 Flyway）+ 真实 Redis（192.168.100.109:6379，与 MySQL 同机）+ spring.cache.type=redis。
 *
 * <p>运行（密码仅经 env 提供，绝不入码）：
 * <pre>{@code
 * DB_USERNAME=root DB_PASSWORD=$DB_PASSWORD REDIS_PASSWORD=$REDIS_PASSWORD \
 *   mvn -f cherry-server/cherry-admin/pom.xml test \
 *   -Dtest=CherryRedisSessionFlowTest -DargLine='-Dcherry.test.realmysql=true -Djacoco.skip=true' \
 *   -Dsurefire.failIfNoSpecifiedTests=false
 * }</pre>
 * 无 {@code cherry.test.realmysql=true} 自动 skip（不阻断常规 build）。需真实 redis 可达（与 MySQL 同机 192.168.100.109:6379，需鉴权）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.cache.type=redis",
                "cherry.security.rate-limit.captcha.capacity=2",
                "cherry.security.rate-limit.captcha.refill-tokens=2"
        })
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryRedisSessionFlowTest {

    private static final long ADMIN_ID = 2L;
    private static final String L2_KEY_PREFIX = "cherry:auth:token::";
    private static final String REVERSE_INDEX_KEY = "cherry:auth:user_tokens:" + ADMIN_ID;

    @LocalServerPort
    int port;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    UserSessionPort userSessionPort;

    private RestClient client;

    @BeforeEach
    void setUp() {
        client = RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    /** 隔离：踢 admin 全量会话（清 token L2 + 反向索引）+ 清限流桶（避跨测试/跨运行污染） */
    @AfterEach
    void cleanup() {
        userSessionPort.kickUser(ADMIN_ID);
        Set<String> rateLimitKeys = redis.keys("cherry:ratelimit:*");
        if (rateLimitKeys != null && !rateLimitKeys.isEmpty()) {
            redis.delete(rateLimitKeys);
        }
    }

    @Test
    void login_caches_token_in_redis_l2_and_roundtrips() {
        ResponseEntity<Map> login = postBody("/auth/login",
                new AuthController.LoginRequest(null, "admin", "admin123", null, null), null, null);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String tokenId = (String) login.getBody().get("accessToken");
        assertThat(tokenId).as("access token 签发").isNotBlank();

        // L2 key 存在（CompositeTokenCache.put 写入 redis）
        assertThat(redis.hasKey(L2_KEY_PREFIX + tokenId))
                .as("token 写入 redis L2（cherry:auth:token::）").isTrue();

        // 反向索引 SET 含 tokenId（RedisTokenReverseIndex SADD）
        assertThat(redis.opsForSet().isMember(REVERSE_INDEX_KEY, tokenId))
                .as("反向索引 SET 含 tokenId（cherry:auth:user_tokens:）").isTrue();

        // validateToken 经 L2 反序列化回 LoginUser -> /auth/userInfo 返完整字段（序列化 round-trip）
        ResponseEntity<Map> me = get("/auth/userInfo", tokenId, null);
        assertThat(me.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) me.getBody().get("userId")).longValue())
                .as("LoginUser.userId 经 redis 序列化 round-trip 保留").isEqualTo(ADMIN_ID);
        assertThat(me.getBody().get("username"))
                .as("LoginUser.username 经 redis 序列化 round-trip 保留").isEqualTo("admin");
    }

    @Test
    void kick_user_removes_reverse_index_and_revokes_token() {
        ResponseEntity<Map> login = postBody("/auth/login",
                new AuthController.LoginRequest(null, "admin", "admin123", null, null), null, null);
        String tokenId = (String) login.getBody().get("accessToken");
        assertThat(redis.opsForSet().isMember(REVERSE_INDEX_KEY, tokenId))
                .as("踢前反向索引含 tokenId").isTrue();
        assertThat(get("/auth/userInfo", tokenId, null).getStatusCode())
                .as("踢前 token 有效").isEqualTo(HttpStatus.OK);

        // 踢人
        userSessionPort.kickUser(ADMIN_ID);   // 全设备踢（§4.2 唯一 kick 入口；P3a 不经 HTTP /auth/kick）

        // 反向索引移除 tokenId + token 即失效（枚举 revoke + L2 unlink -> miss -> DB revoked=1 -> Invalid）
        assertThat(redis.opsForSet().isMember(REVERSE_INDEX_KEY, tokenId))
                .as("踢后反向索引移除 tokenId").isFalse();
        assertThat(get("/auth/userInfo", tokenId, null).getStatusCode())
                .as("踢后 token 即失效 401").isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void rate_limit_returns_429_for_non_loopback_ip() {
        // 非 loopback XFF：capacity=2 -> 前 2 放行 200、第 3 -> 429（per-IP 限流）
        String xff = "203.0.113.42";
        assertThat(getCaptchaStatus(xff)).as("第 1 次桶内放行").isEqualTo(HttpStatus.OK);
        assertThat(getCaptchaStatus(xff)).as("第 2 次桶内放行").isEqualTo(HttpStatus.OK);
        assertThat(getCaptchaStatus(xff)).as("超桶容量 -> 429（per-IP 限流）")
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void loopback_is_exempt_from_rate_limit() {
        // loopback（无 XFF）：capacity=2 下连发 3 次皆 200（豁免、不消耗令牌）
        for (int i = 0; i < 3; i++) {
            assertThat(getCaptchaStatus(null))
                    .as("loopback 第 " + (i + 1) + " 次不限流（豁免）").isEqualTo(HttpStatus.OK);
        }
    }

    // ---------------- helpers ----------------

    private HttpStatus getCaptchaStatus(String xff) {
        try {
            client.get().uri("/auth/captcha")
                    .headers(h -> { if (xff != null) h.set("X-Forwarded-For", xff); })
                    .retrieve().toEntity(Map.class);
            return HttpStatus.OK;
        } catch (RestClientResponseException e) {
            return HttpStatus.resolve(e.getStatusCode().value());
        }
    }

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
}
