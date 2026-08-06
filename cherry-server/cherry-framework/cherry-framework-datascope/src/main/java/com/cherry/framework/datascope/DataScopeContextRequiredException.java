package com.cherry.framework.datascope;

/**
 * 数据范围上下文缺失异常（§5.4 fail-closed）。
 *
 * <p>{@code DataScopeDialect.forSelectByQuery} 对单表非排除表查询时，经 {@link DataScopeResolver}
 * 取 {@code CurrentUserProvider.current()}，<b>null 即抛本异常</b>（不退化为见全量，消除 over-privilege footgun，§3.3/§5.4）。
 *
 * <p>需全量的批处理/定时经 {@code UserContextHolder.runAsSystem(()->...)} 显式 opt-in 推送
 * {@code systemScope()}（{@code dataScope=ALL} 短路，§5.4）；auth-lookup（loadForLogin/loadByUserId）由调用方
 * 推送 auth-lookup 作用域 {@code UserContext}（{@code dataScope=ALL} 短路、§16 不变量 b）。
 *
 * <p>本异常为 unchecked：数据范围是安全控制、fail-closed 应中断查询而非被业务吞掉静默放行；
 * 由 {@code GlobalExceptionHandler} 兜底转 5xx（非预期路径，正常请求期 security 提供真实 UserContext 永不 null）。
 */
public class DataScopeContextRequiredException extends RuntimeException {

    public DataScopeContextRequiredException(String message) {
        super(message);
    }
}
