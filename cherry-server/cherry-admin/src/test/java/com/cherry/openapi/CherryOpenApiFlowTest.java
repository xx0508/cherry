package com.cherry.openapi;

import com.cherry.common.constant.CacheConstants;
import com.cherry.common.constant.OpenApiConstants;
import com.cherry.framework.openapi.util.OpenApiSignatures;
import com.cherry.system.openapi.AppSecretCryptoService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P5 检查点测试（§13 P5 检查点）：外部带 Key 调通 + 限流 + 防重放。
 *
 * <p>断言（/openapi SecurityFilterChain 全链路）：
 * <ul>
 *   <li>合法签名请求 -> 200（AppAuthFilter[HMAC+timestamp+nonce] -> OpenApiAuthorizationManager[sys_app_api] -> 限流 -> controller）。</li>
 *   <li>重放 nonce -> 401（Cache.putIfAbsent 命中，§6.4）。</li>
 *   <li>坏签名 -> 401（HMAC 失配、常量时间比对，§6.4；坏签名不消费 nonce 允许重签重试）。</li>
 *   <li>缺鉴权头 -> 401。</li>
 *   <li>未授权接口 -> 403（sys_app_api 矩阵未命中，OpenApiAuthorizationManager，§6.4）。</li>
 *   <li>超 QPS 配额 -> 429（per-app 令牌桶，§6.4/§10.4）。</li>
 *   <li>幂等键重复 -> 409（IdempotentAspect putIfAbsent，§10.3）。</li>
 * </ul>
 * dev profile + 真实 MySQL（V1~V4 Flyway）+ caffeine 缓存。app 经 {@link AppSecretCryptoService}
 * AES-GCM 加密 app_secret 入库；sys_api 由启动扫描器（{@code OpenApiScanRunner}）注册。
 *
 * <p>运行：
 * <pre>{@code
 * DB_PASSWORD=123456 mvn -f cherry-server/cherry-admin/pom.xml test \
 *   -Dtest=CherryOpenApiFlowTest -DargLine='-Dcherry.test.realmysql=true' -Djacoco.skip=true
 * }</pre>
 * 无 {@code cherry.test.realmysql=true} 自动 skip（不阻断常规 build）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryOpenApiFlowTest {

    private static final String APP_KEY = "p5_test_app";
    private static final String APP_SECRET_PLAIN = "p5-test-secret-plaintext";
    private static final String APP2_KEY = "p5_test_app_rl";
    private static final String APP2_SECRET_PLAIN = "p5-test-rl-secret";
    private static final long APP_ID = 900_001L;
    private static final long APP2_ID = 900_002L;
    private static final String PING_PATH = "/openapi/v1/ping";
    private static final String ECHO_PATH = "/openapi/v1/echo";
    private static final String DEPRECATED_PING_PATH = "/openapi/v1/deprecated-ping";
    private static final String SUNSET_VALUE = "Sat, 31 Dec 2026 23:59:59 GMT";

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppSecretCryptoService crypto;

    @Autowired
    CacheManager cacheManager;

    private RestClient client;

    @BeforeEach
    void setUp() {
        client = RestClient.builder().baseUrl("http://localhost:" + port).build();
        cleanup();
        clearCaches();
        // sys_api 由启动扫描器注册（@OpenApi -> upsertApi）；断言其已落地（验证扫描器 + 取 api_id 建授权矩阵）
        long pingApiId = apiIdOf(PING_PATH, "GET");
        // app1：授权 ping（rateQps 大、不影响常规断言）
        insertApp(APP_ID, APP_KEY, crypto.encrypt(APP_SECRET_PLAIN, 1), 100, 1_000_000L);
        authorize(APP_ID, pingApiId);
        // app2：rateQps=1 专供限流断言（独立桶、不污染 app1 用例）
        insertApp(APP2_ID, APP2_KEY, crypto.encrypt(APP2_SECRET_PLAIN, 1), 1, 1_000_000L);
        authorize(APP2_ID, pingApiId);
    }

    @AfterEach
    void tearDown() {
        cleanup();
        clearCaches();
    }

    @Test
    void valid_signed_ping_200() {
        ResponseEntity<Map> resp = signedGet(PING_PATH, APP_KEY, APP_SECRET_PLAIN, nonce());
        assertThat(resp.getStatusCode()).as("合法签名 -> 200").isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).as("pong 回显").isNotNull();
        assertThat(resp.getBody().get("msg")).isEqualTo("pong");
    }

    @Test
    void replay_nonce_401() {
        String n = nonce();
        // 首次 -> 200（消费 nonce）
        assertThat(signedGet(PING_PATH, APP_KEY, APP_SECRET_PLAIN, n).getStatusCode())
                .as("首次合法请求 200").isEqualTo(HttpStatus.OK);
        // 重放同 nonce（新鲜 ts + 重算签名）-> 401 重放（putIfAbsent 命中）
        assertThat(signedGet(PING_PATH, APP_KEY, APP_SECRET_PLAIN, n).getStatusCode())
                .as("重放 nonce -> 401").isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void bad_signature_401() {
        // 合法头但签名失配 -> 401（HMAC 常量时间比对，§6.4；坏签名不消费 nonce 允许重签重试）
        Map<String, String> headers = authHeaders(APP_KEY, ts(), nonce(), "deadbeef".repeat(8));
        assertThat(exchange("GET", PING_PATH, null, headers).getStatusCode())
                .as("坏签名 -> 401").isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void missing_auth_headers_401() {
        // 缺鉴权头 -> 401（不经 HMAC/nonce 即拒）
        assertThat(exchange("GET", PING_PATH, null, new LinkedHashMap<>()).getStatusCode())
                .as("缺鉴权头 -> 401").isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void unauthorized_api_403() {
        // app1 仅授权 ping；调 echo（sys_api 已注册但 sys_app_api 未授权）-> 鉴权过、授权拒 -> 403
        ResponseEntity<Map> resp = signedPost(ECHO_PATH, APP_KEY, APP_SECRET_PLAIN, nonce(),
                null, "{\"msg\":\"hi\"}");
        assertThat(resp.getStatusCode()).as("未授权接口 -> 403").isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void rate_limit_429() {
        // app2 rateQps=1（桶容量 1、1/s 间隔补充）：连发突发 -> 仅首请求得令牌（200）、余 -> 429。
        // 断言「至少一个 200 + 至少一个 429」：200 证 app2 鉴权/授权均通（429 源自限流非鉴权）、429 证限流生效。
        // 用 int 比对（Boot 4 getStatusCode() 返 HttpStatusCode，跨类型 equals 不可靠）。
        List<Integer> codes = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            codes.add(signedGet(PING_PATH, APP2_KEY, APP2_SECRET_PLAIN, nonce()).getStatusCode().value());
        }
        assertThat(codes).as("突发中至少一个 200（app2 否则有效）").contains(200);
        assertThat(codes).as("超 QPS 配额 -> 至少一个 429").contains(429);
    }

    @Test
    void idempotency_duplicate_409() {
        // 先授权 app1 -> echo（仅本用例需要 echo 授权以触达幂等切面）
        long echoApiId = apiIdOf(ECHO_PATH, "POST");
        authorize(APP_ID, echoApiId);
        String idemKey = UUID.randomUUID().toString();
        String body = "{\"msg\":\"hello\"}";
        // 首次 -> 200（putIfAbsent 置 marker）
        ResponseEntity<Map> first = signedPost(ECHO_PATH, APP_KEY, APP_SECRET_PLAIN, nonce(), idemKey, body);
        assertThat(first.getStatusCode()).as("首次幂等请求 200").isEqualTo(HttpStatus.OK);
        // 同 Idempotency-Key 重发（新 nonce/ts）-> 409 重复提交
        ResponseEntity<Map> second = signedPost(ECHO_PATH, APP_KEY, APP_SECRET_PLAIN, nonce(), idemKey, body);
        assertThat(second.getStatusCode()).as("幂等键重复 -> 409").isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void deprecated_api_emits_headers() {
        // 授权 app1 -> deprecated-ping（废弃接口仍可调通，授权矩阵为准；§6.4 Deprecation/Sunset 头标注）
        long depApiId = apiIdOf(DEPRECATED_PING_PATH, "GET");
        authorize(APP_ID, depApiId);
        ResponseEntity<Map> resp = signedGet(DEPRECATED_PING_PATH, APP_KEY, APP_SECRET_PLAIN, nonce());
        assertThat(resp.getStatusCode()).as("已授权废弃接口仍可调通 -> 200").isEqualTo(HttpStatus.OK);
        assertThat(resp.getHeaders().getFirst("Deprecation"))
                .as("Deprecation 头标注废弃").isEqualTo("true");
        assertThat(resp.getHeaders().getFirst("Sunset"))
                .as("Sunset 头给迁移窗口").isEqualTo(SUNSET_VALUE);
    }

    // ---------------- helpers ----------------

    /** 签名 GET（空 body，bodyHash=空串 SHA-256，sortedQuery 空）。 */
    private ResponseEntity<Map> signedGet(String path, String appKey, String appSecret, String nonce) {
        String timestamp = ts();
        String bodyHash = OpenApiSignatures.sha256Hex(new byte[0]);
        String sigString = OpenApiSignatures.buildSignatureString("GET", path, timestamp, nonce, bodyHash, "");
        String signature = OpenApiSignatures.hmacSha256Hex(appSecret, sigString);
        return exchange("GET", path, null, authHeaders(appKey, timestamp, nonce, signature));
    }

    /** 签名 POST（bodyHash=body 字节 SHA-256；可选 Idempotency-Key）。 */
    private ResponseEntity<Map> signedPost(String path, String appKey, String appSecret, String nonce,
                                           String idempotencyKey, String body) {
        String timestamp = ts();
        String bodyHash = OpenApiSignatures.sha256Hex(body.getBytes(StandardCharsets.UTF_8));
        String sigString = OpenApiSignatures.buildSignatureString("POST", path, timestamp, nonce, bodyHash, "");
        String signature = OpenApiSignatures.hmacSha256Hex(appSecret, sigString);
        Map<String, String> headers = authHeaders(appKey, timestamp, nonce, signature);
        if (idempotencyKey != null) {
            headers.put(OpenApiConstants.HEADER_IDEMPOTENCY_KEY, idempotencyKey);
        }
        return exchange("POST", path, body, headers);
    }

    /** 4 个鉴权头（app-key/timestamp/nonce/signature）收集。 */
    private static Map<String, String> authHeaders(String appKey, String timestamp, String nonce, String signature) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put(OpenApiConstants.HEADER_APP_KEY, appKey);
        h.put(OpenApiConstants.HEADER_TIMESTAMP, timestamp);
        h.put(OpenApiConstants.HEADER_NONCE, nonce);
        h.put(OpenApiConstants.HEADER_SIGNATURE, signature);
        return h;
    }

    /** 发请求并捕 4xx/5xx（RestClient 默认抛）-> 转 ResponseEntity.status，便于断言码。 */
    @SuppressWarnings("rawtypes")
    private ResponseEntity<Map> exchange(String method, String path, String body, Map<String, String> headers) {
        try {
            RestClient.RequestHeadersSpec<?> spec = "GET".equals(method)
                    ? client.get().uri(path)
                    : client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body);
            for (Map.Entry<String, String> e : headers.entrySet()) {
                spec = spec.header(e.getKey(), e.getValue());
            }
            return spec.retrieve().toEntity(Map.class);
        } catch (RestClientResponseException e) {
            return ResponseEntity.status(e.getStatusCode()).build();
        }
    }

    private static String ts() {
        return String.valueOf(Instant.now().getEpochSecond());
    }

    private static String nonce() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /** 查 sys_api 行 id（扫描器注册）；断言存在（验证扫描器）。 */
    private long apiIdOf(String path, String method) {
        Long id = jdbc.query(
                "SELECT id FROM sys_api WHERE path = ? AND method = ? AND api_version = 'v1' AND deleted = 0",
                (rs, i) -> rs.getLong("id"), path, method).stream().findFirst().orElse(null);
        assertThat(id).as("sys_api 行存在（启动扫描器应已注册 %s %s）", method, path).isNotNull();
        return id;
    }

    /** 插入测试 app（app_secret 经 AES-GCM 加密；raw JDBC 显式置 tenant_id/审计，绕 Flex 上下文）。 */
    private void insertApp(long id, String appKey, String ciphertext, int rateQps, long rateDay) {
        jdbc.update("""
                INSERT INTO sys_app(id,tenant_id,app_name,app_key,app_secret,app_secret_key_version,
                status,rate_qps,rate_day,create_by,create_time,update_by,update_time,deleted,version)
                VALUES(?,1,?,?,?,1,0,?,?,1,UTC_TIMESTAMP(6),1,UTC_TIMESTAMP(6),0,0)
                """, id, appKey, appKey, ciphertext, rateQps, rateDay);
    }

    /** 授权 app -> api（per-tenant 矩阵；raw JDBC 显式置 tenant_id=1）。 */
    private void authorize(long appId, long apiId) {
        jdbc.update("""
                INSERT INTO sys_app_api(id,tenant_id,app_id,api_id,create_by,create_time,update_by,update_time,deleted,version)
                VALUES(?,1,?,?,1,UTC_TIMESTAMP(6),1,UTC_TIMESTAMP(6),0,0)
                """, nextAppApiId(), appId, apiId);
    }

    private static long appApiSeq = 910_000L;

    // static synchronized：保护 static 字段 appApiSeq 用类锁而非实例锁（SpotBugs SSD_DO_NOT_USE_INSTANCE_LOCK_ON_SHARED_STATIC_DATA）
    private static synchronized long nextAppApiId() {
        return ++appApiSeq;
    }

    private void clearCaches() {
        // 重置 per-app 凭证缓存（app 每用例重建、密文随机化 nonce）+ nonce/幂等缓存（跨用例隔离）
        evict(CacheConstants.OPENAPI_CREDENTIAL);
        evict(CacheConstants.NONCE);
        evict(CacheConstants.IDEMPOTENT);
    }

    private void evict(String cacheName) {
        Cache cache = cacheManager.getCache(cacheName);
        if (cache != null) {
            cache.clear();
        }
    }

    private void cleanup() {
        // 测试 app 硬删（app_key 全局唯一、按 key 清；sys_app_api 按 app_id 清）
        jdbc.update("DELETE FROM sys_app_api WHERE app_id IN (?, ?)", APP_ID, APP2_ID);
        jdbc.update("DELETE FROM sys_app WHERE app_key IN (?, ?)", APP_KEY, APP2_KEY);
    }
}
