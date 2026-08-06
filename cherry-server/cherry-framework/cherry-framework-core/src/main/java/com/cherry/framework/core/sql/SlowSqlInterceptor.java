package com.cherry.framework.core.sql;

import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 慢 SQL 日志拦截器（§10.1）。MyBatis {@link Interceptor}（经 MyBatis-Spring 自动注册 @Component Interceptor bean），
 * 计时 {@link Executor#query}/{@code update} 执行，超过阈值（默认 500ms、{@code cherry.slow-sql.threshold-ms} 可配）
 * 记 WARN + SQL id + 耗时，便于性能排查。
 *
 * <p>SQL 取 {@link BoundSql#getSql()}（参数化 {@code ?} 占位、**不含参数值**，避敏感数据进日志，§10.1 收敏）。
 * 只读计时、不改写执行结果，对 Flex 租户/数据范围无干扰。
 */
@Component
@Intercepts({
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class, CacheKey.class, BoundSql.class}),
        @Signature(type = Executor.class, method = "update",
                args = {MappedStatement.class, Object.class})
})
public class SlowSqlInterceptor implements Interceptor {

    private static final Logger log = LoggerFactory.getLogger("cherry.slow-sql");

    /** 慢 SQL 阈值（毫秒；{@code cherry.slow-sql.threshold-ms}，缺省 500，§10.1） */
    private final long thresholdMs;

    public SlowSqlInterceptor(@Value("${cherry.slow-sql.threshold-ms:500}") long thresholdMs) {
        this.thresholdMs = thresholdMs;
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        Object[] args = invocation.getArgs();
        MappedStatement ms = (MappedStatement) args[0];
        Object parameter = args[1];
        long startNanos = System.nanoTime();
        try {
            return invocation.proceed();
        } finally {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
            if (elapsedMs >= thresholdMs) {
                String sql;
                try {
                    sql = ms.getBoundSql(parameter).getSql();
                } catch (Exception ex) {
                    sql = "<unavailable: " + ex.getClass().getSimpleName() + ">";
                }
                log.warn("慢 SQL [{}ms] id={} sql={}", elapsedMs, ms.getId(), sql);
            }
        }
    }
}
