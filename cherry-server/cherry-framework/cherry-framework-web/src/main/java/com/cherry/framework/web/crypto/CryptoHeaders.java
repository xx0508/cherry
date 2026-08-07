package com.cherry.framework.web.crypto;

/**
 * 业务报文加密传输头（P9 §7）。
 *
 * <p>前端每请求生成随机 AES-256 密钥 + GCM nonce，用后端 RSA 公钥 OAEP 包裹 AES 密钥置入
 * {@link #X_CRYPTO_KEY}；请求体用 AES-GCM 加密、nonce 明文置入 {@link #X_CRYPTO_IV}。
 * 后端 RSA 私钥解出 AES 密钥 -> 解密请求体 / 加密响应体；响应体用同 AES 密钥 + **新 nonce**
 * （不复用请求 nonce）置入 {@link #X_CRYPTO_IV} 响应头。
 *
 * <p>nonce 非密（GCM 要求唯一不要求保密，§7）；AES 密钥每次请求随机、RSA 包裹防静态共享密钥泄露。
 */
public final class CryptoHeaders {

    /** RSA-OAEP 包裹的随机 AES 密钥（base64）。rsa 模式必填；shared 模式忽略。 */
    public static final String X_CRYPTO_KEY = "X-Crypto-Key";

    /** AES-GCM nonce（base64，12B）。请求头为请求体 nonce；响应头为响应体 nonce（新生成）。 */
    public static final String X_CRYPTO_IV = "X-Crypto-Iv";

    private CryptoHeaders() {}
}
