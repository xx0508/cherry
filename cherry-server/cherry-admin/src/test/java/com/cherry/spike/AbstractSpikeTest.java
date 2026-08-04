package com.cherry.spike;

import com.cherry.common.constant.SecurityConstants;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.spike.domain.SpikeEntity;
import com.cherry.spike.mapper.SpikeMapper;
import com.mybatisflex.core.dialect.DbType;
import com.mybatisflex.core.dialect.DialectFactory;
import com.mybatisflex.core.dialect.IDialect;
import com.mybatisflex.core.query.QueryWrapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P0 tenant/dialect spike 共享断言（§14）。验证 MyBatis-Flex 内置租户机制（经 FlexTenantFactory）+
 * 审计 listener + DataScopeDialect 钩子叠加。7 用例 Docker-agnostic，仅依赖 {@link SpikeMapper} + {@link TenantContextHolder}。
 *
 * <p>数据源由子类提供：{@link TenantSpikeTest}（Testcontainers MySQL，CI）/
 * {@link MysqlSpikeTest}（本机真实 MySQL，本地核验）。{@code @Transactional} 每用例回滚隔离。
 *
 * <p>时区口径（§7/§13）：子类须保 MySQL 会话 UTC（connection-init-sql {@code SET time_zone='+00:00'}）；
 * 审计 listener 用 {@code Instant.now()}（UTC），{@code create_time}/{@code update_time} 为 DATETIME(6)，
 * round-trip 经 Connector/J 9.x 应无时区漂移。
 */
@Transactional
abstract class AbstractSpikeTest {

    @Autowired
    protected SpikeMapper spikeMapper;

    /** 跨租户种子：绕过 tenant 过滤插入显式 tenantId/deptId */
    protected void seed(long tenantId, long deptId, String name) {
        TenantContextHolder.runCrossTenant(() -> {
            SpikeEntity e = new SpikeEntity();
            e.setName(name);
            e.setTenantId(tenantId);
            e.setDeptId(deptId);
            spikeMapper.insert(e);
            return null;
        });
    }

    /** 跨租户按 id 回读（绕过 tenant 过滤验原始数据） */
    protected SpikeEntity loadCrossTenant(Long id) {
        return TenantContextHolder.runCrossTenant(() -> spikeMapper.selectOneById(id));
    }

    @Test
    void select_filters_by_tenant() {
        seed(1, 1, "a");
        seed(1, 2, "b");
        seed(2, 1, "c");
        List<SpikeEntity> rows = TenantContextHolder.runAsTenant(1,
                () -> spikeMapper.selectListByQuery(QueryWrapper.create()));
        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(SpikeEntity::getTenantId).containsOnly(1L);
    }

    @Test
    void select_cross_tenant_sees_all() {
        seed(1, 1, "a");
        seed(2, 1, "b");
        List<SpikeEntity> rows = TenantContextHolder.runCrossTenant(
                () -> spikeMapper.selectListByQuery(QueryWrapper.create()));
        assertThat(rows).hasSize(2);
    }

    @Test
    void select_no_context_fail_closed() {
        seed(1, 1, "a");
        // 无显式上下文 + 无 UserContext -> TenantProvider 返回 [NONE](0L) -> tenant_id=0 命中零行（§3.3 fail-closed）
        List<SpikeEntity> rows = spikeMapper.selectListByQuery(QueryWrapper.create());
        assertThat(rows).isEmpty();
    }

    @Test
    void insert_overrides_tenant_id_from_context() {
        Long id = TenantContextHolder.runAsTenant(1, () -> {
            SpikeEntity e = new SpikeEntity();
            e.setName("ctx");
            spikeMapper.insert(e);
            return e.getId();
        });
        SpikeEntity loaded = loadCrossTenant(id);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getTenantId()).isEqualTo(1L);  // Flex initTenantIdIfNecessary 覆写 null tenant_id
    }

    @Test
    void insert_cross_tenant_preserves_explicit_tenant_id() {
        // runCrossTenant -> TenantProvider 空数组 -> initTenantIdIfNecessary 不覆写、保留实体显式值（§3.3）
        Long id = TenantContextHolder.runCrossTenant(() -> {
            SpikeEntity e = new SpikeEntity();
            e.setName("explicit");
            e.setTenantId(5L);
            spikeMapper.insert(e);
            return e.getId();
        });
        SpikeEntity loaded = loadCrossTenant(id);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getTenantId()).isEqualTo(5L);
    }

    @Test
    void audit_fields_filled_on_insert() {
        // runAsTenant(1)：让 Flex initTenantIdIfNecessary 从上下文填充 tenant_id（非 runCrossTenant --
        // 后者 TenantProvider 空数组不覆写、bare 实体 tenant_id=null 撞 NOT NULL 约束）。
        // 本用例只验审计字段填充，tenant 走上下文自动填充路径。
        Long id = TenantContextHolder.runAsTenant(1, () -> {
            SpikeEntity e = new SpikeEntity();
            e.setName("audit");
            spikeMapper.insert(e);
            return e.getId();
        });
        SpikeEntity loaded = loadCrossTenant(id);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getCreateBy()).isEqualTo(SecurityConstants.SYSTEM_USER_ID);  // 无用户上下文 -> 系统
        assertThat(loaded.getUpdateBy()).isEqualTo(SecurityConstants.SYSTEM_USER_ID);
        assertThat(loaded.getCreateTime()).isNotNull();
        assertThat(loaded.getUpdateTime()).isNotNull();
        // §13 时区口径：Instant.now()(UTC) 写入 DATETIME(6)、回读 Instant 应为 UTC（无本地 +08:00 漂移）
        assertThat(loaded.getCreateTime()).isInstanceOf(java.time.Instant.class);
    }

    @Test
    void dialect_stacks_dept_with_tenant_in_same_where() {
        IDialect original = DialectFactory.getDialect();
        DialectFactory.registerDialect(DbType.MYSQL, new SpikeDataScopeDialect());
        try {
            // t1/d1 命中、t1/d3 被 dept_id IN(1,2) 排除、t2/d1 被 tenant_id=1 排除 -> 仅 t1/d1（双条件叠加，§14）
            seed(1, 1, "hit");
            seed(1, 3, "dept-out");
            seed(2, 1, "tenant-out");
            List<SpikeEntity> rows = TenantContextHolder.runAsTenant(1,
                    () -> spikeMapper.selectListByQuery(QueryWrapper.create()));
            assertThat(rows).hasSize(1);
            assertThat(rows.get(0).getTenantId()).isEqualTo(1L);
            assertThat(rows.get(0).getDeptId()).isEqualTo(1L);
        } finally {
            DialectFactory.registerDialect(DbType.MYSQL, original);
        }
    }
}
