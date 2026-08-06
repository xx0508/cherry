package com.cherry.framework.api;

/**
 * 开放接口注册描述符（P5 -> framework-api，§3.3/§5.2/§6.4）。纯 Java record、仅依赖 common。
 *
 * <p>由 {@code framework-openapi} 的启动扫描器（扫描 {@code @OpenApi(version/scope/category/deprecated/sunset)} 注解）构造，
 * 经 {@link OpenApiRegistryPort#upsertApi(OpenApiDescriptor)} 入 {@code sys_api}（全局共享表，§5.2）。
 *
 * <p>{@code (path, version)} 在 {@code sys_api} 为独立行、不同 {@code api_id}（§5.2/§6.4）--按版本粒度授权
 * 经 {@code sys_app_api(app_id, api_id)} 区分，{@code sys_app_api} 无 version 列。
 *
 * @param apiName    接口名称
 * @param path       URL 路径（不含 query；{@code /openapi/v1/...}）
 * @param method     HTTP 方法（大写）
 * @param version    API 版本（{@code v1}/{@code v2}...；URL 版本 {@code /v1/}，§8）
 * @param scope      授权 scope（如 {@code user.read}）
 * @param category   分类（业务自定）
 * @param deprecated 是否废弃（响应附 Deprecation/Sunset 头，§6.4）
 * @param sunset     废弃日落日（HTTP-date 字符串，随 Sunset 头下发；deprecated=true 时生效，§6.4）
 */
public record OpenApiDescriptor(
        String apiName,
        String path,
        String method,
        String version,
        String scope,
        String category,
        boolean deprecated,
        String sunset) {
}
