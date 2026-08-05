package com.cherry.framework.security.session;

import com.mybatisflex.core.BaseMapper;

/**
 * sys_refresh_token Mapper（§5.2）。经 {@code @MapperScan(markerInterface=BaseMapper.class)} 自动注册。
 * tenant-aware；跨租户查询经 {@code runCrossTenant()} 旁路（refresh 解析期 tenant 未知，§4.2/§3.3）。
 */
public interface SysRefreshTokenMapper extends BaseMapper<SysRefreshToken> {
}
