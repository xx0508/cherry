package com.cherry.crypto;

import com.cherry.framework.web.crypto.CryptoHeaders;
import com.cherry.framework.web.crypto.CryptoService;
import com.cherry.system.controller.AuthController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P9 §7 业务报文加密全链路检查点测试。
 *
 * <p>断言（加密启用 cherry.crypto.enabled=true，动态注入临时 RSA 密钥对）：
 * <ul>
 *   <li>加密登录：POST /auth/login 加密请求体 -> 200 + 加密响应体 -> 解密得 accessToken（§7）。</li>
 *   <li>加密 GET：/system/user/2（超管 token + X-Crypto-Key）-> 200 + 加密响应 -> 解密得 Result{code:200}。</li>
 *   <li>排除路径：GET /auth/captcha（图片，§7 排除）-> 200 明文（无 X-Crypto-Iv）。</li>
 *   <li>安全过滤链 401：/system/** 无 token -> 401 明文 ProblemDetail（security 短路、不经加密 filter，§7）。</li>
 * </ul>
 * dev profile + 真实 MySQL + 动态 RSA 密钥对（{@link TestConfiguration} 范围、不入库）。
 *
 * <p>运行：
 * <pre>{@code
 * DB_PASSWORD=123456 mvn -f cherry-server/cherry-admin/pom.xml test \
 *   -Dtest=CherryCryptoFlowTest -DargLine='-Dcherry.test.realmysql=true' -Djacoco.skip=true
 * }</pre>
 * 无 {@code cherry.test.realmysql=true} 自动 skip。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryCryptoFlowTest {

    @LocalServerPort
    int port;

    @Autowired
    CryptoService cryptoService;

    @Autowired
    com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    private static KeyPair rsaKeyPair;

    @DynamicPropertySource
    static void enableCrypto(DynamicPropertyRegistry registry) throws Exception {
        // 动态生成临时 RSA 密钥对（不入库、仅本测试上下文）；公钥模拟前端内嵌、私钥后端解包。
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        rsaKeyPair = gen.generateKeyPair();
        registry.add("cherry.crypto.enabled", () -> "true");
        registry.add("cherry.crypto.mode", () -> "RSA");
        registry.add("cherry.crypto.rsa-public-key",
                () -> Base64.getEncoder().encodeToString(rsaKeyPair.getPublic().getEncoded()));
        registry.add("cherry.crypto.rsa-private-key",
                () -> Base64.getEncoder().encodeToString(rsaKeyPair.getPrivate().getEncoded()));
    }

    private final HttpClient http = HttpClient.newHttpClient();

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    @Test
    void encryptedLogin_decryptsResponse_200() throws Exception {
        byte[] loginJson = objectMapper.writeValueAsBytes(
                new AuthController.LoginRequest(null, "admin", "admin123", null, null));

        CryptoResp resp = encryptedPost("/auth/login", loginJson, null);

        assertThat(resp.statusCode()).as("加密登录 -> 200").isEqualTo(200);
        assertThat(resp.ivHeader()).as("登录响应加密（X-Crypto-Iv 头在）").isPresent();

        String decrypted = resp.decryptBody(cryptoService);
        assertThat(decrypted).as("解密得非空 JSON").isNotBlank();
        @SuppressWarnings("unchecked")
        Map<String, Object> body = objectMapper.readValue(decrypted, Map.class);
        assertThat(body.get("accessToken")).asString().as("解密响应含 accessToken").isNotBlank();
    }

    @Test
    void encryptedGet_systemResource_decrypts_200() throws Exception {
        String token = loginEncrypted("admin", "admin123");

        CryptoResp resp = encryptedGet("/system/user/2", token);

        assertThat(resp.statusCode()).as("加密 GET /system/user/2 -> 200").isEqualTo(200);
        assertThat(resp.ivHeader()).as("系统响应加密").isPresent();

        String decrypted = resp.decryptBody(cryptoService);
        @SuppressWarnings("unchecked")
        Map<String, Object> body = objectMapper.readValue(decrypted, Map.class);
        assertThat(body.get("code")).as("解密响应为 Result{code:200}").isEqualTo(200);
    }

    @Test
    void captcha_endpoint_notEncrypted_plaintext() throws Exception {
        HttpResponse<byte[]> resp = plainGet("/auth/captcha");

        assertThat(resp.statusCode()).as("captcha -> 200").isEqualTo(200);
        assertThat(resp.headers().firstValue(CryptoHeaders.X_CRYPTO_IV).orElse(null))
                .as("captcha 排除加密（无 X-Crypto-Iv，§7）").isNull();
        String body = new String(resp.body(), StandardCharsets.UTF_8);
        assertThat(body).as("明文 JSON 含 captchaId").contains("captchaId");
    }

    @Test
    void unauthenticatedSystemCall_401_plaintext() throws Exception {
        // /system/** 无 token -> security 401 短路（不经加密 filter，§7）-> 明文 ProblemDetail
        CryptoResp resp = encryptedGet("/system/user/2", null);

        assertThat(resp.statusCode()).as("无 token -> 401").isEqualTo(401);
        assertThat(resp.ivHeader()).as("security 401 不经加密（无 X-Crypto-Iv，§7）").isEmpty();
    }

    // ---------------- helpers ----------------

    /** 加密登录（POST 加密体）-> 解密响应 -> accessToken。 */
    private String loginEncrypted(String username, String password) throws Exception {
        byte[] loginJson = objectMapper.writeValueAsBytes(
                new AuthController.LoginRequest(null, username, password, null, null));
        CryptoResp resp = encryptedPost("/auth/login", loginJson, null);
        assertThat(resp.statusCode()).as("登录 200 实得 " + resp.statusCode()).isEqualTo(200);
        @SuppressWarnings("unchecked")
        Map<String, Object> body = objectMapper.readValue(resp.decryptBody(cryptoService), Map.class);
        return (String) body.get("accessToken");
    }

    /** 加密 POST：随机 AES 密钥 + RSA 包裹置 X-Crypto-Key、iv 置 X-Crypto-Iv、body AES-GCM 加密。 */
    private CryptoResp encryptedPost(String path, byte[] plaintextBody, String bearer) throws Exception {
        byte[] aesKey = cryptoService.randomAesKey();
        byte[] reqIv = cryptoService.randomIv();
        byte[] ciphertext = cryptoService.encryptAesGcm(aesKey, reqIv, plaintextBody);
        String xCryptoKey = Base64.getEncoder().encodeToString(cryptoService.wrapAesKey(aesKey));
        String xCryptoIv = Base64.getEncoder().encodeToString(reqIv);

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                .header("Content-Type", "application/json")
                .header(CryptoHeaders.X_CRYPTO_KEY, xCryptoKey)
                .header(CryptoHeaders.X_CRYPTO_IV, xCryptoIv)
                .POST(HttpRequest.BodyPublishers.ofByteArray(ciphertext));
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        HttpResponse<byte[]> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        return new CryptoResp(aesKey, resp);
    }

    /** 加密 GET：无请求体故无 X-Crypto-Iv，仅 X-Crypto-Key（响应加密用）。 */
    private CryptoResp encryptedGet(String path, String bearer) throws Exception {
        byte[] aesKey = cryptoService.randomAesKey();
        String xCryptoKey = Base64.getEncoder().encodeToString(cryptoService.wrapAesKey(aesKey));

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl() + path))
                .header(CryptoHeaders.X_CRYPTO_KEY, xCryptoKey)
                .GET();
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        HttpResponse<byte[]> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        return new CryptoResp(aesKey, resp);
    }

    /** 明文 GET（排除路径 / 鉴权链 401 验证）。 */
    private HttpResponse<byte[]> plainGet(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(baseUrl() + path)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }

    /** 加密往返结果（持 AES 密钥 + 原始响应；解密时按 X-Crypto-Iv 头判密文/明文）。 */
    private record CryptoResp(byte[] aesKey, HttpResponse<byte[]> resp) {

        int statusCode() {
            return resp.statusCode();
        }

        java.util.Optional<String> ivHeader() {
            return resp.headers().firstValue(CryptoHeaders.X_CRYPTO_IV);
        }

        /** 解密响应体：X-Crypto-Iv 在 -> AES-GCM 解密；缺 -> 明文（security 401/403 旁路）。 */
        String decryptBody(CryptoService cs) {
            byte[] raw = resp.body();
            if (raw == null || raw.length == 0) {
                return "";
            }
            String iv = ivHeader().orElse(null);
            if (iv == null) {
                return new String(raw, StandardCharsets.UTF_8);
            }
            byte[] plain = cs.decryptAesGcm(aesKey, Base64.getDecoder().decode(iv), raw);
            return new String(plain, StandardCharsets.UTF_8);
        }
    }
}
