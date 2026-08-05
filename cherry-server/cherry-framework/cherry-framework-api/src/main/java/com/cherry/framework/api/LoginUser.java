package com.cherry.framework.api;

import java.time.Instant;

/**
 * 登录用户主体（token 有效时的校验结果，§3.3/§4.1）。{@code auth:token} 复合缓存值=完整主体
 * （含 roles/perms/dataScope/deptIdSet），命中免查库；命中后复检 {@code expiresAt > now}
 * （§4.1 TTL 不变量、廉价内存比较、不查库），未过期才直返、过期按 {@link Invalid} 覆写缓存映射 401。
 *
 * <p>refresh 主体来源（§4.2 决议：不重载角色）：refresh 轮换复用旧 access 的 {@code LoginUser} 主体--
 * 经 {@code sys_token.refresh_id} 反查旧 tokenId -> 读 {@code auth:token:{oldTokenId}} 取旧 {@code LoginUser}
 * -> 复用其 {@link UserContext}、仅换 token 元数据（新 tokenId/refreshId/expires）组装新 {@code LoginUser}；
 * 旧缓存落空降级 {@link LoginUserLoadPort} 重载。{@link UserContext#tenantId()} 已就位（P1）。
 *
 * @param userContext 登录用户上下文（roles/perms/dataScope/deptIdSet，登录一次性载入、会话内不实时刷新，§6.3）
 * @param tokenId     access token 高熵随机串（Bearer 值、缓存/查询 key、全局唯一防枚举，§5.2）
 * @param refreshId   refresh token 串（logout 经此标 {@code used}、免 DB 反查；refresh 轮换经此反查旧 tokenId）
 * @param expiresAt   access 过期绝对时刻（UTC，命中复检 > now；TTL {@code min(2h, 剩余寿命)} 兜底，§4.1）
 */
public record LoginUser(
        UserContext userContext,
        String tokenId,
        String refreshId,
        Instant expiresAt
) implements TokenResult {
}
