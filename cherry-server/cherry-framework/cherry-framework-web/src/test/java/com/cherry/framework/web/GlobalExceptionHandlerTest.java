package com.cherry.framework.web;

import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link GlobalExceptionHandler} ProblemDetail 映射断言（P11 §10.5/§8）。CI-tier：纯 handler 直调 +
 * spring-context（ResourceBundleMessageSource）、不启 web 上下文、不依赖 MySQL。
 *
 * <p>locale 经 {@link LocaleContextHolder} 显式置（与请求期 DispatcherServlet 置 locale 同口径），
 * 断言 {@code type}/{@code title}/{@code detail}/{@code code} 按 {@code ResultCode} + {@code Accept-Language} 映射。
 *
 * <p>覆盖：i18n 态 detail 本地化（zh/en）+ 参数解析；legacy 态原文 detail；字段级校验 errors 数组；
 * 兜底 500 收敏（不回栈）。
 */
class GlobalExceptionHandlerTest {

    private static GlobalExceptionHandler handler;

    @BeforeAll
    static void setUpHandler() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        handler = new GlobalExceptionHandler(new MessageResolver(source));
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
    void businessException_i18n_zh_localizesDetailAndTitle() {
        LocaleContextHolder.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
        BusinessException ex = new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app");

        ProblemDetail pd = handler.handleBusiness(ex);

        assertThat(pd.getStatus()).isEqualTo(404);
        assertThat(pd.getType()).isEqualTo(URI.create("https://docs.cherry.io/errors#not-found"));
        assertThat(pd.getTitle()).isEqualTo("资源不存在");
        assertThat(pd.getDetail()).isEqualTo("应用不存在");
        assertThat(pd.getProperties().get("code")).isEqualTo(404);
    }

    @Test
    void businessException_i18n_en_localizesDetailAndTitle() {
        LocaleContextHolder.setLocale(java.util.Locale.ENGLISH);
        BusinessException ex = new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app");

        ProblemDetail pd = handler.handleBusiness(ex);

        assertThat(pd.getStatus()).isEqualTo(404);
        assertThat(pd.getTitle()).isEqualTo("Not Found");
        assertThat(pd.getDetail()).isEqualTo("Application not found");
        assertThat(pd.getProperties().get("code")).isEqualTo(404);
    }

    @Test
    void businessException_i18n_args_stringArgLocalizedNonStringPassthrough() {
        LocaleContextHolder.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
        // entity.user -> 用户（键解析）；42L 原样透传 -> 用户不存在: 42
        BusinessException ex = new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity.id", "entity.user", 42L);

        ProblemDetail pd = handler.handleBusiness(ex);

        assertThat(pd.getStatus()).isEqualTo(404);
        assertThat(pd.getDetail()).isEqualTo("用户不存在: 42");
    }

    @Test
    void businessException_businessViolation_withRoleKeyArg() {
        LocaleContextHolder.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
        BusinessException ex = new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.super-admin-role-key-forbidden", "admin");

        ProblemDetail pd = handler.handleBusiness(ex);

        assertThat(pd.getStatus()).isEqualTo(422);
        assertThat(pd.getType()).isEqualTo(URI.create("https://docs.cherry.io/errors#business-violation"));
        assertThat(pd.getDetail()).isEqualTo("非平台租户不能使用超管角色键「admin」");
        assertThat(pd.getProperties().get("code")).isEqualTo(422);
    }

    @Test
    void businessException_legacyState_rawMessageDetail() {
        LocaleContextHolder.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
        // legacy 态：原文消息、detail 原样回传（不本地化）；resultCode 按 404 解析（NOT_FOUND）
        BusinessException ex = new BusinessException(404, "raw not-found message");

        ProblemDetail pd = handler.handleBusiness(ex);

        assertThat(pd.getStatus()).isEqualTo(404);
        assertThat(pd.getDetail()).isEqualTo("raw not-found message");
        assertThat(pd.getProperties().get("code")).isEqualTo(404);
        // title 仍本地化（按 ResultCode.titleKey）
        assertThat(pd.getTitle()).isEqualTo("资源不存在");
    }

    @Test
    void validationException_fieldErrorsArrayWithCode() {
        LocaleContextHolder.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
        Dto target = new Dto();
        target.setName("");
        BeanPropertyBindingResult br = new BeanPropertyBindingResult(target, "dto");
        br.rejectValue("name", "NotBlank", null, "must not be blank");
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(null, br);

        ProblemDetail pd = handler.handleValidation(ex);

        assertThat(pd.getStatus()).isEqualTo(400);
        assertThat(pd.getType()).isEqualTo(URI.create("https://docs.cherry.io/errors#validation-failed"));
        assertThat(pd.getProperties().get("code")).isEqualTo(400);
        assertThat(pd.getTitle()).isEqualTo("参数校验失败");

        @SuppressWarnings("unchecked")
        List<GlobalExceptionHandler.FieldErrorInfo> errors =
                (List<GlobalExceptionHandler.FieldErrorInfo>) pd.getProperties().get("errors");
        assertThat(errors).hasSize(1);
        assertThat(errors.get(0).field()).isEqualTo("name");
        assertThat(errors.get(0).code()).isEqualTo("NotBlank");
        assertThat(errors.get(0).rejectedValue()).isEqualTo("");
    }

    @Test
    void unexpectedException_500_sanitizedNoStack() {
        LocaleContextHolder.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
        ProblemDetail pd = handler.handleUnexpected(new RuntimeException("sensitive internals"));

        assertThat(pd.getStatus()).isEqualTo(500);
        assertThat(pd.getType()).isEqualTo(URI.create("https://docs.cherry.io/errors#internal-error"));
        assertThat(pd.getProperties().get("code")).isEqualTo(500);
        assertThat(pd.getTitle()).isEqualTo("服务器内部错误");
        // 收敏：detail 不回栈/内部细节（§6.1）
        assertThat(pd.getDetail()).isNull();
    }

    /** 校验目标 bean（须有标准 JavaBean getter 供 BeanPropertyBindingResult 读 rejectedValue）。 */
    public static class Dto {
        private String name;
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }
}
