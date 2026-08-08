package com.cherry.framework.web;

import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.api.TokenRefreshException;
import jakarta.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 全局异常处理（P1 -> framework-web，§6.1/§10.5）。RFC 9457 {@link ProblemDetail} 统一错误报文。
 *
 * <p>P11（§10.5 全局错误码与 i18n）：
 * <ul>
 *   <li>{@link BusinessException} -> {@code ResultCode} 映射 ProblemDetail：{@code type}=URI、{@code title}/{@code detail}
 *       经 {@link MessageResolver} 按 {@code Accept-Language} 本地化、{@code code}=业务码扩展属性。i18n 态走
 *       {@code MessageSource}（消息键+参数），legacy 态用原文消息（兼容）。</li>
 *   <li>{@link MethodArgumentNotValidException}（@Valid 校验失败）-> 400 + 字段错误清单（{@code errors} 数组：
 *       {@code field}/{@code code}/{@code rejectedValue}，§8/§10.5 字段级携 code）。</li>
 *   <li>{@link Exception} 兜底 -> 500；**收敏**：仅回本地化可读消息、不回栈（栈入日志便于排查，§6.1）。</li>
 * </ul>
 * 方法级 {@code @PreAuthorize} 拒绝（{@code AccessDeniedException}）由 framework-security
 * {@code SecurityExceptionHandler}（@Order(HIGHEST_PRECEDENCE)）先于本 advice 接管、置 403，§6.1。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final MessageResolver messageResolver;

    public GlobalExceptionHandler(MessageResolver messageResolver) {
        this.messageResolver = messageResolver;
    }

    /** 业务异常 -> ProblemDetail（ResultCode 映射 type/title/code；detail 本地化或原文，§10.5） */
    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusiness(BusinessException ex) {
        ResultCode rc = ex.resultCode();
        HttpStatus status = resolveHttpStatus(rc.httpStatus());
        ProblemDetail problem = ProblemDetail.forStatus(status);
        applyResultCode(problem, rc);
        problem.setDetail(ex.hasI18n()
                ? messageResolver.resolve(ex.messageKey(), ex.args())
                : ex.getMessage());
        return problem;
    }

    /** @Valid 校验失败 -> 400 + 字段错误清单（errors 数组 field/code/rejectedValue，§8/§10.5） */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        ResultCode rc = ResultCode.VALIDATION_FAILED;
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        applyResultCode(problem, rc);
        List<FieldErrorInfo> errors = new ArrayList<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errors.add(new FieldErrorInfo(fe.getField(), fe.getCode(), fe.getRejectedValue()));
        }
        problem.setProperty("errors", errors);
        return problem;
    }

    /** refresh 轮换失败 -> 401（§6.3：EXPIRED 自然过期不触发全踢、REPLAYED 内部已 kick 后抛；不细化泄漏原因） */
    @ExceptionHandler(TokenRefreshException.class)
    public ProblemDetail handleTokenRefresh(TokenRefreshException ex) {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.UNAUTHORIZED);
        applyResultCode(problem, ResultCode.UNAUTHORIZED);
        problem.setDetail(messageResolver.resolve(ResultCode.UNAUTHORIZED.messageKey(), null));
        return problem;
    }

    /** 兜底：未分类异常 -> 500（收敏：仅回本地化可读消息、不回栈；栈入日志，§6.1） */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("未分类异常 -> 500", ex);
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        applyResultCode(problem, ResultCode.INTERNAL_ERROR);
        return problem;
    }

    /** 置 ProblemDetail 的 type/title/code（按 ResultCode + 当前 locale 本地化 title，§10.5）。 */
    private void applyResultCode(ProblemDetail problem, ResultCode rc) {
        problem.setType(URI.create(rc.type()));
        Locale locale = LocaleContextHolder.getLocale();
        problem.setTitle(messageResolver.resolve(rc.titleKey(), null, locale));
        problem.setProperty("code", rc.code());
    }

    private HttpStatus resolveHttpStatus(int httpStatus) {
        if (httpStatus >= 400 && httpStatus < 600) {
            try {
                return HttpStatus.valueOf(httpStatus);
            } catch (IllegalArgumentException ignored) {
                // 非标准 HTTP 码 -> 降级 400
            }
        }
        return HttpStatus.BAD_REQUEST;
    }

    /** 字段级校验错误（§8：携 field/code/rejectedValue，前端按 code 查自身 i18n 字典渲染，§10.5）。 */
    public record FieldErrorInfo(String field, @Nullable String code, @Nullable Object rejectedValue) {
    }
}
