package com.cherry.framework.openapi.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 开放接口注册注解（P5 -> framework-openapi，§5.2/§6.4）。
 *
 * <p>标注于开放接口 controller 方法（{@code /openapi/v1/**}）上。启动扫描器（{@code OpenApiScanRunner}）于
 * {@code ApplicationReadyEvent} 扫描本注解 -> 构造 {@link com.cherry.framework.api.OpenApiDescriptor}
 * -> 经 {@code OpenApiRegistryPort.upsertApi} 入 {@code sys_api}（全局共享表，§5.2）。
 *
 * <p>URL 路径 + HTTP 方法由扫描器从 {@code @*Mapping} 注解解析（避免与 {@code @OpenApi} 双声明漂移）；
 * 本注解携带 {@code version}/{@code scope}/{@code category} 元数据。{@code (path, version)} 在 {@code sys_api}
 * 为独立行，支持按版本粒度授权（{@code sys_app_api(app_id, api_id)}，§5.2/§6.4）。
 *
 * <p><b>开放接口控制器禁 {@code @PreAuthorize}</b>（§6.4）：app 鉴权无 SecurityContext，授权经
 * {@code OpenApiAuthorizationManager}+{@code sys_app_api} 矩阵。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OpenApi {

    /** API 版本（{@code v1}/{@code v2}...；URL 版本 {@code /v1/}，§8/§6.4） */
    String version() default "v1";

    /** 授权 scope（如 {@code user.read}） */
    String scope() default "";

    /** 分类（业务自定，便于管理端分组） */
    String category() default "";

    /** 接口名称（缺省取方法名，{@code sys_api.api_name}） */
    String name() default "";

    /** 是否废弃（响应附 Deprecation/Sunset 头给客户端迁移窗口，§6.4） */
    boolean deprecated() default false;

    /** 废弃日落日（HTTP-date 字符串，随 Sunset 头下发；deprecated=true 时生效，§6.4） */
    String sunset() default "";
}
