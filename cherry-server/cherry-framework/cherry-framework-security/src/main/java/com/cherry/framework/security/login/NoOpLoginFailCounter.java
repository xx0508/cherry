package com.cherry.framework.security.login;

import java.time.Duration;

/**
 * none 模式登录失败计数（§4.1 安全退化）：不计数（恒返回 0），captcha 升级失效。
 *
 * <p>none 模式仅限测试/调试（{@code framework-cache} 的 {@code NoOpCacheManager} 已被 prod 守卫拒启，§4.1），
 * 此处与之间口径：loginfail 不计数 -> 失败 N 次后不强制 captcha。生产环境（caffeine/redis）不会落到本实现。
 */
public class NoOpLoginFailCounter implements LoginFailCounter {

    @Override
    public int incrementAndGet(String key, Duration ttl) {
        return 0;
    }

    @Override
    public int get(String key) {
        return 0;
    }

    @Override
    public void clear(String key) {
        // no-op
    }
}
