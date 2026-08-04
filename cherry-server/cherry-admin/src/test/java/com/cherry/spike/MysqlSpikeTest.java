package com.cherry.spike;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * P0 tenant/dialect spike -- 本机真实 MySQL 路径（本地核验，无 Docker 时）。
 *
 * <p>共享断言继承自 {@link AbstractSpikeTest}。数据源走 dev profile（application-dev.yml：真实 MySQL
 * 192.168.100.109 + Flyway enabled + hikari connection-init-sql {@code SET time_zone='+00:00'}）。
 *
 * <p>{@code @EnabledIfSystemProperty} 仅当 {@code -Dcherry.test.realmysql=true} 时启用：本地显式开启跑全 7 用例；
 * CI 不设此属性（GHA runner 连不到用户局域 MySQL）自动 skip，CI 走 {@link TenantSpikeTest}（Testcontainers）。
 */
@SpringBootTest
@ActiveProfiles("dev")
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class MysqlSpikeTest extends AbstractSpikeTest {
    // 共享 7 用例 + seed/loadCrossTenant 在 AbstractSpikeTest。dev profile 提供真实 MySQL 数据源 + Flyway。
}

