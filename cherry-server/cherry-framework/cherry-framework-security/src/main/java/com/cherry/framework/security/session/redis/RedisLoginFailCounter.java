package com.cherry.framework.security.session.redis;

import com.cherry.common.constant.CacheConstants;
import com.cherry.framework.security.login.LoginFailCounter;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

/**
 * redis 模式登录失败计数（§6.3）：{@code RedisTemplate.opsForValue().increment} 原子自增 + 首次自增设窗口 TTL。
 *
 * <p>key {@code cherry:auth:loginfail:{tenantId}:{username}}（与 caffeine 模式 Spring Cache key 同口径、经 Redis 共享）。
 * <b>原子性</b>：{@code increment} 为单命令原子（避 caffeine get-then-put 竞态致欠计绕过 captcha 升级阈值，§6.3）；
 * 首次自增（n==1）时 {@code expire} 设窗口 TTL（极小竞态：incr 后进程 crash 则无 TTL、key 永驻至下次成功登录 clear，
 * best-effort、可接受；如需严格可改 Lua 脚本，v1 不做）。
 *
 * <p>经 {@code StringRedisTemplate}（值 String 数值、INCR 原子）。
 */
public class RedisLoginFailCounter implements LoginFailCounter {

    private final StringRedisTemplate redis;

    public RedisLoginFailCounter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    private static String redisKey(String key) {
        return CacheConstants.CACHE_KEY_PREFIX + CacheConstants.LOGIN_FAIL + ":" + key;
    }

    @Override
    public int incrementAndGet(String key, Duration ttl) {
        String rk = redisKey(key);
        Long n = redis.opsForValue().increment(rk);
        if (n != null && n == 1L) {
            redis.expire(rk, ttl);   // 首次自增设窗口 TTL
        }
        return n == null ? 1 : n.intValue();
    }

    @Override
    public int get(String key) {
        String v = redis.opsForValue().get(redisKey(key));
        if (v == null) {
            return 0;
        }
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return 0;   // 异常值视作 0（不应发生）
        }
    }

    @Override
    public void clear(String key) {
        redis.delete(redisKey(key));
    }
}
