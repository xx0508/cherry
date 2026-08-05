package com.cherry.framework.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理（P1 -> framework-web，§6.1）。RFC 7807 {@link ProblemDetail} 统一错误报文。
 *
 * <p>P1 最小骨架：兜底 500（detail 回传 message，dev 便利）；P3 起补
 * {@code BusinessException}->业务码/4xx、校验异常->400、权限->403、乐观锁->409 等分类（§6.1）。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 兜底：未分类异常 -> 500（P3 收敛敏感栈信息、仅回业务码+可读消息） */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        problem.setTitle("Internal Server Error");
        problem.setDetail(ex.getMessage());
        return problem;
    }
}
