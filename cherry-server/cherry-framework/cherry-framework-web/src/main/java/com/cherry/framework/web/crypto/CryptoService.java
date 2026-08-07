package com.cherry.framework.web.crypto;

import com.cherry.framework.web.crypto.CryptoProperties.Mode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.AntPathMatcher;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;

/**
 * 业务报文加解密原语（P9 §7）。JDK 内置 {@code javax.crypto}、无额外依赖。
 *
 * <p><b>算法</b>：AES-GCM（128bit tag）加密报文体（带完整性校验）；RSA-OAEP 包裹每请求随机 AES 密钥。
 * 前端生成 AES 密钥 + iv，用后端 RSA 公钥加密 AES 密钥置入 {@code X-Crypto-Key}，body 用 AES-GCM 加密；
 * 后端 RSA 私钥解出 AES 密钥再解 body；响应体用同 AES 密钥 + 新 iv 加密。
 *
 * <p><b>RSA-OAEP padding 对齐 Web Crypto</b>：Java {@code OAEPWithSHA-256AndMGF1Padding} 名义 SHA-256，
 * 但 MGF1 哈希默认 SHA-1，与前端 Web Crypto（{@code RSA-OAEP, hash: SHA-256}，MGF1 同 SHA-256）不一致会解密失败。
 * 故显式 {@link OAEPParameterSpec}（OAEP hash=SHA-256、MGF1=SHA-256）两端对齐（§7 前后端互操作关键）。
 *
 * <p><b>模式</b>：{@code rsa}（默认，动态密钥）/ {@code shared}（固定密钥，调试用）。{@link #tryResolveAesKey(String)}
 * 解析请求 AES 密钥：rsa 模式 RSA 解密 {@code X-Crypto-Key} 头、shared 模式直用配置密钥。
 */
public final class CryptoService {

    private static final Logger log = LoggerFactory.getLogger(CryptoService.class);

    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final String RSA_OAEP = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";
    private static final int GCM_TAG_BITS = 128;
    private static final int IV_LEN = 12;       // GCM nonce 96bit
    private static final int AES_KEY_LEN = 32;  // AES-256

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final Mode mode;
    private final List<String> paths;
    private final PrivateKey rsaPrivateKey;
    private final PublicKey rsaPublicKey;
    private final byte[] sharedAesKey;
    private final SecureRandom random = new SecureRandom();

    public CryptoService(CryptoProperties props) {
        this.mode = props.getMode();
        this.paths = props.getPaths() != null ? props.getPaths() : List.of();
        if (mode == Mode.RSA) {
            this.rsaPrivateKey = loadPrivate(props.getRsaPrivateKey());
            this.rsaPublicKey = loadPublic(props.getRsaPublicKey());
            this.sharedAesKey = null;
        } else {
            this.rsaPrivateKey = null;
            this.rsaPublicKey = null;
            this.sharedAesKey = loadSharedKey(props.getSharedKey());
        }
    }

    // ---------------- 路径匹配 ----------------

    /**
     * 是否加密路径（§7）。命中 {@code paths} 任一 Ant 模式即加密；
     * {@code /openapi/**}（已走 HMAC）、{@code /auth/captcha}（图片）硬排除（§7）。
     */
    public boolean isCryptoPath(String requestUri) {
        if (requestUri == null || paths.isEmpty()) {
            return false;
        }
        if (requestUri.startsWith("/openapi/") || requestUri.equals("/auth/captcha")) {
            return false;
        }
        for (String pattern : paths) {
            if (PATH_MATCHER.match(pattern, requestUri)) {
                return true;
            }
        }
        return false;
    }

    // ---------------- 密钥解析 ----------------

    /**
     * 解析请求 AES 密钥（rsa 模式 RSA 解密 {@code X-Crypto-Key} 头 / shared 模式固定密钥）。
     *
     * @param xCryptoKeyHeader {@code X-Crypto-Key} 头值（base64 RSA 包裹的 AES 密钥；shared 模式可空）
     * @return AES 密钥；rsa 模式无头或解密失败返 {@code null}（调用方降级明文透传，避免硬中断）
     */
    public byte[] tryResolveAesKey(String xCryptoKeyHeader) {
        if (mode == Mode.SHARED) {
            return sharedAesKey;
        }
        if (xCryptoKeyHeader == null || xCryptoKeyHeader.isBlank()) {
            return null;
        }
        try {
            byte[] wrapped = Base64.getDecoder().decode(xCryptoKeyHeader);
            Cipher cipher = Cipher.getInstance(RSA_OAEP);
            cipher.init(Cipher.DECRYPT_MODE, rsaPrivateKey, oaepParams());
            return cipher.doFinal(wrapped);
        } catch (Exception e) {
            log.warn("RSA-OAEP 解包 AES 密钥失败 -> 降级明文透传（前端口径失配或密钥篡改，§7）: {}", e.getMessage());
            return null;
        }
    }

