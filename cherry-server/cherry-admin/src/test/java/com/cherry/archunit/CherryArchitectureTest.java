package com.cherry.archunit;

import com.cherry.CherryAdminApplication;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * P0 ArchUnit 架构规则骨架（§3.1/§15）。守 P1 多模块拆分前的包层级契约：
 * <ul>
 *   <li>framework-api 叶子契约：不依赖 framework-core（P1 framework-api 模块零 core 依赖）</li>
 *   <li>common 基础层：不依赖 framework（叶子）</li>
 *   <li>framework 不依赖 spike（spike 为 P0 验证脚手架、P1 移除，须可整体摘除）</li>
 *   <li>顶层包无循环依赖</li>
 * </ul>
 * P1 起按模块边界补全（api↛web、core↛web、cycle 检测粒度细化）。
 */
@AnalyzeClasses(packagesOf = CherryAdminApplication.class)
class CherryArchitectureTest {

    @ArchTest
    static final ArchRule api_is_leaf_no_core =
            noClasses().that().resideInAPackage("..framework.api..")
                    .should().dependOnClassesThat().resideInAPackage("..framework.core..")
                    .because("framework-api 是叶子契约（P1 模块零 core 依赖）");

    @ArchTest
    static final ArchRule common_is_leaf =
            noClasses().that().resideInAPackage("..common..")
                    .should().dependOnClassesThat().resideInAPackage("..framework..")
                    .because("common 为基础常量层、不反向依赖 framework");

    @ArchTest
    static final ArchRule framework_does_not_depend_on_spike =
            noClasses().that().resideInAPackage("..framework..")
                    .should().dependOnClassesThat().resideInAPackage("..spike..")
                    .because("spike 为 P0 脚手架（P1 移除），framework 须可独立于 spike");

    @ArchTest
    static final ArchRule no_cycles =
            slices().matching("com.cherry.(*)..").should().beFreeOfCycles()
                    .because("顶层包（common/framework/spike）无循环依赖");
}
