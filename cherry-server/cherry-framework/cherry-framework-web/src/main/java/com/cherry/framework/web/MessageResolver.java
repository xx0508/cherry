package com.cherry.framework.web;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * §10.5 消息解析器：ProblemDetail {@code detail} 本地化。
 *
 * <p>{@code resolve(messageKey, args)} 经 {@link MessageSource} 按当前请求 locale（{@link LocaleContextHolder}）
 * 解析。**参数（args）解析**：每个 {@code String} 参数先尝试作消息键解析（如 {@code "entity.app"} -> 「应用」/「App」）、
 * 非消息键字符串原样透传（如排序字段名 {@code "create_time"}），实现实体名等可复用参数的本地化（§10.5）。
 * 键缺失时回退键名本身（不抛错，保可读）。
 */
@Component
public class MessageResolver {

    private final MessageSource messageSource;

    public MessageResolver(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    /** 按当前请求 locale 解析消息键 + 参数（String 参数先经消息键解析、非键字面透传）。 */
    public String resolve(String messageKey, Object[] args) {
        return resolve(messageKey, args, LocaleContextHolder.getLocale());
    }

    /** 按指定 locale 解析（测试用）。 */
    public String resolve(String messageKey, Object[] args, Locale locale) {
        Object[] resolvedArgs = resolveArgs(args, locale);
        return messageSource.getMessage(messageKey, resolvedArgs, messageKey, locale);
    }

    private Object[] resolveArgs(Object[] args, Locale locale) {
        if (args == null || args.length == 0) {
            return null;
        }
        Object[] resolved = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg instanceof String s) {
                // String 参数：先尝试作消息键解析、非键则原样透传（defaultMessage=arg 即回退本身）
                resolved[i] = messageSource.getMessage(s, null, s, locale);
            } else {
                resolved[i] = arg;
            }
        }
        return resolved;
    }
}
