package com.cherry.framework.api;

/**
 * 当前用户上下文端口（P1 -> framework-api）。core/datascope/log 经此取上下文、不依赖 framework-security。
 *
 * <p>契约（§3.3）：实现须先查 {@link UserContextHolder}（runAsSystem 推送优先），
 * 再回退各自来源（security 读 SecurityContextHolder、fallback null）。null 分流由消费方
 * （审计 listener 填系统账号、datascope fail-closed 抛错，§3.3/§5.4）。
 */
public interface CurrentUserProvider {

    UserContext current();
}
