package com.cherry.framework.api;

import java.util.Locale;

/**
 * refresh 轮换异常（§6.3）。{@link UserSessionPort#refresh(String)} 失败时抛出，携带原因供
 * AuthController（P3）/stub 映射 401。与 {@link Invalid} 不同：本异常用于签发失败（refresh 端点），
 * {@code Invalid} 用于校验失败（受保护端点 TokenAuthFilter）。
 *
 * <p>原因区分（§6.3）：{@link Reason#EXPIRED} refresh 自然过期（非安全事件、**不触发全踢**、前端 logout）；
 * {@link Reason#REPLAYED} CAS {@code used=0} 失配（重放/重用/已被踢，安全事件、refresh 内部已触发
 * {@link UserSessionPort#kickUser(Long)} 全踢后抛本异常）。
 */
public class TokenRefreshException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** refresh 失败原因 */
    public enum Reason {
        /** refresh 过期（expires_at < now）：401、不触发全踢（自然过期非安全事件，§6.3） */
        EXPIRED,
        /** CAS used=0 失配（重放/已被踢）：refresh 内部已 kickUser 全踢后抛、401 */
        REPLAYED
    }

    private final Reason reason;

    public TokenRefreshException(Reason reason) {
        super("refresh " + reason.name().toLowerCase(Locale.ROOT));
        this.reason = reason;
    }

    public TokenRefreshException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
