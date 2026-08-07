package com.cherry.framework.web.crypto;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.util.Base64;

/**
 * 响应体加密（P9 §7）。
 *
 * <p><b>为何用 Filter 而非 §7 字面的 {@code ResponseBodyAdvice}</b>：Spring MVC 在
 * {@code AbstractMessageConverterMethodProcessor.writeWithMessageConverters} 中**先按返回类型 + Accept 选定
 * converter**（控制器返 {@code Result<T>} + Accept:application/json -> Jackson），再调 {@code beforeBodyWrite}
 * 并把其返回值交**同一 converter** 序列化。故 advice 返 {@code byte[]}（密文）会被 Jackson 序列化为 base64
 * JSON 字符串（双编码、且非原始密文字节）；返 {@code null} 则 Jackson 写 {@code "null"} 污染。原始密文字节
 * 无法经 ResponseBodyAdvice 干净输出。改用 {@link ContentCachingResponseWrapper} Filter 在 Jackson 序列化
 * **之后**整体加密缓冲，与 §7「与 Jackson 解耦」目标一致（不耦合 Jackson 序列化内部），且输出原始密文字节
 * （无 base64 双编码开销、契合 §7 无 HTTPS 回退场景的效率诉求）。
 *
 * <p><b>层级</b>：注册于 order 0（Spring Security -100 之后、DispatcherServlet 之前）。security 401/403
 * 短路不调 {@code chain.doFilter} -> 本 filter 不运行 -> 401/403 明文 ProblemDetail（§7「安全过滤链层
 * 401/403 不经 Advice」）。业务错误（控制器层、经 GlobalExceptionHandler -> DispatcherServlet）正常经此 filter
 * 加密。安全过滤链 401/403 与业务错误的分野天然成立。
 *
 * <p><b>门控</b>：仅 {@code isCryptoPath} 且能解析请求 AES 密钥时加密；否则明文透传（零开销、不阻断）。
 * 空体（如 204）透传；加密失败降级明文（best-effort，§7 纵深防御非硬性）。
 */
public class CryptoResponseFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(CryptoResponseFilter.class);

    private final CryptoService cryptoService;

    public CryptoResponseFilter(CryptoService cryptoService) {
        this.cryptoService = cryptoService;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        if (!cryptoService.isCryptoPath(request.getRequestURI())) {
            filterChain.doFilter(request, response);
            return;
        }
        // 响应加密需请求 AES 密钥：rsa 模式取 X-Crypto-Key 头、shared 模式固定密钥。
        byte[] aesKey = cryptoService.tryResolveAesKey(request.getHeader(CryptoHeaders.X_CRYPTO_KEY));
        if (aesKey == null) {
            // 无密钥（前端口径失配/降级剥离）-> 明文透传不阻断；HTTPS 防 MITM 剥离 X-Crypto-Key（§7 纵深防御）。
            filterChain.doFilter(request, response);
            return;
        }
        ContentCachingResponseWrapper wrapped = new ContentCachingResponseWrapper(response);
        filterChain.doFilter(request, wrapped);
        encryptAndCommit(response, wrapped, aesKey);
    }

    private void encryptAndCommit(HttpServletResponse response, ContentCachingResponseWrapper wrapped, byte[] aesKey)
            throws IOException {
        byte[] plaintext = wrapped.getContentAsByteArray();
        if (plaintext.length == 0) {
            // 空体（204 等）-> 透传空缓冲 + 头
            wrapped.copyBodyToResponse();
            return;
        }
        try {
            byte[] iv = cryptoService.randomIv();
            byte[] encrypted = cryptoService.encryptAesGcm(aesKey, iv, plaintext);
            // 覆盖 Content-Type/Length（Jackson 写入的 application/json + 明文长度），置 X-Crypto-Iv 响应头。
            response.setHeader(CryptoHeaders.X_CRYPTO_IV, Base64.getEncoder().encodeToString(iv));
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            response.setContentLength(encrypted.length);
            response.getOutputStream().write(encrypted);
            response.getOutputStream().flush();
            // 不调 copyBodyToResponse：明文缓冲丢弃，仅密文出站（headers 已透传至底层、Content-Type/Length 已覆写）。
        } catch (Exception e) {
            log.warn("响应体加密失败 -> 降级明文出站: {}", e.getMessage());
            wrapped.copyBodyToResponse();
        }
    }
}
