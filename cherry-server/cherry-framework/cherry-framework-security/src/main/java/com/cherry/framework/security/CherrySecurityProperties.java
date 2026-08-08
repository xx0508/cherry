package com.cherry.framework.security;

import com.cherry.common.constant.SecurityConstants;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 安全配置（§6.2/§6.3，{@code cherry.security.*}）。
 * <ul>
 *   <li>P2a：token TTL + 超管平台门槛判定项。</li>
 *   <li>P2b-1：captcha 开关 + 登录失败升级窗口/阈值 + 并发会话上限/策略。</li>
 *   <li>P2b-2：限流配额（{@link RateLimit}）。</li>
 * </ul>
 *
 * <p>**密钥/infra 走 env、不入此 properties**（§10.2）：本类仅业务可调运行参数，不含 secret/key（零硬编码密钥硬约束）。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "cherry.security")
public class CherrySecurityProperties {

    /** access token 寿命（§4.2 默认 2h；auth:token 缓存 TTL 以此为上限 min(2h, token 剩余寿命)，§4.1） */
    private Duration accessTokenTtl = Duration.ofHours(2);

    /** refresh token 寿命（§4.2 默认 7d；过期 -> 401、不触发全踢，§6.3） */
    private Duration refreshTokenTtl = Duration.ofDays(7);

    /**
     * 平台租户 id（超管判定门槛之一，§6.2）：超管 = 用户 tenantId 命中平台租户 **且** roles 含超管键。
     * 默认 {@link SecurityConstants#DEFAULT_PLATFORM_TENANT_ID}(1=V1__init 默认租户)。可 env 覆盖。
     */
    private long platformTenantId = SecurityConstants.DEFAULT_PLATFORM_TENANT_ID;

    /**
     * 超管角色 role_key（超管判定门槛之二，§6.2）：命中平台租户且 roles 含此键的角色即超管（全功能+全数据+跨租户直通）。
     * 默认 {@link SecurityConstants#DEFAULT_SUPER_ADMIN_ROLE_KEY}("admin")。可 env 覆盖。
     * 平台租户门槛防提权：role_key 唯一约束为 per-tenant，仅凭 role_key 则任意 tenant admin 可自建 admin 角色提权（§6.2）。
     */
    private String superAdminRoleKey = SecurityConstants.DEFAULT_SUPER_ADMIN_ROLE_KEY;

    // ---------------- P2b-1 安全加固 ----------------

    /** 验证码开关（§6.3；默认开。关时 GET /auth/captcha 仍可出图但登录不强制） */
    private boolean captchaEnabled = true;

    /**
     * 登录失败窗口（§6.3，{@code auth:loginfail} 缓存 TTL；默认 15min）。窗口内累计失败次数达
     * {@link #loginFailThreshold} 即升级强制 captcha（渐进摩擦，非硬锁、避 DoS）。
     */
    private Duration loginFailWindow = Duration.ofMinutes(15);

    /** 登录失败升级 captcha 的阈值（§6.3；窗口内失败 N 次后强制 captcha，默认 5） */
    private int loginFailThreshold = 5;

    /** 并发会话上限（§6.3；默认 10。超限按 {@link #concurrentSessionPolicy} 处置） */
    private int concurrentSessionLimit = 10;

    /** 并发会话超限策略（§6.3；默认踢最旧） */
    private ConcurrentSessionPolicy concurrentSessionPolicy = ConcurrentSessionPolicy.KICK_OLDEST;

    /** 限流配额（§4.3/§6.3，P2b-2） */
    private RateLimit rateLimit = new RateLimit();

    /** 密码策略（§6.3 安全加固：强度/历史/过期） */
    private Password password = new Password();

    /** refresh cookie 配置（§6.3：secure 经 env 驱动 dev false/prod true） */
    private RefreshCookie refreshCookie = new RefreshCookie();

    /** 过期会话定时清理配置（§4：sys_token/sys_refresh_token 物理清理 + 反向索引死条目 SREM 收敛） */
    private SessionCleanup sessionCleanup = new SessionCleanup();

    /**
     * 开放接口 app_secret at-rest AES 密钥（§3.3/§6.4/§10.2 seam）。
     *
     * <p>map：key_version(整数) -> base64 编码的 AES-256 密钥（32 字节解码后）。支持多版本共存：
     * 按 {@code sys_app.app_secret_key_version} 选密钥解密、新写入用最新版（渐进 re-encrypt、轮换 runbook，§10.2）。
     *
     * <p><b>密钥经 env/外部配置注入、不入代码库</b>（零硬编码密钥硬约束，§10.2）：
     * {@code cherry.security.app-secret-aes-keys.{1}=base64...}，dev 用 env 占位默认（非真实密钥）。
     * v1 schema 留版本字段、可不实现轮换但须留机制（§10.2）。
     */
    private Map<Integer, String> appSecretAesKeys = new java.util.LinkedHashMap<>();

    public enum ConcurrentSessionPolicy {
        /** 踢最旧会话（按 create_time，per-token revoke，默认） */
        KICK_OLDEST,
        /** 拒新登录（超限返 401） */
        REJECT_NEW
    }

