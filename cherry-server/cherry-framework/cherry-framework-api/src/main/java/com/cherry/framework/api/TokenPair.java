package com.cherry.framework.api;

import java.time.Instant;

/**
 * 登录/刷新签发结果（§6.3）。<b>端口内部载体、非响应体 DTO</b>：AuthController（P3 cherry-system）拆分--
 * accessToken -> 响应体（前端内存 Pinia 存储）、refreshToken -> httpOnly {@code Set-Cookie}（防 XSS 窃取），
 * 故响应体仅 access+expires、refresh 不入体（勿直接序列化本 record 为响应体致 refresh 泄漏，§6.3）。
 *
 * @param accessToken  access token 串（=Bearer 值=sys_token.token_id，2h 寿命）
 * @param refreshToken refresh token 串（=sys_refresh_token.refresh_id，7d 寿命；仅 cookie 传递）
 * @param expiresAt    access 过期绝对时刻（UTC，响应体 expires 字段）
 */
public record TokenPair(
        String accessToken,
        String refreshToken,
        Instant expiresAt
) {
}
