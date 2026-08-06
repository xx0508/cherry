package com.cherry.system.openapi;

import com.cherry.framework.api.OpenApiDescriptor;
import com.cherry.framework.api.OpenApiRegistryPort;
import com.cherry.system.domain.SysApi;
import com.cherry.system.mapper.SysApiMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import static com.cherry.system.domain.table.SysApiTableDef.SYS_API;

/**
 * 开放接口注册端口实现（P5 -> cherry-system，§3.3/§5.2/§6.4）。
 *
 * <p>{@link #upsertApi} 按 {@code (path, method, version)} 唯一定位 {@code sys_api} 行：不存在则 insert、
 * 存在则更新元数据（name/scope/category）并 re-enable。sys_api 为<b>共享表</b>（无 tenant_id，
 * 启动期无 {@code TenantContextHolder}、{@code [NONE]} 上下文不被哨兵 insert 拦截，§3.3）。
 *
 * <p>{@code framework-openapi} 编译期只依赖端口、不依赖本类（§3.2）。
 */
@Component
public class OpenApiRegistryPortImpl implements OpenApiRegistryPort {

    private static final Logger log = LoggerFactory.getLogger(OpenApiRegistryPortImpl.class);

    private final SysApiMapper sysApiMapper;

    public OpenApiRegistryPortImpl(SysApiMapper sysApiMapper) {
        this.sysApiMapper = sysApiMapper;
    }

    @Override
    public void upsertApi(OpenApiDescriptor d) {
        SysApi existing = sysApiMapper.selectOneByQuery(QueryWrapper.create()
                .where(SYS_API.PATH.eq(d.path()))
                .and(SYS_API.METHOD.eq(d.method()))
                .and(SYS_API.API_VERSION.eq(d.version())));
        if (existing == null) {
            SysApi api = new SysApi();
            api.setApiName(d.apiName());
            api.setPath(d.path());
            api.setMethod(d.method());
            api.setApiVersion(d.version());
            api.setScope(d.scope());
            api.setCategory(d.category());
            api.setDeprecated(d.deprecated() ? 1 : 0);
            api.setSunset(d.sunset());
            api.setStatus(0);
            sysApiMapper.insert(api);
            log.info("开放接口注册（新增）: {} {} v={} scope={}", d.method(), d.path(), d.version(), d.scope());
        } else {
            existing.setApiName(d.apiName());
            existing.setScope(d.scope());
            existing.setCategory(d.category());
            existing.setDeprecated(d.deprecated() ? 1 : 0);
            existing.setSunset(d.sunset());
            existing.setStatus(0); // re-enable（曾停用的接口随部署重新启用）
            sysApiMapper.update(existing);
        }
    }
}
