package com.cherry.system.mapper;

import com.cherry.system.domain.SysAppApi;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_app_api Mapper（§5.2/§6.4）。按租户隔离（BaseTenantEntity，授权矩阵）。
 */
public interface SysAppApiMapper extends BaseMapper<SysAppApi> {
}
