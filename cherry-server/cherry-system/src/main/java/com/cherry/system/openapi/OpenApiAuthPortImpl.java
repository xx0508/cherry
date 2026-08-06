package com.cherry.system.openapi;

import com.cherry.framework.api.OpenApiAuthPort;
import com.cherry.system.domain.SysApi;
import com.cherry.system.domain.SysAppApi;
import com.cherry.system.mapper.SysApiMapper;
import com.cherry.system.mapper.SysAppApiMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.cherry.system.domain.table.SysApiTableDef.SYS_API;
import static com.cherry.system.domain.table.SysAppApiTableDef.SYS_APP_API;

/**
 * 开放接口授权端口实现（P5 -> cherry-system，§3.3/§6.4）。
 *
 * <p>{@link #isAuthorized} 查 {@code sys_api}（全局共享、按 path+method+version 定位 api_id）->
 * join {@code sys_app_api} 授权矩阵（per-tenant，由 {@code AppAuthFilter} 置的 {@code TenantContextHolder}
 * 按 app 租户过滤）命中即授权。
 *
 * <p>sys_api 为共享表（无 tenant_id、Flex 不过滤）；sys_app_api 为 per-tenant（Flex 自动按当前租户过滤）。
 * {@code framework-openapi} 编译期只依赖端口、不依赖本类（§3.2）。
 */
@Component
public class OpenApiAuthPortImpl implements OpenApiAuthPort {

    private final SysApiMapper sysApiMapper;
    private final SysAppApiMapper sysAppApiMapper;

    public OpenApiAuthPortImpl(SysApiMapper sysApiMapper, SysAppApiMapper sysAppApiMapper) {
        this.sysApiMapper = sysApiMapper;
        this.sysAppApiMapper = sysAppApiMapper;
    }

    @Override
    public boolean isAuthorized(Long appId, String apiPath, String method, String version) {
        // sys_api 共享表：按 path+method+version+status 定位 api_id
        SysApi api = sysApiMapper.selectOneByQuery(QueryWrapper.create()
                .where(SYS_API.PATH.eq(apiPath))
                .and(SYS_API.METHOD.eq(method))
                .and(SYS_API.API_VERSION.eq(version))
                .and(SYS_API.STATUS.eq(0)));
        if (api == null) {
            return false; // 接口未注册/已停用
        }
        // sys_app_api per-tenant：Flex 按当前租户(app.tenantId，AppAuthFilter 置)过滤；命中即授权
        long count = sysAppApiMapper.selectCountByQuery(QueryWrapper.create()
                .where(SYS_APP_API.APP_ID.eq(appId))
                .and(SYS_APP_API.API_ID.eq(api.getId())));
        return count > 0;
    }

    @Override
    public Set<String> resolveScopes(Long appId, Long apiId) {
        boolean authed = sysAppApiMapper.selectCountByQuery(QueryWrapper.create()
                .where(SYS_APP_API.APP_ID.eq(appId))
                .and(SYS_APP_API.API_ID.eq(apiId))) > 0;
        if (!authed) {
            return Set.of();
        }
        SysApi api = sysApiMapper.selectOneById(apiId);
        if (api == null || api.getScope() == null || api.getScope().isBlank()) {
            return Set.of();
        }
        return Set.of(api.getScope());
    }
}
