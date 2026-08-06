package com.cherry.system.openapi;

import com.cherry.framework.security.CherrySecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;

/**
 * app_secret at-rest AES-GCM 加解密（P5 -> cherry-system，§3.3/§6.4/§10.2）。
 *
 * <p>app_secret 为 HMAC 签名密钥、需明文重算，故 at-rest 用 AES-GCM <b>可逆加密</b>（非哈希不可逆，§3.3）。
 * 密钥经 {@code cherry.security.app-secret-aes-keys}（map：key_version -> base64 AES-256 密钥）注入、env/外部配置、不入代码库（§10.2）。
 * 多版本共存：按 {@code sys_app.app_secret_key_version} 选密钥解密、新写入用最新版（轮换 runbook，§10.2）。
 *
 * <p><b>密文格式</b>：base64({@code nonce(12B) || ciphertext+tag})；{@code key_version} 存于 {@code sys_app.app_secret_key_version}
 * 兄弟列（密文不重复嵌版本，解密按传入版本选密钥）。GCM nonce 96bit（每次加密随机，§6.4 nonce 非密）。
 */
@Component
public class AppSecretCryptoService {

    private static final Logger log = LoggerFactory.getLogger(AppSecretCryptoService.class);

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String ALGORITHM = "AES";
    private static final int NONCE_LEN = 12;
    private static final int TAG_BITS = 128;

    private final Map<Integer, String> aesKeys;
    private final SecureRandom random = new SecureRandom();

    public AppSecretCryptoService(CherrySecurityProperties properties) {
        this.aesKeys = properties.getAppSecretAesKeys();
        if (aesKeys == null || aesKeys.isEmpty()) {
            log.warn("cherry.security.app-secret-aes-keys 未配置：app_secret at-rest 加解密将失败"
                    + "（dev 用 env 占位默认；prod 经 env 注入，§10.2）");
        }
    }

    /** @return 最新 key_version（新写入用）；无密钥返 null */
    public Integer latestKeyVersion() {
        if (aesKeys == null || aesKeys.isEmpty()) {
            return null;
        }
        return aesKeys.keySet().stream().mapToInt(Integer::intValue).max().orElse(1);
    }

    /**
     * AES-GCM 加密 app_secret 明文。
     *
     * @param plaintext  app_secret 明文（HMAC 密钥）
     * @param keyVersion 密钥版本
     * @return base64(nonce || ciphertext+tag) 密文
     */
    public String encrypt(String plaintext, int keyVersion) {
        SecretKeySpec key = loadKey(keyVersion);
        byte[] nonce = new byte[NONCE_LEN];
        random.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buf = ByteBuffer.allocate(nonce.length + ct.length);
            buf.put(nonce);
            buf.put(ct);
            return Base64.getEncoder().encodeToString(buf.array());
        } catch (Exception e) {
            throw new IllegalStateException("app_secret AES-GCM 加密失败 (version=" + keyVersion + ")", e);
        }
    }

    /**
     * AES-GCM 解密 app_secret 密文为明文（瞬时解密、不缓存，§3.3）。
     *
     * @param ciphertext base64(nonce || ciphertext+tag)
     * @param keyVersion 密钥版本（按版本选密钥，§10.2）
     * @return app_secret 明文
     */
    public String decrypt(String ciphertext, int keyVersion) {
        SecretKeySpec key = loadKey(keyVersion);
        byte[] all = Base64.getDecoder().decode(ciphertext);
        byte[] nonce = new byte[NONCE_LEN];
        byte[] ct = new byte[all.length - NONCE_LEN];
        System.arraycopy(all, 0, nonce, 0, NONCE_LEN);
        System.arraycopy(all, NONCE_LEN, ct, 0, ct.length);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("app_secret AES-GCM 解密失败 (version=" + keyVersion + ")", e);
        }
    }

    private SecretKeySpec loadKey(int keyVersion) {
        if (aesKeys == null) {
            throw new IllegalStateException("cherry.security.app-secret-aes-keys 未配置（app_secret at-rest 密钥缺失，§10.2）");
        }
        String b64 = aesKeys.get(keyVersion);
        if (b64 == null || b64.isBlank()) {
            throw new IllegalStateException("app_secret AES 密钥 version=" + keyVersion + " 未配置（§10.2 轮换 runbook）");
        }
        byte[] keyBytes = Base64.getDecoder().decode(b64);
        if (keyBytes.length != 32) {
            throw new IllegalStateException("app_secret AES 密钥 version=" + keyVersion
                    + " 非 256bit（32 字节），实际 " + keyBytes.length + " 字节");
        }
        return new SecretKeySpec(keyBytes, ALGORITHM);
    }
}
