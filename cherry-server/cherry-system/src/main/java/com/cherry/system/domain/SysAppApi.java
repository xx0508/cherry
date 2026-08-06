package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_app_api：开放接口授权矩阵（§5.2/§6.4，P5）。按租户隔离（继承 BaseTenantEntity）。
 *
 * <p>app 与 api 的多对多授权关系：{@code (app_id, api_id)} 即授权某 app 访问某 api。
 * {@code OpenApiAuthPort.isAuthorized(appId,path,method,version)} 查本表 join {@code sys_api}（按 path+method+version
 * 定位 {@code api_id} -> 命中 {@code sys_app_api} 即授权，§6.4）。无 version 列（版本经 {@code api_id} 区分，§5.2）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_app_api")
public class SysAppApi extends BaseTenantEntity {

    /** app_id（sys_app.id） */
    private Long appId;

    /** api_id（sys_api.id） */
    private Long apiId;
}
