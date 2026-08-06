package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_api：开放接口定义（§5.2/§6.4，P5）。<b>全局共享</b>（继承 BaseEntity、无 tenant_id）--
 * 启动时由 {@code @OpenApi} 注解扫描入库（{@code OpenApiRegistryPort.upsertApi}），各租户共用。
 *
 * <p>{@code (path, api_version)} 为独立行、不同 {@code api_id}（§5.2/§6.4）--按版本粒度授权经
 * {@code sys_app_api(app_id, api_id)} 区分（{@code sys_app_api} 无 version 列）。
 * {@code apiVersion} 标 API 版本，便于 /v1、/v2 并存的按版本授权与废弃管理（§8）。
 *
 * <p><b>列名 {@code api_version}</b>：避让 {@link BaseEntity} 乐观锁列 {@code version}
 * （二者同名则列冲突 + Lombok {@code getVersion()} 返回类型不兼容致编译失败）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_api")
public class SysApi extends BaseEntity {

    /** 接口名称 */
    private String apiName;

    /** URL 路径（不含 query） */
    private String path;

    /** HTTP 方法（大写） */
    private String method;

    /** API 版本（v1/v2...，URL 版本 /v1/，§8；列 api_version） */
    private String apiVersion;

    /** 授权 scope（如 user.read） */
    private String scope;

    /** 分类（业务自定） */
    private String category;

    /** 状态 0 启用 1 停用 */
    private Integer status;

    /** 是否废弃 0 否 1 是（响应附 Deprecation/Sunset 头，§6.4） */
    private Integer deprecated;

    /** 废弃日落日（HTTP-date 字符串，随 Sunset 头，§6.4） */
    private String sunset;
}
