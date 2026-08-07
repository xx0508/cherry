package com.cherry.framework.web.crypto;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 业务报文加密配置（P9 §7，{@code cherry.crypto.*}）。
 *
 * <p>应用层报文体加密：HTTPS 之上的纵深防御 / 无 HTTPS 时的回退兜底。<b>缺省关闭</b>（{@code enabled=false}），
 * 关闭即不装配（{@code CryptoConfig} 的 {@code @ConditionalOnProperty}），零开销透传。
 *
 * <p><b>密钥外部化、不入代码库</b>（§10.2）：RSA 公私钥经 env 注入（dev 占位非密钥、prod 必填真实密钥）。
 * 私钥尤其敏感：dev yml 占位仅供联调、prod 经 {@code CHERRY_CRYPTO_RSA_PRIVATE_KEY} env 提供。
 *
 * <ul>
 *   <li>{@code paths}：Ant 路径匹配，命中路径的请求/响应体加密；未命中与 {@code /openapi/**}（已走 HMAC）、
 *       {@code /auth/captcha}（图片）不加密（§7）。缺省 {@code /auth/login,/system/**}。</li>
 *   <li>{@code mode}：{@code rsa}（默认，每请求随机 AES 密钥 + RSA-OAEP 包裹）/ {@code shared}（固定配置密钥，
 *       开发调试用、勿用于生产，§7）。</li>
 *   <li>{@code rsa-public-key}/{@code rsa-private-key}：RSA 公私钥（base64 DER 或完整 PEM；{@code rsa} 模式必填）。</li>
 *   <li>{@code shared-key}：固定 AES-256 密钥（base64 32B；{@code shared} 模式必填）。</li>
 * </ul>
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "cherry.crypto")
public class CryptoProperties {

    /** 主开关（§7 缺省 false）。关闭 -> {@code CryptoConfig} 不装配、全链路明文透传、零开销。 */
    private boolean enabled = false;

    /** 加密路径（Ant 模式；缺省登录 + 系统域）。/openapi/** 与 /auth/captcha 硬排除（§7）。 */
    private List<String> paths = List.of("/auth/login", "/system/**");

    /** 密钥模式（§7：rsa 动态 / shared 固定调试）。 */
    private Mode mode = Mode.RSA;

    /** RSA 公钥（base64 DER 或 PEM；rsa 模式必填）。前端内嵌同公钥。 */
    private String rsaPublicKey;

    /** RSA 私钥（base64 PKCS8 DER 或 PEM；rsa 模式必填；敏感、prod 走 env，§10.2）。 */
    private String rsaPrivateKey;

    /** 固定 AES-256 密钥（base64 32B；shared 模式必填；仅开发调试，§7）。 */
    private String sharedKey;

    public enum Mode {
        /** 每请求随机 AES 密钥 + RSA-OAEP 包裹（默认；避免静态共享密钥泄露，§7）。 */
        RSA,
        /** 固定配置 AES 密钥（开发调试用、勿用于生产，§7）。 */
        SHARED
    }
}
