package com.cherry.framework.openapi;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * 开放接口运行配置（P5 -> framework-openapi，{@code cherry.openapi.*}，§6.4）。
 *
 * <p>供 {@code AppAuthFilter} 的签名/防重放校验参数。**密钥/infra 走 env、不入此 properties**（§10.2）：
 * app_secret 的 AES at-rest 密钥经 {@code cherry.security.app-secret-aes-keys}（CherrySecurityProperties、
 * cherry-system 的 AppSecretCryptoService 消费，§10.2 seam），非本类。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "cherry.openapi")
public class CherryOpenApiProperties {

    /**
     * 时间戳窗口（§6.4 ±5min）：请求时间戳与服务器 now 差超过此窗口即拒（防重放窗口外签名）。
     * nonce 缓存 TTL 同此窗口（{@code openapi:nonce}，§4.1）。
     */
    private Duration timestampWindow = Duration.ofMinutes(5);

    /** nonce 最小长度（防低熵/空串，§6.4） */
    private int nonceMinLength = 8;

    /**
     * per-app 默认 QPS 限流配额（{@code sys_app.rate_qps} 为空时兜底，§6.4/§10.4）。
     */
    private int defaultRateQps = 10;

    /** per-app 默认日配额（{@code sys_app.rate_day} 为空时兜底，§6.4/§10.4） */
    private long defaultRateDay = 10000L;
}
