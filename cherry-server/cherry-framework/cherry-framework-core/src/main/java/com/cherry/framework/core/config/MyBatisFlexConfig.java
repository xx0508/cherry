package com.cherry.framework.core.config;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.TenantProvider;
import com.cherry.framework.core.audit.AuditInsertListener;
import com.cherry.framework.core.audit.AuditUpdateListener;
import com.cherry.framework.core.entity.BaseAuditEntity;
import com.cherry.framework.core.entity.BaseEntity;
import com.cherry.framework.core.entity.BaseTenantEntity;
import com.cherry.framework.core.tenant.FlexTenantFactory;
import com.cherry.framework.core.tenant.TenantGuardInsertListener;
import com.mybatisflex.core.FlexGlobalConfig;
import com.mybatisflex.core.tenant.TenantManager;
import com.mybatisflex.spring.boot.MyBatisFlexCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;

/**
 * MyBatis-Flex 定制（P0 -> core，§3.3/§5.1）：
 * <ol>
 *   <li>注册租户工厂（TenantManager 全局静态）：FlexTenantFactory 委托 TenantProvider，
 *       SELECT/UPDATE/DELETE 追加 WHERE tenant_id=?/IN、空数组不加、INSERT 覆写 null tenant_id（§3.3）。</li>
 *   <li>注册审计 listener 到 BaseEntity + BaseAuditEntity（双注册，§5.1）。</li>
 *   <li>注册租户哨兵 INSERT 拦截到 BaseTenantEntity + BaseAuditEntity（P2 硬化，§3.3）：
 *       无租户上下文裸 INSERT -> tenant_id=NONE -> 抛 TenantContextRequiredException，防孤儿脏写。</li>
 * </ol>
 * 不调 globalConfig.setTenantColumn：逐实体依赖 @Column(tenantId=true) 标记，
 * 避免共享表（sys_dict_type/sys_config extends BaseEntity 无 tenant_id）被误加 WHERE tenant_id 导致 SQL 错（§3.3）。
 */
@AutoConfiguration
public class MyBatisFlexConfig implements MyBatisFlexCustomizer {

    private final CurrentUserProvider currentUserProvider;
    private final TenantProvider tenantProvider;

    public MyBatisFlexConfig(CurrentUserProvider currentUserProvider, TenantProvider tenantProvider) {
        this.currentUserProvider = currentUserProvider;
        this.tenantProvider = tenantProvider;
    }

    @Override
    public void customize(FlexGlobalConfig globalConfig) {
        // (1) 租户工厂：TenantManager 全局静态注册（早于首条查询，customize 在 Flex 自动配置期执行）
        TenantManager.setTenantFactory(new FlexTenantFactory(tenantProvider));

        // (2) 审计 listener：双注册（BaseAuditEntity 非 BaseEntity 子类，须单独注册）
        AuditInsertListener insertListener = new AuditInsertListener(currentUserProvider);
        AuditUpdateListener updateListener = new AuditUpdateListener(currentUserProvider);
        globalConfig.registerInsertListener(insertListener, BaseEntity.class, BaseAuditEntity.class);
        globalConfig.registerUpdateListener(updateListener, BaseEntity.class, BaseAuditEntity.class);

        // (3) 租户哨兵 INSERT 拦截：tenant-aware 实体裸 INSERT（tenant_id=NONE/null）抛错，防孤儿（§3.3 P2 硬化）
        TenantGuardInsertListener tenantGuard = new TenantGuardInsertListener();
        globalConfig.registerInsertListener(tenantGuard, BaseTenantEntity.class, BaseAuditEntity.class);
    }
}
