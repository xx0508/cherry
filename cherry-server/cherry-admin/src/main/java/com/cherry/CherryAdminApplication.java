package com.cherry;

import com.mybatisflex.core.BaseMapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * cherry-admin 启动壳。
 *
 * <p>P0 阶段：最小可启动，验证 Boot 4.1.0 + JDK 25 地基（actuator 探针 / 日志地基）。
 * 后续阶段 controller/功能内聚于各功能模块，本类仅做 component-scan + 启动。
 *
 * <p>Mapper 扫描约定：以 {@link BaseMapper} 为 markerInterface，扫描 {@code com.cherry} 全树——
 * 任意继承 BaseMapper 的接口即自动注册为 mapper bean，无需逐个加 {@code @Mapper}。
 * （Flex boot4 starter 自带的 AutoConfiguredMapperScannerRegistrar 只认 {@code @Mapper} 注解，
 * 不覆盖裸 BaseMapper 子类型，故显式声明此扫描器。）
 */
@SpringBootApplication
@MapperScan(basePackages = "com.cherry", markerInterface = BaseMapper.class)
@EnableScheduling
public class CherryAdminApplication {

    public static void main(String[] args) {
        SpringApplication.run(CherryAdminApplication.class, args);
    }
}
