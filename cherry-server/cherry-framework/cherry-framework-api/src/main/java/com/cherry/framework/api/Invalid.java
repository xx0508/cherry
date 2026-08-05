package com.cherry.framework.api;

/**
 * token 无效结果（sealed 分支，§4.2/§4.1 空值缓存）。命中即直返"无效"（401）、免查库（防穿透）。
 * 四种原因缓存行为统一（不区分检出阶段，§4.1）：均回填 L1 免活跃被踢 token 每 5s 回打 L2、口径一致无特例。
 *
 * <p>踢人删 key 后首批 miss 落 DB 写空标记（L2 30s/L1 5s），其后窗口内全实例直返无效、DB 零压
 * （"真空值缓存"，契合权限撤销场景，§4.1）。caffeine 模式只写 L1 空标记（5s）。
 *
 * @see TokenResult
 */
public record Invalid(InvalidReason reason) implements TokenResult {

    /** 失效原因（供 TokenAuthFilter 映射 401 + 结构化日志/指标，§10.1） */
    public enum InvalidReason {
        /** sys_token.revoked=1（登出/踢人/refresh 轮换撤销） */
        REVOKED,
        /** expires_at < now（自然过期） */
        EXPIRED,
        /** sys_token 无此 token_id（不存在 / 已物理清理） */
        NOT_FOUND,
        /** sys_token 有效但 LoginUserLoadPort 返回 null（用户停用/软删，§3.3） */
        USER_DISABLED
    }
}
