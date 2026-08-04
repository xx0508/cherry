package com.cherry;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * cherry-admin 启动壳。
 *
 * <p>P0 阶段：最小可启动，验证 Boot 4.1.0 + JDK 25 地基（actuator 探针 / 日志地基）。
 * 后续阶段 controller/功能内聚于各功能模块，本类仅做 component-scan + 启动。
 */
@SpringBootApplication
public class CherryAdminApplication {

    public static void main(String[] args) {
        SpringApplication.run(CherryAdminApplication.class, args);
    }
}
