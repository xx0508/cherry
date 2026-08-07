package com.cherry.framework.openapi.util;

import jakarta.servlet.http.HttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 开放接口签名工具（P5 -> framework-openapi，§6.4）。
 *
 * <p>纯静态工具，供 {@code AppAuthFilter} 与客户端/测试共用，确保签名串构造口径一致：
 * <pre>
 * signatureString = method \n path \n timestamp \n nonce \n bodyHash \n sortedQuery
 * </pre>
 * <ul>
 *   <li>{@code method} 大写（{@code GET}/{@code POST}...）；{@code path} 为不含 query 的 URI 路径。</li>
 *   <li>{@code bodyHash} = body 的 SHA-256 十六进制小写；空 body 取空串的 SHA-256（§6.4）。</li>
 *   <li>{@code sortedQuery}：query 参数按名排序拼 {@code k1=v1&k2=v2}（防参数篡改，§6.4）；无参取空串。
 *       始终占第 6 段（空即空），保证签名串 6 段确定无歧义。</li>
 *   <li>HMAC 算法 HMAC-SHA256、key=app_secret 明文、输出 hex 小写。</li>
 * </ul>
 *
 * <p><b>常量时间比对（§6.4）</b>：{@link #constantTimeEquals} 经 {@link MessageDigest#isEqual}，
 * 禁 {@code String.equals}/{@code Arrays.equals}，防时序侧信道泄漏 app_secret 可校验性。
 */
public final class OpenApiSignatures {

    private OpenApiSignatures() {}

    /** 构造签名串（§6.4：method\npath\ntimestamp\nnonce\nbodyHash\nsortedQuery）。 */
    public static String buildSignatureString(String method, String path, String timestamp,
                                              String nonce, String bodyHash, String sortedQuery) {
        return method.toUpperCase(Locale.ROOT) + "\n"
                + path + "\n"
                + timestamp + "\n"
                + nonce + "\n"
                + bodyHash + "\n"
                + (sortedQuery == null ? "" : sortedQuery);
    }

    /** 构造签名串（从 HttpServletRequest 取 method/path/query；bodyHash 与 timestamp/nonce 由调用方提供）。 */
    public static String buildSignatureString(HttpServletRequest request, String timestamp,
                                              String nonce, String bodyHash) {
        return buildSignatureString(request.getMethod(), request.getRequestURI(),
                timestamp, nonce, bodyHash, sortedQuery(request));
    }

    /**
     * query 参数按名排序拼 {@code k1=v1&k2=v2}（§6.4）。单值取首值；无参返空串。
     * 仅纳入 query string（不含 body），防 GET 带参请求参数篡改。
     */
    public static String sortedQuery(HttpServletRequest request) {
        Map<String, String> sorted = new TreeMap<>();
        Map<String, String[]> paramMap = request.getParameterMap();
        for (Map.Entry<String, String[]> e : paramMap.entrySet()) {
            String[] vals = e.getValue();
            if (vals != null && vals.length > 0) {
                sorted.put(e.getKey(), vals[0]);
            }
        }
        if (sorted.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>(sorted.size());
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            parts.add(e.getKey() + "=" + e.getValue());
        }
        return String.join("&", parts);
    }

    /** SHA-256 十六进制小写（§6.4 bodyHash）。空数组取空串的 SHA-256。 */
    public static String sha256Hex(byte[] data) {
        byte[] bytes = data == null ? new byte[0] : data;
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            // JDK 必提供 SHA-256，不会发生
            throw new IllegalStateException("SHA-256 算法不可用", e);
        }
    }

    /** HMAC-SHA256 十六进制小写（§6.4；key=app_secret 明文）。 */
    public static String hmacSha256Hex(String secret, String signatureString) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return hex(mac.doFinal(signatureString.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 计算失败", e);
        }
    }

    /** 常量时间比对（§6.4，防时序侧信道）。经 {@link MessageDigest#isEqual}，禁 {@code String.equals}。 */
    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }

    /** 提取 Authorization 之外的鉴权头便捷方法（供 filter 取值）。 */
    public static String header(HttpServletRequest request, String name) {
        return request.getHeader(name);
    }

    /** 十六进制小写编码（§6.4 签名/哈希输出格式）。 */
    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /** @return 是否带请求体（POST/PUT/PATCH，§8 幂等适用范围） */
    public static boolean hasBody(String method) {
        return "POST".equalsIgnoreCase(method)
                || "PUT".equalsIgnoreCase(method)
                || "PATCH".equalsIgnoreCase(method);
    }
}