    /** 限流配额（per-IP Bucket4j，§6.3）。各端点容量/补充速率可独立配 */
    @Getter
    @Setter
    public static class RateLimit {
        /** /auth/login 限流（撞库防护，§6.3） */
        private BucketSpec login = new BucketSpec(10, 10, Duration.ofMinutes(1));
        /** /auth/captcha 限流 */
        private BucketSpec captcha = new BucketSpec(20, 20, Duration.ofMinutes(1));
        /** /auth/refresh 限流（防重放 DoS 削峰，§6.3） */
        private BucketSpec refresh = new BucketSpec(20, 20, Duration.ofMinutes(1));

        /**
         * 可信代理 IP 白名单（§6.3，防 X-Forwarded-For 伪造绕过限流）。
         * 仅当 TCP {@code remoteAddr} 命中此白名单**或**为 loopback 时，才采信 {@code X-Forwarded-For}
         * （取右起首个非可信 IP = 反代追加的真实 peer；左首客户端可伪造值弃之）。
         * 否则一律用 {@code remoteAddr}、忽略 XFF（默认直连部署即此态，伪造无从绕过）。
         * 默认空；反代后填代理 IP（如 nginx 所在机 IP）。**精确匹配、不支持 CIDR**（动态 Pod 网段场景
         * 建议改用 Spring {@code server.forward-headers-strategy} + ForwardedHeaderFilter）。
         */
        private List<String> trustedProxies = List.of();
    }

    /** Bucket4j 令牌桶配额：capacity=桶容量、refillTokens=每 refillPeriod 补充令牌数 */
    @Getter
    @Setter
    public static class BucketSpec {
        /** 桶容量（最大突发请求数） */
        private int capacity;
        /** 每 {@link #refillPeriod} 补充的令牌数 */
        private int refillTokens;
        /** 补充周期 */
        private Duration refillPeriod;

        public BucketSpec() {}

        public BucketSpec(int capacity, int refillTokens, Duration refillPeriod) {
            this.capacity = capacity;
            this.refillTokens = refillTokens;
            this.refillPeriod = refillPeriod;
        }
    }

    /**
     * 密码策略（§6.3 安全加固）。强度校验 + 密码历史（禁最近 N 个旧哈希，存 sys_user_password，§5）+ 过期提醒。
     * 阈值均可 env 调；默认口径面向后台管理员（非公网自助注册）。
     */
    @Getter
    @Setter
    public static class Password {
        /** 最小长度（§6.3 强度校验；默认 8） */
        private int minLength = 8;
        /** 最大长度（防 DoS：BCrypt 截断 72B，过长无益且浪费，默认 64） */
        private int maxLength = 64;
        /** 须含字母（默认 true） */
        private boolean requireLetter = true;
        /** 须含数字（默认 true） */
        private boolean requireDigit = true;
        /** 须含特殊字符（默认 false；后台管理员可选强策略） */
        private boolean requireSpecial = false;
        /** 密码历史条数：禁用最近 N 个旧哈希（§6.3；默认 5；<=0 关闭） */
        private int historyCount = 5;
        /** 密码过期阈值（§6.3 过期提醒；默认 90d；<=0 关闭） */
        private Duration expireThreshold = Duration.ofDays(90);
        /** 过期前提醒窗口（登录成功携 X-Password-Expiring 头；默认 7d） */
        private Duration expireWarnThreshold = Duration.ofDays(7);
    }

    /** refresh cookie 配置（§6.3：httpOnly+SameSite 固定，secure/maxAge 经 env 驱动）。 */
    @Getter
    @Setter
    public static class RefreshCookie {
        /** Secure 标志（§6.3：dev HTTP false；prod 须 env 置 true，与 §6.3 "均 httpOnly+Secure+SameSite" 一致） */
        private boolean secure = false;
        /** SameSite（默认 Strict，防 CSRF，§6.3） */
        private String sameSite = "Strict";
        /** cookie 路径（默认 /auth，限缩至刷新端点域） */
        private String path = "/auth";
        /** maxAge（默认 7d，对齐 refreshTokenTtl，§4.2） */
        private Duration maxAge = Duration.ofDays(7);
    }

    /**
     * 过期会话定时清理配置（§4：死条目由定时清理收敛）。sys_token/sys_refresh_token 继承 BaseAuditEntity
     * 无 deleted/version、按期物理清理（§5.1）；反向索引（redis SET）的过期 tokenId 经 SREM 收敛。
     * 低频批量、best-effort（异常不崩主流程）；默认开（matchIfMissing）。
     */
    @Getter
    @Setter
    public static class SessionCleanup {
        /** 清理开关（默认开；关则不装配定时任务 bean） */
        private boolean enabled = true;
        /** 执行间隔（默认 1h；@Scheduled fixedDelay） */
        private Duration interval = Duration.ofHours(1);
        /** 每批扫描上限（默认 500，防单次 DELETE 过大锁表） */
        private int batchSize = 500;
    }
}
