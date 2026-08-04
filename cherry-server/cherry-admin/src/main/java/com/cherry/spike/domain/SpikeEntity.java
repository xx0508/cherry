package com.cherry.spike.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * P0 验证用 tenant-aware 实体（APT/tenant spike；P1 起移除）。
 * 继承 {@link BaseTenantEntity}：含审计字段 + {@code deleted}/{@code version} + {@code tenantId}。
 * 用于验证 mybatis-flex-processor 生成 {@code TableDef}、TenantFactory 自动过滤/insert 覆写。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("spike_entity")
public class SpikeEntity extends BaseTenantEntity {

    private String name;

    private String value;

    /** 部门 id（验证 DataScopeDialect dept_id IN(...) × tenant_id 同 WHERE 叠加，§14 spike） */
    private Long deptId;
}
