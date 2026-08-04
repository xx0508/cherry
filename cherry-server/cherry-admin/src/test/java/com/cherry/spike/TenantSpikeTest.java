package com.cherry.spike;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * P0 tenant/dialect spike —— Testcontainers MySQL 9.1 路径（§15 CI）。
 *
 * <p>共享断言继承自 {@link AbstractSpikeTest}。本类仅提供隔离数据源：MySQL 9.x 容器
 * （Connector/J 9.x 驱动连 9.x server，验时区/serverTimezone 口径，§7/§13），Flyway V1__spike 建表。
 *
 * <p>{@code disabledWithoutDocker=true}：本地无 Docker 时自动 skip（不报错）；CI（GHA runner 有 Docker）跑全 7 用例。
 * 本地真实 MySQL 核验走 {@link MysqlSpikeTest}。
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
class TenantSpikeTest extends AbstractSpikeTest {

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
}
