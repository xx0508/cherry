package com.cherry.common.exception;

/**
 * 业务异常（§6.1）。service 层业务规则违例抛出（如「角色名重复」「不能删除超管角色」「用户不存在」），
 * 经 {@code framework-web.GlobalExceptionHandler} 映射 ProblemDetail（RFC 9457）。
 *
 * <p>{@code status} 为 HTTP 状态码（默认 400；可选 404 资源不存在 / 409 冲突等 4xx），
 * 作为 ProblemDetail 的 HTTP status；{@code message}（继承自 {@link RuntimeException}）作为
 * {@code ProblemDetail.detail} 回传前端。**非敏感业务消息**、不含栈（栈仅入日志，§6.1 收敏）。
 *
 * <p>纯 JDK（common 零框架依赖，§3.1/§3.2），不引 Spring/Servlet 类型；
 * 异常类型本身不耦合 Web 层，由 GlobalExceptionHandler 单点映射为 HTTP 响应。
 */
public class BusinessException extends RuntimeException {

    private final int status;

    public BusinessException(String message) {
        this(400, message);
    }

    public BusinessException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
