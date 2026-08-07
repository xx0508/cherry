package com.cherry.framework.web.crypto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdvice;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.util.Base64;

/**
 * 请求体解密（P9 §7）。{@link RequestBodyAdvice} 在 Jackson 反序列化**之前**于流层解密，
 * 与 Jackson 解耦（§7）：ciphertext InputStream -> AES-GCM 解密 -> plaintext InputStream，Jackson 照常读。
 *
 * <p><b>门控</b>：{@code X-Crypto-Key}/{@code X-Crypto-Iv} 头同在才解密（前端仅在加密路径发送）；
 * 缺任一即明文透传（非加密请求、或加密关闭后无头 -> supports 仍 true 但 beforeBodyRead 透传，零侵入）。
 * 加密关闭时本 bean 不装配（{@code CryptoConfig} 条件），完全零开销。
 *
 * <p><b>注意</b>：advice 无法读 request URI（{@link HttpInputMessage} 仅暴露 headers），
 * 故按头存在性门控而非路径；前端路径匹配保证仅在加密路径发送头（与响应 {@code CryptoResponseFilter}
 * 的路径门控一致，§7）。
 */
public class DecryptRequestBodyAdvice implements RequestBodyAdvice {

    private static final Logger log = LoggerFactory.getLogger(DecryptRequestBodyAdvice.class);

    private final CryptoService cryptoService;

    public DecryptRequestBodyAdvice(CryptoService cryptoService) {
        this.cryptoService = cryptoService;
    }

    @Override
    public boolean supports(MethodParameter methodParameter, Type targetType,
                             Class<? extends HttpMessageConverter<?>> converterType) {
        // 仅 JSON 体：multipart 等不经本 advice（加密路径均为 JSON，§7）。
        // 按 converter 包名判定：Spring7 MappingJackson2HttpMessageConverter 已标 @Deprecated(forRemoval)，
        // 新 JacksonJsonHttpMessageConverter 基类为 AbstractJsonHttpMessageConverter（非 AbstractJackson2HttpMessageConverter），
        // isAssignableFrom 二选一会漏判运行时实际 converter -> 静默不解密；按 json 包名判定兼容新旧 converter 且不引 deprecated 类。
        return converterType != null
                && converterType.getName().startsWith("org.springframework.http.converter.json.");
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter parameter, Type targetType,
                                           Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
        String keyHeader = input.getHeaders().getFirst(CryptoHeaders.X_CRYPTO_KEY);
        String ivHeader = input.getHeaders().getFirst(CryptoHeaders.X_CRYPTO_IV);
        if (keyHeader == null || ivHeader == null) {
            return input;  // 非加密请求 -> 明文透传
        }
        byte[] aesKey = cryptoService.tryResolveAesKey(keyHeader);
        if (aesKey == null) {
            // RSA 解包失败（口令失配/密钥篡改）-> 透传密文，Jackson 解析失败 -> 400（业务错误，响应层加密）
            return input;
        }
        try {
            byte[] iv = Base64.getDecoder().decode(ivHeader);
            byte[] ciphertext = input.getBody().readAllBytes();
            byte[] plaintext = cryptoService.decryptAesGcm(aesKey, iv, ciphertext);
            return new DecryptedInputMessage(plaintext, input.getHeaders());
        } catch (Exception e) {
            log.warn("请求体 AES-GCM 解密失败（tag 失配=密钥/iv 篡改或密文损坏，§7）: {}", e.getMessage());
            return input;  // 透传 -> Jackson 400
        }
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage input, MethodParameter parameter, Type targetType,
                                Class<? extends HttpMessageConverter<?>> converterType) {
        return body;
    }

    @Override
    public Object handleEmptyBody(Object body, HttpInputMessage input, MethodParameter parameter, Type targetType,
                                  Class<? extends HttpMessageConverter<?>> converterType) {
        return body;
    }

    /** 解密后的 HttpInputMessage：plaintext ByteArrayInputStream + 原请求 headers。 */
    private record DecryptedInputMessage(byte[] plaintext, HttpHeaders headers) implements HttpInputMessage {
        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(plaintext);
        }
        @Override
        public HttpHeaders getHeaders() {
            return headers;
        }
    }
}
