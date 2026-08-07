package com.cherry.framework.openapi.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link OpenApiSignatures} 纯逻辑断言（P5，§6.4）。
 *
 * <p>签名串构造口径、HMAC-SHA256、SHA-256 bodyHash、常量时间比对、sortedQuery 排序--AppAuthFilter 与
 * 客户端/测试共用本工具，签名串任一段歧义即鉴权失败，故固化口径。
 */
class OpenApiSignaturesTest {

    @Test
    void buildSignatureString_sixFields_trailingNewlineWhenEmptyQuery() {
        // §6.4：method\npath\ntimestamp\nnonce\nbodyHash\nsortedQuery；sortedQuery 空仍占第 6 段（尾随 \n）
        String sig = OpenApiSignatures.buildSignatureString(
                "get", "/openapi/v1/ping", "1700000000", "nonce123", "abc", "");
        // method 大写
        assertThat(sig).isEqualTo("GET\n/openapi/v1/ping\n1700000000\nnonce123\nabc\n");
    }

    @Test
    void buildSignatureString_withSortedQuery() {
        String sig = OpenApiSignatures.buildSignatureString(
                "POST", "/openapi/v1/echo", "1700000001", "n1", "bodyhash", "a=1&b=2");
        assertThat(sig).isEqualTo("POST\n/openapi/v1/echo\n1700000001\nn1\nbodyhash\na=1&b=2");
    }

    @Test
    void buildSignatureString_nullQuery_treatedAsEmpty() {
        String sig = OpenApiSignatures.buildSignatureString(
                "GET", "/p", "1", "n", "h", null);
        assertThat(sig).isEqualTo("GET\n/p\n1\nn\nh\n");
    }

    @Test
    void sha256Hex_emptyBody_knownEmptySha256() {
        // 空 body 取空串 SHA-256（§6.4 已知向量）
        assertThat(OpenApiSignatures.sha256Hex(new byte[0]))
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    @Test
    void sha256Hex_hello_knownVector() {
        assertThat(OpenApiSignatures.sha256Hex("hello".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824");
    }

    @Test
    void sha256Hex_nullInput_treatedAsEmpty() {
        assertThat(OpenApiSignatures.sha256Hex(null))
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    @Test
    void hmacSha256Hex_knownRfcVector() {
        // RFC 4231 test case 1 / 常见向量：key="key", data="The quick brown fox..."
        String mac = OpenApiSignatures.hmacSha256Hex("key", "The quick brown fox jumps over the lazy dog");
        assertThat(mac).isEqualTo("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
    }

    @Test
    void hmacSha256Hex_deterministic() {
        String a = OpenApiSignatures.hmacSha256Hex("secret", "GET\n/p\n1\nn\nh\n");
        String b = OpenApiSignatures.hmacSha256Hex("secret", "GET\n/p\n1\nn\nh\n");
        assertThat(a).isEqualTo(b);
        // 改任一段 -> 不同（防签名串字段拼接歧义）
        assertThat(OpenApiSignatures.hmacSha256Hex("secret", "GET\n/p\n1\nn\nh\nx"))
                .isNotEqualTo(a);
    }

    @Test
    void constantTimeEquals_equalTrue_unequalFalse_nullSafe() {
        assertThat(OpenApiSignatures.constantTimeEquals("abc", "abc")).isTrue();
        assertThat(OpenApiSignatures.constantTimeEquals("abc", "abd")).isFalse();
        assertThat(OpenApiSignatures.constantTimeEquals("abc", null)).isFalse();
        assertThat(OpenApiSignatures.constantTimeEquals(null, "abc")).isFalse();
        assertThat(OpenApiSignatures.constantTimeEquals("abc", "abcd")).isFalse();
    }

    @Test
    void sortedQuery_paramsSortedByName() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addParameter("b", "2");
        req.addParameter("a", "1");
        req.addParameter("c", "3");
        // 按名排序拼 k=v&k=v
        assertThat(OpenApiSignatures.sortedQuery(req)).isEqualTo("a=1&b=2&c=3");
    }

    @Test
    void sortedQuery_noParams_empty() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        assertThat(OpenApiSignatures.sortedQuery(req)).isEqualTo("");
    }

    @Test
    void sortedQuery_singleParam() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addParameter("x", "1");
        assertThat(OpenApiSignatures.sortedQuery(req)).isEqualTo("x=1");
    }

    @Test
    void hasBody_postPutPatch_trueOthersFalse() {
        assertThat(OpenApiSignatures.hasBody("POST")).isTrue();
        assertThat(OpenApiSignatures.hasBody("PUT")).isTrue();
        assertThat(OpenApiSignatures.hasBody("PATCH")).isTrue();
        assertThat(OpenApiSignatures.hasBody("GET")).isFalse();
        assertThat(OpenApiSignatures.hasBody("DELETE")).isFalse();
    }
}
