package com.cherry.common.exception;

import com.cherry.common.core.ResultCode;

/**
 * 业务异常（§6.1/§10.5）。service 层业务规则违例抛出，经 {@code framework-web.GlobalExceptionHandler}
 * 映射 ProblemDetail（RFC 9457）。
 *
 * <p>两态构造（§10.5 本地化）：
 * <ul>
 *   <li><b>i18n 态</b>（推荐）：{@code new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app")}
 *       -- 携 {@link ResultCode} + 消息键 + 参数，{@code detail} 由后端 {@code MessageSource} 按
 *       {@code Accept-Language} 本地化下发。参数为 {@code Object[]}：{@code String} 参数先经消息键解析
 *       （如 {@code "entity.app"} -> 「应用」/「App」）、非消息键字符串原样透传（如排序字段名），由
 *       {@code GlobalExceptionHandler} 解析。</li>
 *   <li><b>legacy 态</b>（兼容）：{@code new BusinessException(404, "应用不存在")} -- 原文消息，{@code detail}
 *       原样回传（不本地化）；仍携按状态解析的 {@link ResultCode} 供 {@code type}/{@code code} 映射。</li>
 * </ul>
 *
 * <p>{@code status()}（HTTP 状态）取 {@code resultCode.httpStatus()}；{@code resultCode()} 供 handler 置
 * {@code ProblemDetail.type}/{@code code}。**非敏感业务消息**、不含栈（栈仅入日志，§6.1 收敏）。
 *
 * <p>纯 JDK（common 零框架依赖，§3.1/§3.2），不引 Spring/Servlet 类型；异常类型本身不耦合 Web 层，
 * 由 GlobalExceptionHandler 单点映射为 HTTP 响应。
 */
public class BusinessException extends RuntimeException {

    private final ResultCode resultCode;
    /** 消息键（i18n 态非 null；legacy 态 null -> detail 用原文消息）。 */
    private final String messageKey;
    /** 消息参数（i18n 态可 null；handler 解析 String 参数为消息键+字面回退）。 */
    private final Object[] args;

    /** i18n 态：{@code ResultCode} + 自定义消息键 + 参数（业务模块扩展码段，§10.5）。 */
    public BusinessException(ResultCode resultCode, String messageKey, Object... args) {
        super(messageKey);
        this.resultCode = resultCode;
        this.messageKey = messageKey;
        this.args = args;
    }

    /** i18n 态：{@code ResultCode} + 其默认消息键 + 参数。 */
    public BusinessException(ResultCode resultCode, Object... args) {
        this(resultCode, resultCode.messageKey(), args);
    }

    /** legacy 态：原文消息，按 HTTP 状态解析 {@code ResultCode}（detail 原样回传、不本地化）。 */
    public BusinessException(int status, String message) {
        super(message);
        this.resultCode = ResultCode.fromHttpStatus(status);
        this.messageKey = null;
        this.args = null;
    }

    /** legacy 态：原文消息，默认 400（detail 原样回传、不本地化）。 */
    public BusinessException(String message) {
        this(400, message);
    }

    public ResultCode resultCode() {
        return resultCode;
    }

    /** 消息键（i18n 态非 null；null 表示 legacy 原文态）。 */
    public String messageKey() {
        return messageKey;
    }

    public Object[] args() {
        return args;
    }

    /** 是否 i18n 态（handler 据此决定 {@code detail} 走 MessageSource 还是原文）。 */
    public boolean hasI18n() {
        return messageKey != null;
    }

    /** HTTP 状态码（取 {@code resultCode.httpStatus()}）。 */
    public int status() {
        return resultCode.httpStatus();
    }
}
