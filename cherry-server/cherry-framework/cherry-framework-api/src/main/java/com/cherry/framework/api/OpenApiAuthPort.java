package com.cherry.framework.api;

import java.util.Set;

/**
 * 开放接口授权端口（P5 -> framework-api，§3.3/§6.4）。
 *
 * <p>供 {@code framework-openapi} 的 {@code OpenApiAuthorizationManager} 查 {@code sys_app_api} 授权矩阵/scope。
 * 实现落 {@code cherry-system}。{@code framework-openapi} 编译期只依赖本端口、不依赖 {@code cherry-system}（§3.2）。
 *
 * <p><b>版本粒度授权（§5.2/§6.4）</b>：每个 {@code (path,version)} 在 {@code sys_api} 为独立行、不同 {@code api_id}，
 * {@code sys_app_api(app_id,api_id)} 即授权"特定 version 的 api"（{@code sys_app_api} 无 version 列）。
 */
public interface OpenApiAuthPort {

    /**
     * 判定 app 是否授权访问指定 API（按 path+method+version 查 {@code sys_api} -> join {@code sys_app_api} 矩阵）。
     *
     * @param appId   sys_app.id（来自 AppCredentialPort）
     * @param apiPath 请求路径（不含 query）
     * @param method  HTTP 方法（大写）
     * @param version API 版本（{@code v1}...；从 URL 路径解析）
     * @return true=已授权（{@code sys_app_api} 命中且 app/api 均启用）
     */
    boolean isAuthorized(Long appId, String apiPath, String method, String version);

    /**
     * 解析 app 对某 api 的 scope 集（{@code sys_app_api} 关联，按需用）。
     *
     * @param appId sys_app.id
     * @param apiId sys_api.id
     * @return scope 字符串集（无授权/不存在返空集）
     */
    Set<String> resolveScopes(Long appId, Long apiId);
}
