package com.cherry.framework.web;

import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

import java.util.List;
import java.util.Locale;

/**
 * §10.5 国际化（后端主导）装配。
 *
 * <p>{@link MessageSource}：basename {@code messages}，{@code messages.properties}=中文默认、
 * {@code messages_en.properties}=英文；{@code fallbackToSystemLocale=false} -> 不支持的 locale 回退默认中文包
 * （非 JVM 系统 locale，确定性）。ProblemDetail {@code detail} 由 handler 经 MessageSource 按
 * {@code Accept-Language} 本地化下发（§10.5）。
 *
 * <p>{@link LocaleResolver}：{@link AcceptHeaderLocaleResolver}（Boot MVC 默认策略），支持 en/zh-CN，
 * 默认 zh-CN（无 Accept-Language 头或无匹配时）。locale 经 {@code LocaleContextHolder} 供 handler 取用。
 */
@AutoConfigureBefore(name = {
    "org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration",
    "org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration"
})
@AutoConfiguration
public class CherryI18nConfig {

    @Bean
    MessageSource messageSource() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    @Bean
    LocaleResolver localeResolver() {
        AcceptHeaderLocaleResolver resolver = new AcceptHeaderLocaleResolver();
        resolver.setSupportedLocales(List.of(Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE));
        resolver.setDefaultLocale(Locale.SIMPLIFIED_CHINESE);
        return resolver;
    }
}
