package com.cherry.framework.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link MessageResolver} 本地化断言（P11 §10.5）。CI-tier：纯 JDK + spring-context（ResourceBundleMessageSource）、
 * 不启 web 上下文、不依赖 MySQL。
 *
 * <p>核心性质（§10.5「后端主导」）：
 * <ul>
 *   <li>同消息键按 {@code Locale} 下发不同语言（zh 默认包 / en 包）。</li>
 *   <li>{@code String} 参数先作消息键解析（{@code entity.app} -> 应用/App）、非键字面透传（排序字段名）。</li>
 *   <li>键缺失回退键名本身（不抛错，保可读）。</li>
 *   <li>无 locale 重载取 {@link LocaleContextHolder}（handler 取请求 locale 的同口径）。</li>
 * </ul>
 */
class MessageResolverTest {

    private static MessageResolver resolver;

    @BeforeAll
    static void setUpResolver() {
        // 同 CherryI18nConfig 装配（basename messages / UTF-8 / fallbackToSystemLocale=false -> 不支持 locale 回退默认中文包）
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        resolver = new MessageResolver(source);
    }

    @BeforeEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @AfterEach
    void clearLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    void entityNotFound_zhVsEn() {
        assertThat(resolver.resolve("error.not-found.entity", new Object[]{"entity.app"}, Locale.SIMPLIFIED_CHINESE))
                .isEqualTo("应用不存在");
        assertThat(resolver.resolve("error.not-found.entity", new Object[]{"entity.app"}, Locale.ENGLISH))
                .isEqualTo("Application not found");
    }

    @Test
    void entityNotFoundWithId_stringArgLocalized_nonStringArgPassthrough() {
        // "entity.user" -> 用户（消息键解析）；42L 非字符串原样透传 -> 用户不存在: 42
        assertThat(resolver.resolve("error.not-found.entity.id", new Object[]{"entity.user", 42L}, Locale.SIMPLIFIED_CHINESE))
                .isEqualTo("用户不存在: 42");
        assertThat(resolver.resolve("error.not-found.entity.id", new Object[]{"entity.user", 42L}, Locale.ENGLISH))
                .isEqualTo("User not found: 42");
    }

    @Test
    void sortFieldArg_nonKeyLiteral_passthrough() {
        // "create_time" 非消息键 -> 原样透传（不本地化），与实体名键解析区分
        assertThat(resolver.resolve("error.illegal-sort-field", new Object[]{"create_time"}, Locale.SIMPLIFIED_CHINESE))
                .isEqualTo("非法排序字段: create_time");
        assertThat(resolver.resolve("error.illegal-sort-field", new Object[]{"create_time"}, Locale.ENGLISH))
                .isEqualTo("Illegal sort field: create_time");
    }

    @Test
    void forbiddenRoleKey_stringArgLocalized() {
        // "admin" 非消息键 -> 原样透传插值 {0}
        assertThat(resolver.resolve("error.super-admin-role-key-forbidden", new Object[]{"admin"}, Locale.SIMPLIFIED_CHINESE))
                .isEqualTo("非平台租户不能使用超管角色键「admin」");
        assertThat(resolver.resolve("error.super-admin-role-key-forbidden", new Object[]{"admin"}, Locale.ENGLISH))
                .isEqualTo("Non-platform tenant cannot use super admin role key \"admin\"");
    }

    @Test
    void unknownLocale_fallsBackToDefaultBundle() {
        // fallbackToSystemLocale=false：fr 无对应包 -> 回退默认中文包（非 JVM 系统 locale，确定性）
        assertThat(resolver.resolve("error.not-found.entity", new Object[]{"entity.app"}, Locale.FRANCE))
                .isEqualTo("应用不存在");
    }

    @Test
    void missingKey_fallsBackToKeyItself() {
        assertThat(resolver.resolve("error.does-not-exist", null, Locale.ENGLISH))
                .isEqualTo("error.does-not-exist");
    }

    @Test
    void noLocaleOverload_readsLocaleContextHolder() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        assertThat(resolver.resolve("error.unauthorized", null)).isEqualTo("Unauthorized: authentication required or session expired");
        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
        assertThat(resolver.resolve("error.unauthorized", null)).isEqualTo("未认证或登录已过期");
    }

    @Test
    void nullArgs_resolvedAsNull() {
        // args=null -> MessageSource 接 null 参数数组（无占位符消息直接回原文）
        assertThat(resolver.resolve("error.optimistic-lock", null, Locale.SIMPLIFIED_CHINESE))
                .isEqualTo("数据已变更，请刷新后重试");
    }
}
