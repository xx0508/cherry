package com.cherry.framework.security.web;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link RateLimitFilter#resolveClientIp} 安全断言（防 X-Forwarded-For 伪造绕过限流，§6.3）。
 *
 * <p>核心安全性质：客户端可任意伪造 XFF，但限流桶 key 不可被其影响 -> 攻击者无法借轮换 XFF 分散到不同桶绕过限流。
 */
class RateLimitFilterTest {

    private static final Set<String> NONE = Set.of();

    @Test
    void remoteUntrusted_ignoresXff_usesRemoteAddr() {
        // 默认（无可信代理）：XFF 必被忽略，桶 key = 真实 TCP remoteAddr（安全审查修复核心断言）
        assertThat(RateLimitFilter.resolveClientIp("203.0.113.99", "10.0.0.1", NONE))
                .isEqualTo("203.0.113.99");
    }

    @Test
    void remoteUntrusted_rotatingXff_cannotPickBucket() {
        // 攻击者轮换 XFF：默认配置下 key 恒为真实 remoteAddr，无法分散到不同桶绕过
        assertThat(RateLimitFilter.resolveClientIp("203.0.113.99", "1.1.1.1", NONE))
                .isEqualTo("203.0.113.99");
        assertThat(RateLimitFilter.resolveClientIp("203.0.113.99", "2.2.2.2", NONE))
                .isEqualTo("203.0.113.99");
        assertThat(RateLimitFilter.resolveClientIp("203.0.113.99", "spoofed.example, 9.9.9.9", NONE))
                .isEqualTo("203.0.113.99");
    }

    @Test
    void loopbackPeerTrusted_honorsXff_rightmostNonLoopback() {
        // loopback peer 自动可信（同机反代场景）：采信 XFF，取右首非 loopback（= 反代记录的真实客户端）
        assertThat(RateLimitFilter.resolveClientIp("127.0.0.1", "203.0.113.42", NONE))
                .isEqualTo("203.0.113.42");
        assertThat(RateLimitFilter.resolveClientIp("0:0:0:0:0:0:0:1", "203.0.113.42", NONE))
                .isEqualTo("203.0.113.42");
    }

    @Test
    void trustedProxy_honorsXff_ignoresLeftmostSpoof() {
        // 可信代理 + XFF 链：右起首个非可信 = 反代追加的真实 peer；左首客户端伪造值被弃
        // 攻击者送 "spoofed, real-client"，nginx 在右追加 real-client -> 取 real-client（spoofed 无效）
        Set<String> trusted = Set.of("10.0.0.5");
        assertThat(RateLimitFilter.resolveClientIp("10.0.0.5", "spoofed.example, 203.0.113.42", trusted))
                .isEqualTo("203.0.113.42");
        // 多级伪造："1.2.3.4, 5.6.7.8" + nginx 追加真实 peer 于右 -> 仍取右首非可信
        assertThat(RateLimitFilter.resolveClientIp("10.0.0.5", "1.2.3.4, 5.6.7.8, 203.0.113.42", trusted))
                .isEqualTo("203.0.113.42");
    }

    @Test
    void trustedProxy_trustedHopsSkipped_fallsBackToRemoteAddr() {
        // 全链可信跳（无可定位原始客户端）：退回 remoteAddr
        Set<String> trusted = Set.of("10.0.0.5", "10.0.0.6");
        assertThat(RateLimitFilter.resolveClientIp("10.0.0.5", "10.0.0.5, 10.0.0.6", trusted))
                .isEqualTo("10.0.0.5");
    }

    @Test
    void trustedProxyNoXff_returnsRemoteAddr() {
        assertThat(RateLimitFilter.resolveClientIp("10.0.0.5", null, Set.of("10.0.0.5")))
                .isEqualTo("10.0.0.5");
        assertThat(RateLimitFilter.resolveClientIp("10.0.0.5", "  ", Set.of("10.0.0.5")))
                .isEqualTo("10.0.0.5");
    }

    @Test
    void trustedProxyCaseInsensitive() {
        // IP 文本大小写归一（IPv6 hex）：配置大写亦命中
        assertThat(RateLimitFilter.resolveClientIp("10.0.0.5", "203.0.113.42", Set.of("10.0.0.5")))
                .isEqualTo("203.0.113.42");
    }
}
