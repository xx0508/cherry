package com.cherry.framework.web.crypto;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link CryptoService} 单元测试（P9 §7）。CI-tier：纯 JDK、不启 Spring 上下文、不依赖 MySQL。
 *
 * <p>断言：
 * <ul>
 *   <li>AES-GCM 加解密往返（tag 完整性）。</li>
 *   <li>RSA-OAEP 包裹/解包往返（前端用公钥包裹 AES 密钥、后端私钥解包，§7 互操作）。</li>
 *   <li>端到端：RSA 包裹 AES 密钥 -> AES-GCM 加密报文 -> 后端解包密钥 + 解密报文。</li>
 *   <li>路径匹配：加密路径命中、{@code /openapi/**}/{@code /auth/captcha} 排除（§7）。</li>
 *   <li>shared 模式返固定密钥；rsa 模式无头返 null（降级透传）。</li>
 *   <li>PEM 头格式容错（{@code decodePemOrBase64} 剥离 {@code -----BEGIN/END-----}）。</li>
 * </ul>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CryptoServiceTest {

    private CryptoService rsaService;
    private CryptoService sharedService;

    @BeforeAll
    void setUp() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();
        rsaService = new CryptoService(rsaProps(keyPair, false));
        sharedService = new CryptoService(sharedProps());
    }

    @Test
    void aesGcmRoundTrip() {
        byte[] aesKey = rsaService.randomAesKey();
        byte[] iv = rsaService.randomIv();
        byte[] plaintext = "{\"msg\":\"pong\"}".getBytes(StandardCharsets.UTF_8);

        byte[] ciphertext = rsaService.encryptAesGcm(aesKey, iv, plaintext);
        byte[] decrypted = rsaService.decryptAesGcm(aesKey, iv, ciphertext);

        assertThat(decrypted).isEqualTo(plaintext);
        assertThat(ciphertext).hasSizeGreaterThan(plaintext.length);  // +GCM tag(16B)
    }

    @Test
    void rsaWrapUnwrapRoundTrip() {
        byte[] aesKey = rsaService.randomAesKey();
        byte[] wrapped = rsaService.wrapAesKey(aesKey);  // 公钥包裹（模拟前端）

        // 后端私钥解包（X-Crypto-Key 头值 = base64(wrapped)）
        byte[] unwrapped = rsaService.tryResolveAesKey(Base64.getEncoder().encodeToString(wrapped));
        assertThat(unwrapped).isEqualTo(aesKey);
    }

    @Test
    void endToEnd_wrappedKeyDecryptsBody() {
        byte[] aesKey = rsaService.randomAesKey();
        byte[] reqIv = rsaService.randomIv();
        byte[] plaintext = "{\"username\":\"admin\",\"password\":\"123456\"}".getBytes(StandardCharsets.UTF_8);
        byte[] ciphertext = rsaService.encryptAesGcm(aesKey, reqIv, plaintext);
        String xCryptoKey = Base64.getEncoder().encodeToString(rsaService.wrapAesKey(aesKey));

        // 后端：解包 AES 密钥 -> 解密请求体
        byte[] resolvedKey = rsaService.tryResolveAesKey(xCryptoKey);
        byte[] decrypted = rsaService.decryptAesGcm(resolvedKey, reqIv, ciphertext);
        assertThat(decrypted).isEqualTo(plaintext);

        // 响应：同 AES 密钥 + 新 iv 加密
        byte[] respIv = rsaService.randomIv();
        byte[] respPlaintext = "{\"code\":200,\"msg\":\"ok\",\"data\":{\"accessToken\":\"tok\"}}".getBytes(StandardCharsets.UTF_8);
        byte[] respCipher = rsaService.encryptAesGcm(resolvedKey, respIv, respPlaintext);
        assertThat(rsaService.decryptAesGcm(resolvedKey, respIv, respCipher)).isEqualTo(respPlaintext);
    }

    @Test
    void isCryptoPath_matchesAndExcludes() {
        assertThat(rsaService.isCryptoPath("/auth/login")).isTrue();
        assertThat(rsaService.isCryptoPath("/system/users")).isTrue();
        assertThat(rsaService.isCryptoPath("/system/user/1/role")).isTrue();
        // §7 排除：openapi 走 HMAC、captcha 为图片
        assertThat(rsaService.isCryptoPath("/openapi/v1/ping")).isFalse();
        assertThat(rsaService.isCryptoPath("/auth/captcha")).isFalse();
        // 未配置路径
        assertThat(rsaService.isCryptoPath("/auth/refresh")).isFalse();
        assertThat(rsaService.isCryptoPath("/monitor/online")).isFalse();
    }

    @Test
    void sharedMode_returnsFixedKeyRegardlessOfHeader() {
        byte[] key1 = sharedService.tryResolveAesKey(null);
        byte[] key2 = sharedService.tryResolveAesKey("ignored-in-shared");
        assertThat(key1).isEqualTo(key2).isNotNull();
    }

    @Test
    void rsaMode_nullWhenNoHeader() {
        assertThat(rsaService.tryResolveAesKey(null)).isNull();
        assertThat(rsaService.tryResolveAesKey("")).isNull();
    }

    @Test
    void pemHeadersTolerated() throws Exception {
        // PEM 格式（带 -----BEGIN/END-----）亦应解析（decodePemOrBase64 剥离头尾）
        KeyPair keyPair = generateRsaKeyPair();
        CryptoProperties props = rsaProps(keyPair, true);  // PEM 格式
        CryptoService pemService = new CryptoService(props);

        byte[] aesKey = pemService.randomAesKey();
        byte[] wrapped = pemService.wrapAesKey(aesKey);
        assertThat(pemService.tryResolveAesKey(Base64.getEncoder().encodeToString(wrapped))).isEqualTo(aesKey);
    }

    // ---------------- helpers ----------------

    private static KeyPair generateRsaKeyPair() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        return gen.generateKeyPair();
    }

    /** RSA 模式 props；{@code pem} true 时密钥带 PEM 头尾（验 {@code decodePemOrBase64} 容错）。 */
    private static CryptoProperties rsaProps(KeyPair keyPair, boolean pem) {
        CryptoProperties p = new CryptoProperties();
        p.setEnabled(true);
        p.setMode(CryptoProperties.Mode.RSA);
        p.setRsaPublicKey(formatKey(keyPair.getPublic().getEncoded(), "PUBLIC KEY", pem));
        p.setRsaPrivateKey(formatKey(keyPair.getPrivate().getEncoded(), "PRIVATE KEY", pem));
        return p;
    }

    private static CryptoProperties sharedProps() {
        CryptoProperties p = new CryptoProperties();
        p.setEnabled(true);
        p.setMode(CryptoProperties.Mode.SHARED);
        p.setSharedKey(Base64.getEncoder().encodeToString(CryptoService.generateAesKey()));
        return p;
    }

    private static String formatKey(byte[] der, String label, boolean pem) {
        String b64 = Base64.getEncoder().encodeToString(der);
        if (!pem) {
            return b64;
        }
        return "-----BEGIN " + label + "-----\n" + b64 + "\n-----END " + label + "-----";
    }
}
