package com.cherry.framework.core.entity;

import com.mybatisflex.annotation.Column;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 按租户隔离实体基类（§5.1）。per-tenant 业务表（sys_user/sys_dept/sys_role/...）继承之。
 * Flex {@code @Column(tenantId=true)} + TenantFactory 自动过滤 select/update/delete + insert 覆写（§3.3）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public abstract class BaseTenantEntity extends BaseEntity {

    /** 租户 id（BIGINT NOT NULL；Flex TenantFactory 自动过滤/insert 覆写） */
    @Column(tenantId = true)
    private Long tenantId;
}
