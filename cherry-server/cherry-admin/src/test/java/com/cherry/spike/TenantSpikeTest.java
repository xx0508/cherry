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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P0 tenant/dialect spike 集成测试（§14）。验证 MyBatis-Flex 内置租户机制（经 FlexTenantFactory）+ 审计 listener + DataScopeDialect 钩子叠加。
 *
 * <p>MySQL 9.x 经 Testcontainers（§15 CI 路径，需 Docker），Flyway V1__spike 建表。{@code @Transactional} 每用例回滚隔离。
 */
@SpringBootTest
@Testcontainers
@ActiveProfiles("test")
@Transactional
class TenantSpikeTest {

    /** MySQL 9.x 容器（Connector/J 9.x 驱动连 9.x server，验时区/serverTimezone 口径，§7/§13） */
    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:9.1");

    @DynamicPropertySource
    static void datasourceProps(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", MYSQL::getJdbcUrl);
        r.add("spring.datasource.username", MYSQL::getUsername);
        r.add("spring.datasource.password", MYSQL::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        r.add("spring.datasource.hikari.connection-init-sql", () -> "SET time_zone='+00:00'");  // §7 会话 UTC
    }

    @Autowired
    private SpikeMapper spikeMapper;

    /** 跨租户种子：绕过 tenant 过滤插入显式 tenantId/deptId */
    private void seed(long tenantId, long deptId, String name) {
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
    private SpikeEntity loadCrossTenant(Long id) {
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
        Long id = TenantContextHolder.runCrossTenant(() -> {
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
