package com.cherry.system.mapper;

import com.cherry.system.domain.SysApp;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_app Mapper（§5.2/§6.4）。按租户隔离（BaseTenantEntity）；{@code app_key} 全局唯一、
 * 跨租户解析经 {@code runCrossTenant}（§6.4）。
 */
public interface SysAppMapper extends BaseMapper<SysApp> {
}
