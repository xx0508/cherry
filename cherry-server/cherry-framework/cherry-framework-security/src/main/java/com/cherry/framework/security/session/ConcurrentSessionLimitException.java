package com.cherry.framework.security.session;

/**
 * 并发会话上限拒绝（§6.2 {@code concurrentSessionPolicy=REJECT_NEW}）：该用户活跃会话已达上限且策略为拒登，
 * 拒绝签发新 token（KICK_OLDEST 策略不会抛本异常，改为踢最老会话后续签）。
 *
 * <p>调方（如 login 控制器）应映射为 409 Conflict（会话占用）。
 */
public class ConcurrentSessionLimitException extends RuntimeException {

    public ConcurrentSessionLimitException(Long userId, int limit) {
        super("用户 " + userId + " 活跃会话已达上限 " + limit + "（策略 REJECT_NEW，拒登，§6.2）");
    }
}
