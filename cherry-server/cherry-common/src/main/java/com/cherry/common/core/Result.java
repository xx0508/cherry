package com.cherry.common.core;

/**
 * 统一成功响应体（§8）。**仅成功 200**：错误统一走 ProblemDetail（RFC 9457），故本 record 恒 {@code code=200}。
 * void 操作返 {@code Result<Void>}（200 + 空 data，非 204，§8）。
 *
 * <p>纯 JDK（common 零框架依赖，§3.1/§3.2 ArchUnit 强制）；不引 Spring 序列化注解，
 * Jackson 对 record 的自动序列化（constructor + accessor）即满足响应体需要。
 *
 * @param code 状态码（恒 200；错误走 ProblemDetail）
 * @param msg  可读消息
 * @param data 业务数据（void 为 null）
 */
public record Result<T>(int code, String msg, T data) {

    private static final int SUCCESS_CODE = 200;
    private static final String SUCCESS_MSG = "操作成功";

    public static <T> Result<T> ok() {
        return new Result<>(SUCCESS_CODE, SUCCESS_MSG, null);
    }

    public static <T> Result<T> ok(T data) {
        return new Result<>(SUCCESS_CODE, SUCCESS_MSG, data);
    }

    public static <T> Result<T> ok(String msg, T data) {
        return new Result<>(SUCCESS_CODE, msg, data);
    }
}