    /** RSA-OAEP 包裹 AES 密钥（用公钥；供测试模拟前端，§7）。 */
    public byte[] wrapAesKey(byte[] aesKey) {
        try {
            Cipher cipher = Cipher.getInstance(RSA_OAEP);
            cipher.init(Cipher.ENCRYPT_MODE, rsaPublicKey, oaepParams());
            return cipher.doFinal(aesKey);
        } catch (Exception e) {
            throw new IllegalStateException("RSA-OAEP 包裹 AES 密钥失败", e);
        }
    }

    // ---------------- AES-GCM ----------------

    /** AES-GCM 加密（iv 非密、由调用方生成，§7）。 */
    public byte[] encryptAesGcm(byte[] aesKey, byte[] iv, byte[] plaintext) {
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            return cipher.doFinal(plaintext);
        } catch (Exception e) {
            throw new IllegalStateException("AES-GCM 加密失败", e);
        }
    }

    /** AES-GCM 解密（tag 校验失败抛 AEADBadTag -> IllegalStateException）。 */
    public byte[] decryptAesGcm(byte[] aesKey, byte[] iv, byte[] ciphertext) {
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            return cipher.doFinal(ciphertext);
        } catch (Exception e) {
            throw new IllegalStateException("AES-GCM 解密失败（tag 失配=密钥/iv 篡改或口令错，§7）", e);
        }
    }

    /** 随机 AES-256 密钥（32B；供测试，前端实际用 Web Crypto 生成）。 */
    public byte[] randomAesKey() {
        byte[] key = new byte[AES_KEY_LEN];
        random.nextBytes(key);
        return key;
    }

    /** 随机 GCM nonce（12B）。 */
    public byte[] randomIv() {
        byte[] iv = new byte[IV_LEN];
        random.nextBytes(iv);
        return iv;
    }

    /** 生成对称 AES-256 密钥（供测试；底层 KeyGenerator）。 */
    public static byte[] generateAesKey() {
        try {
            KeyGenerator gen = KeyGenerator.getInstance("AES");
            gen.init(AES_KEY_LEN * 8);
            return gen.generateKey().getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("AES 密钥生成失败", e);
        }
    }

    // ---------------- 内部 ----------------

    private static OAEPParameterSpec oaepParams() {
        return new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
    }

    private static PrivateKey loadPrivate(String pemOrBase64) {
        if (pemOrBase64 == null || pemOrBase64.isBlank()) {
            throw new IllegalStateException("cherry.crypto.rsa-private-key 未配置（rsa 模式必填，§10.2 env 注入）");
        }
        try {
            byte[] der = decodePemOrBase64(pemOrBase64);
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("RSA 私钥解析失败（需 PKCS8 base64/PEM，§10.2）", e);
        }
    }

    private static PublicKey loadPublic(String pemOrBase64) {
        if (pemOrBase64 == null || pemOrBase64.isBlank()) {
            throw new IllegalStateException("cherry.crypto.rsa-public-key 未配置（rsa 模式必填，§7）");
        }
        try {
            byte[] der = decodePemOrBase64(pemOrBase64);
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("RSA 公钥解析失败（需 X.509 SubjectPublicKeyInfo base64/PEM，§7）", e);
        }
    }

    private static byte[] loadSharedKey(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("cherry.crypto.shared-key 未配置（shared 模式必填，§7）");
        }
        byte[] key = Base64.getDecoder().decode(base64);
        if (key.length != AES_KEY_LEN) {
            throw new IllegalStateException("cherry.crypto.shared-key 非 256bit（32B），实际 " + key.length + " 字节（§7）");
        }
        return key;
    }

    /** 解析 base64（容 PEM：剥离 {@code -----BEGIN/END-----} 头尾与换行）。 */
    private static byte[] decodePemOrBase64(String raw) {
        String body = raw;
        if (body.contains("-----")) {
            body = body.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        }
        return Base64.getDecoder().decode(body);
    }
}
