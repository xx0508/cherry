package com.cherry.framework.api;

import java.util.Optional;

/**
 * 开放接口凭证端口（P5 -> framework-api，§3.3/§6.4）。
 *
 * <p>{@code framework-openapi} 的 {@code AppAuthFilter} 经此端口取 app 凭证（校验 HMAC 签名 + 取限流配额）。
 * 实现落 {@code cherry-system}（{@code sys_app} 归其所有）。与 {@link LoginUserLoadPort} 同 DIP 范式：
 * {@code framework-openapi} 编译期只依赖本端口、不依赖 {@code cherry-system}（§3.2 ArchUnit）。
 *
 * <p>唯一 app 解析端口（§6.4）：缺 {@code appId}/{@code tenantId} 则下游 {@code OpenApiAuthPort.isAuthorized}
 * 无 appId、{@code runAsTenant} 无 tenantId。
 *
 * <p>{@code app_key} 跨租户全局唯一（§5.1）--实现内查 {@code sys_app} by {@code app_key} 须跨租户
 * （{@code TenantContextHolder.runCrossTenant()}，§3.3/§6.4）。
 *
 * <p><b>缓存（§3.3）</b>：{@code openapi:credential} 缓存含密文记录（TTL 10min、非 local-only）省查库；
 * 明文仅签名校验瞬时解密、不入缓存（密钥轮换即时性）。{@code lookup} 返回明文记录
 * （实现经 {@link AppCredential#withDecryptedSecret(String)} 置换）。
 */
public interface AppCredentialPort {

    /**
     * 按 app_key 取 app 凭证（HMAC 校验 + 限流配额 + 租户/审计所需）。
     *
     * <p>实现跨租户查（app_key 全局唯一）；返回的 {@link AppCredential#appSecret()} 为<b>明文</b>
     * （瞬时解密、不缓存）。停用/不存在返 {@link Optional#empty()}。
     *
     * @param appKey caller 侧 app_key（全局唯一，§5.1）
     * @return 启用 app 的明文凭证；停用/不存在 empty
     */
    Optional<AppCredential> lookup(String appKey);
}
