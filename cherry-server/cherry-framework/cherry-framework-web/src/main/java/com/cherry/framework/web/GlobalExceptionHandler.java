package com.cherry.framework.web;

import com.cherry.common.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

/**
 * 全局异常处理（P1 -> framework-web，§6.1）。RFC 7807 {@link ProblemDetail} 统一错误报文。
 *
 * <p>P3 收敛（§6.1）：
 * <ul>
 *   <li>{@link BusinessException} -> 4xx（status 取异常码，默认 400；detail=业务消息，code 属性回传业务码）。</li>
 *   <li>{@link MethodArgumentNotValidException}（@Valid 校验失败）-> 400 + 字段错误清单。</li>
 *   <li>{@link Exception} 兜底 -> 500；**收敏**：仅回可读消息、不回栈（栈入日志便于排查，§6.1）。</li>
 * </ul>
 * 方法级 {@code @PreAuthorize} 拒绝（{@code AccessDeniedException}）由 framework-security
 * {@code SecurityExceptionHandler}（@Order(HIGHEST_PRECEDENCE)）先于本 advice 接管、置 403，§6.1。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 业务异常 -> ProblemDetail（status 取异常码、默认 400；detail=业务消息，§6.1） */
    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusiness(BusinessException ex) {
        HttpStatus status = resolveHttpStatus(ex.status());
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setTitle(switch (status) {
            case NOT_FOUND -> "Not Found";
            case CONFLICT -> "Conflict";
            default -> "Bad Request";
        });
        problem.setDetail(ex.getMessage());
        problem.setProperty("code", ex.status());
        return problem;
    }

    /** @Valid 校验失败 -> 400 + 字段错误清单（§6.1） */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problem.setTitle("Bad Request");
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        problem.setDetail(detail.isEmpty() ? "参数校验失败" : detail);
        problem.setProperty("code", 400);
        return problem;
    }

    /** 兜底：未分类异常 -> 500（收敏：仅回可读消息、不回栈；栈入日志，§6.1） */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("未分类异常 -> 500", ex);
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        problem.setTitle("Internal Server Error");
        problem.setDetail("服务器内部错误");
        return problem;
    }

    private String formatFieldError(FieldError fe) {
        return fe.getField() + ": " + (fe.getDefaultMessage() == null ? "无效" : fe.getDefaultMessage());
    }

    private HttpStatus resolveHttpStatus(int code) {
        if (code >= 400 && code < 600) {
            try {
                return HttpStatus.valueOf(code);
            } catch (IllegalArgumentException ignored) {
                // 非标准 HTTP 码 -> 降级 400
            }
        }
        return HttpStatus.BAD_REQUEST;
    }
}
