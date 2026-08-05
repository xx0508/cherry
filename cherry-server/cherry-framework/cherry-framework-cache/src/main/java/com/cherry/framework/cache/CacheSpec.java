package com.cherry.framework.cache;

import java.time.Duration;

/**
 * 业务缓存 TTL 贡献（§4.1）。业务模块（P3 {@code cherry-system} 的 dict/config）自贡献 {@link CacheSpec} bean，
 * framework-cache 收集并按名注册到对应后端（caffeine {@code local-only} / redis）。framework-cache **不感知业务**
 * （不引用 dict/config），仅收集 {@code CacheSpec(name, ttl)} 注册自身 5 框架缓存之外的具名缓存。
 *
 * <p>v1 仅 {@code name + ttl}；{@code local-only} 标记（redis 模式仍本地、不进 L2 共享）留后扩展（dict/config 本地、
 * openapi:credential 非本地，§4.1）。P2a 无业务贡献者（cherry-system 未落地），收集列表为空。
 *
 * @param name 缓存名（如 {@code "dict"}；对应 {@code cacheManager.getCache(name)}）
 * @param ttl  过期时长（expireAfterWrite；兜底由 framework-cache 默认 TTL 1h，§4.1）
 */
public record CacheSpec(String name, Duration ttl) {
}
