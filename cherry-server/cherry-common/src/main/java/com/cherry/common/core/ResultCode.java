package com.cherry.common.core;

/**
 * 统一错误码字典（§10.5/§8）。集中维护「业务码 -> HTTP 状态 -> type URI -> 本地化消息键 -> 标题键」映射，
 * 供 {@code GlobalExceptionHandler}/{@code SecurityExceptionHandler} 单点映射 ProblemDetail（RFC 9457）。
 *
 * <p>纯 JDK（common 零框架依赖，§3.1/§3.2 ArchUnit 强制）；不引 Spring/Servlet 类型。
 * {@code code} 作业务码置 {@code ProblemDetail} 扩展属性 {@code code}（int，前端 {@code ApiError.code}
 * 按码查自身 i18n 字典兜底，§9/§10.5）；{@code httpStatus} 为 HTTP 响应状态码（§8 映射约定：认证 401、
 * 鉴权 403、资源不存在 404、参数校验 400、乐观锁冲突 409、业务规则违反 422、限流 429、其余 500）；
 * {@code type} 为 {@code ProblemDetail.type}（URI，§8）；{@code messageKey} 为后端 {@code MessageSource}
 * 消息键（按 {@code Accept-Language} 本地化 {@code detail}，§10.5「后端主导」）；{@code titleKey} 为
 * {@code ProblemDetail.title} 短摘要消息键（RFC 9457，本地化）。
 *
 * <p>{@code code} 对齐 {@code httpStatus}（HTTP 码即业务码）：错误 {@code detail} 恒本地化下发（前端直渲染），
 * 区分同 HTTP 码的不同业务错（如 409 乐观锁 vs 409 重复提交）由 {@code type} URI + 本地化 {@code detail}
 * 承担；业务模块扩展码段经 {@code BusinessException(ResultCode, messageKey, args)} 携自定义消息键（§10.5）。
 *
 * <p>映射表集中维护、可测（§11）。
 */
public enum ResultCode {

    /** 成功（{@code Result<T>} 恒 200，§8；不进 ProblemDetail，titleKey 仅占位）。 */
    SUCCESS(200, 200, "https://docs.cherry.io/errors#success", "result.success", "result.success"),

    /** 通用参数错误（400）。 */
    BAD_REQUEST(400, 400, "https://docs.cherry.io/errors#bad-request", "error.bad-request", "title.bad-request"),
    /** Bean Validation 校验失败（400，字段级错误经 {@code errors} 扩展属性下发，§8）。 */
    VALIDATION_FAILED(400, 400, "https://docs.cherry.io/errors#validation-failed", "error.validation-failed", "title.validation-failed"),

    /** 未认证 / 登录已过期（401）。 */
    UNAUTHORIZED(401, 401, "https://docs.cherry.io/errors#unauthorized", "error.unauthorized", "title.unauthorized"),
    /** 鉴权拒绝 / 权限不足（403）。 */
    FORBIDDEN(403, 403, "https://docs.cherry.io/errors#forbidden", "error.forbidden", "title.forbidden"),

    /** 资源不存在（404）。 */
    NOT_FOUND(404, 404, "https://docs.cherry.io/errors#not-found", "error.not-found", "title.not-found"),

    /** 通用冲突（409）。 */
    CONFLICT(409, 409, "https://docs.cherry.io/errors#conflict", "error.conflict", "title.conflict"),
    /** 乐观锁冲突（409，§5.1 affected=0 -> 409）。 */
    OPTIMISTIC_LOCK_CONFLICT(409, 409, "https://docs.cherry.io/errors#optimistic-lock", "error.optimistic-lock", "title.conflict"),
    /** 幂等键重复提交（409，§10.3）。 */
    DUPLICATE_SUBMISSION(409, 409, "https://docs.cherry.io/errors#duplicate-submission", "error.duplicate-submission", "title.conflict"),

    /** 业务规则违反（422，§8 业务规则违反默认 422）。 */
    BUSINESS_VIOLATION(422, 422, "https://docs.cherry.io/errors#business-violation", "error.business-violation", "title.business-violation"),

    /** 限流（429 + Retry-After，§8/§10.4）。 */
    TOO_MANY_REQUESTS(429, 429, "https://docs.cherry.io/errors#too-many-requests", "error.too-many-requests", "title.too-many-requests"),

    /** 服务器内部错误（500，收敏：仅回可读消息、不回栈，§6.1）。 */
    INTERNAL_ERROR(500, 500, "https://docs.cherry.io/errors#internal-error", "error.internal", "title.internal");

    private final int code;
    private final int httpStatus;
    private final String type;
    private final String messageKey;
    private final String titleKey;

    ResultCode(int code, int httpStatus, String type, String messageKey, String titleKey) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.type = type;
        this.messageKey = messageKey;
        this.titleKey = titleKey;
    }

    /** 业务码（置 {@code ProblemDetail} 扩展属性 {@code code}，前端 i18n 兜底，§10.5）。 */
    public int code() {
        return code;
    }

    /** HTTP 状态码（§8 映射约定）。 */
    public int httpStatus() {
        return httpStatus;
    }

    /** {@code ProblemDetail.type}（URI，§8）。 */
    public String type() {
        return type;
    }

    /** 后端 {@code MessageSource} 消息键（本地化 {@code detail}，§10.5）。 */
    public String messageKey() {
        return messageKey;
    }

    /** {@code ProblemDetail.title} 消息键（短摘要，本地化，RFC 9457）。 */
    public String titleKey() {
        return titleKey;
    }

    /** 按 HTTP 状态码解析通用 {@link ResultCode}（未匹配降级 {@link #BAD_REQUEST}，5xx -> {@link #INTERNAL_ERROR}）。 */
    public static ResultCode fromHttpStatus(int httpStatus) {
        for (ResultCode rc : values()) {
            if (rc.httpStatus == httpStatus && rc != VALIDATION_FAILED
                    && rc != OPTIMISTIC_LOCK_CONFLICT && rc != DUPLICATE_SUBMISSION) {
                // 跳过细粒度码（VALIDATION/OPTIMISTIC_LOCK/DUPLICATE），取通用码（BAD_REQUEST/CONFLICT）
                return rc;
            }
        }
        if (httpStatus >= 500 && httpStatus < 600) {
            return INTERNAL_ERROR;
        }
        return BAD_REQUEST;
    }
}
