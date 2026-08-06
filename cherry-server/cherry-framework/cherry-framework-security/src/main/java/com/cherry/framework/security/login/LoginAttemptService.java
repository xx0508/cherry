package com.cherry.framework.security.login;

import org.springframework.stereotype.Component;

import com.cherry.framework.security.CherrySecurityProperties;

/**
 * 登录失败计数服务（§6.3 渐进摩擦）：超 {@code cherry.security.login-fail-threshold}（默认 5）次失败后
 * 强制要求 captcha（非硬锁，避账号 DoS），成功即清零。窗口 = {@code cherry.security.login-fail-window}（默认 15min）。
 *
 * <p>计数 key = {@code {tenantId}:{username}}（按租户隔离），存于 {@link com.cherry.common.constant.CacheConstants#LOGIN_FAIL}；
 * 原子自增/TTL 由 {@link LoginFailCounter} 按缓存模式分叉承载（caffeine Caffeine 原生 map / redis RedisTemplate）。
 *
 * <p>仅记录「密码错」类失败（用户名存在但密码不符）；用户名不存在不计数（防枚举 + 避对不存在账号刷 captcha）。
 */
@Component
public class LoginAttemptService {

    private final LoginFailCounter counter;
    private final CherrySecurityProperties properties;

    public LoginAttemptService(LoginFailCounter counter, CherrySecurityProperties properties) {
        this.counter = counter;
        this.properties = properties;
    }

    /** 记录一次登录失败（密码错），返回自增后计数。 */
    public int recordFailure(Long tenantId, String username) {
        return counter.incrementAndGet(key(tenantId, username), properties.getLoginFailWindow());
    }

    /** 当前是否需强制 captcha（失败计数 >= 阈值）。 */
    public boolean requiresCaptcha(Long tenantId, String username) {
        return counter.get(key(tenantId, username)) >= properties.getLoginFailThreshold();
    }

    /** 登录成功后清零（evict）。 */
    public void clearOnSuccess(Long tenantId, String username) {
        counter.clear(key(tenantId, username));
    }

    /** 管理员解锁（§8 {@code monitor:logininfor:unlock} reset-fail）：清登录失败计数（同 clearOnSuccess 口径，非登录成功触发）。 */
    public void reset(Long tenantId, String username) {
        counter.clear(key(tenantId, username));
    }

    private String key(Long tenantId, String username) {
        return tenantId + ":" + username;
    }
}
