package com.cherry.framework.api;

/**
 * token 校验结果（sealed，§4.2）。{@link UserSessionPort#validateToken(String)} 返回：
 * 有效 {@link LoginUser} 或 {@link Invalid}（携带原因）。sealed permits 编译期穷尽模式匹配，
 * 防漏分支；{@link TokenAuthFilter}（framework-security）据此映射 401 + 结构化日志/指标（§10.1）。
 *
 * <p>复合缓存（{@code auth:token}，§4.1）既存 {@code LoginUser} 亦存 {@code Invalid}；
 * redis 模式 L2 序列化须保类型（Jackson {@code @JsonTypeInfo(use=Id.NAME, property="@type")} +
 * {@code @JsonSubTypes}，**禁 {@code @class} default typing**--RCE 向量，纵 Redis 内部链路亦不留口子，
 * §4.2）。caffeine 模式存 Java 引用、无序列化。该序列化配置归 framework-security（保 framework-api 纯 Java）。
 *
 * @see LoginUser
 * @see Invalid
 */
public sealed interface TokenResult permits LoginUser, Invalid {
}
