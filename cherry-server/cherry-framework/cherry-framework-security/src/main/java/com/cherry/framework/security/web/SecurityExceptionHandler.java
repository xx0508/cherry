package com.cherry.framework.security.web;

import com.cherry.common.core.ResultCode;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.util.Locale;

/**
 * 安全异常处理（§6.1/§10.5）：方法级 {@code @PreAuthorize} 拒绝 -> 403（ProblemDetail 本地化）。
 *
 * <p>{@code @PreAuthorize} 拒绝抛 {@link org.springframework.security.authorization.AuthorizationDeniedException}
 * （{@code extends} {@link AccessDeniedException}），经 DispatcherServlet 的 @ControllerAdvice 解析。
 *
 * <p><b>{@link Order}({@link Ordered#HIGHEST_PRECEDENCE}) 必需</b>：ExceptionHandlerExceptionResolver 按 @Order
 * 逐个咨询 @ControllerAdvice，首个匹配方法即胜出（非跨 advice 取最具体类型）。framework-web 的
 * {@code GlobalExceptionHandler} 兜底 {@code Exception}->500 会先于本 advice 命中 AuthorizationDeniedException，
 * 故本 advice 须高优先级先咨询，方令 {@link AccessDeniedException} 接管、免被 500 误吞。
 *
 * <p>置 framework-security（非 framework-web）：{@code AccessDeniedException} 属 spring-security-core，
 * framework-web 无 security 依赖（§3.1 DAG：web -> api/common，不引 security），安全异常归 security 自处理。
 * 本地化经 {@link MessageSource}（spring-context，经 framework-core 传递可用；无 framework-web 依赖）。
 * 过滤器级 AccessDeniedException 由 {@link SecurityConfig} 的 accessDeniedHandler 先于 DispatcherServlet 拦截，
 * 不达本 advice；本 advice 专责方法级 @PreAuthorize。
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityExceptionHandler {

    private final MessageSource messageSource;

    public SecurityExceptionHandler(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    /** @PreAuthorize 拒绝 / 方法级权限不足 -> 403（ProblemDetail 本地化，§6.1/§10.5） */
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        ResultCode rc = ResultCode.FORBIDDEN;
        Locale locale = LocaleContextHolder.getLocale();
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.FORBIDDEN);
        problem.setType(URI.create(rc.type()));
        problem.setTitle(messageSource.getMessage(rc.titleKey(), null, rc.titleKey(), locale));
        problem.setDetail(messageSource.getMessage(rc.messageKey(), null, rc.messageKey(), locale));
        problem.setProperty("code", rc.code());
        return problem;
    }
}
