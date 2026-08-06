package com.cherry.archunit;

import com.cherry.CherryAdminApplication;
import com.cherry.framework.openapi.annotation.OpenApi;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.apache.ibatis.annotations.Select;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * P1 ArchUnit 架构规则（§3.1 DAG / §3.2 / §11）。多模块拆分后把模块依赖边界固化为编译期可执行规则，
 * 任何反向依赖 CI 直接红、永久防回归（§3.2）。本测试置 cherry-admin/test，经 admin -> framework-* 依赖
 * 把各模块类纳入 classpath，ArchUnit 扫描 com.cherry.** 全量校验。
 *
 * <p>P1 覆盖已落地模块：common / framework-api / framework-core / framework-cache / framework-web。
 * P2 security；P3 cherry-system 落地补 system 边界 + 功能 controller 仅在业务模块规则（§3.1/§3.2）。
 * P4+ 随 datascope/log/openapi 落地补对应规则（security↛openapi 互不依赖、二者↛cache 等，§3.2）。
 */
@AnalyzeClasses(packagesOf = CherryAdminApplication.class)
class CherryArchitectureTest {

    /** common 纯 JDK 内核（§3.1/§3.2）：不引 Spring/Flex，不反向依赖 framework 模块。 */
    @ArchTest
    static final ArchRule common_is_jdk_only =
            noClasses().that().resideInAPackage("com.cherry.common..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework..",
                            "com.mybatisflex..",
                            "com.cherry.framework..")
                    .because("common 纯 JDK 内核（§3.1/§3.2）：替换 ORM/Security 不影响它，不反向依赖 framework");

    /** framework-api 纯 Java SPI 契约（§3.1）：仅依赖 common，不引 Spring/Flex/其他 framework 实现。 */
    @ArchTest
    static final ArchRule api_only_depends_on_common =
            noClasses().that().resideInAPackage("com.cherry.framework.api..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework..",
                            "com.mybatisflex..",
                            "com.cherry.framework.core..",
                            "com.cherry.framework.cache..",
                            "com.cherry.framework.web..")
                    .because("framework-api 是叶子契约（§3.1 DAG：api -> common），零 Spring/Flex/core 依赖");

    /** framework-core 不依赖 framework-cache/web（§3.1 DAG：core -> api/common；P2+ 同禁 security，经端口取用户） */
    @ArchTest
    static final ArchRule core_does_not_depend_on_cache_or_web =
            noClasses().that().resideInAPackage("com.cherry.framework.core..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.cherry.framework.cache..",
                            "com.cherry.framework.web..")
                    .because("framework-core 仅依赖 framework-api/common（§3.1 DAG），不反向依赖 cache/web");

    /** framework-cache 仅依赖 common + Spring Cache（§3.1 DAG：cache -> common；不感知业务、不经 DB、不引 Flex） */
    @ArchTest
    static final ArchRule cache_only_depends_on_common =
            noClasses().that().resideInAPackage("com.cherry.framework.cache..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.cherry.framework.api..",
                            "com.cherry.framework.core..",
                            "com.cherry.framework.web..",
                            "com.mybatisflex..")
                    .because("framework-cache 仅依赖 common + Spring Cache（§3.1 DAG：cache -> common），不经 DB、不引 Flex");

    /** framework-web 仅依赖 framework-api/common + web/jackson（§3.1 DAG：web -> api, common） */
    @ArchTest
    static final ArchRule web_does_not_depend_on_core_or_cache =
            noClasses().that().resideInAPackage("com.cherry.framework.web..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.cherry.framework.core..",
                            "com.cherry.framework.cache..")
                    .because("framework-web 仅依赖 framework-api/common（§3.1 DAG：web -> api, common）");

    /** framework-security 仅依赖 framework-api/core/common + spring-security（§3.1 DAG；不反向依赖 cache/web/openapi/business）。
     *  唯一回桥 cherry-system 是 LoginUserLoadPort（端口、非直接依赖），§3.3。 */
    @ArchTest
    static final ArchRule security_dep_boundary =
            noClasses().that().resideInAPackage("com.cherry.framework.security..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.cherry.framework.cache..",
                            "com.cherry.framework.web..",
                            "com.cherry.framework.openapi..",
                            "com.cherry.system..")
                    .because("framework-security -> framework-api/core/common（§3.1 DAG），不反向依赖 cache/web/openapi/business（system 仅供 LoginUserLoadPort 端口回桥，§3.3）");

    /** framework-core 不反向依赖 framework-security（§3.1 DAG：security -> core 单向；core 经端口取用户，§3.3） */
    @ArchTest
    static final ArchRule core_does_not_depend_on_security =
            noClasses().that().resideInAPackage("com.cherry.framework.core..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.cherry.framework.security..")
                    .because("framework-core 不反向依赖 framework-security（§3.1 DAG：security -> core 单向；core 经 CurrentUserProvider/TenantProvider/LoginUserLoadPort 端口取用户，§3.3）");

    /** P4 framework-datascope 仅依赖 framework-api/core（§3.1 DAG；经 CurrentUserProvider 端口取 UserContext），
     *  禁反向依赖 security/system/cache/web/log（不查库、不感知业务，§5.4/§3.3）。 */
    @ArchTest
    static final ArchRule datascope_dep_boundary =
            noClasses().that().resideInAPackage("com.cherry.framework.datascope..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.cherry.framework.security..",
                            "com.cherry.system..",
                            "com.cherry.framework.cache..",
                            "com.cherry.framework.web..",
                            "com.cherry.framework.log..")
                    .because("framework-datascope -> framework-api/core（§3.1 DAG），经 CurrentUserProvider 端口取 UserContext、不依赖 security/system/cache/web/log（§5.4 纯逻辑消费、不查库）");

    /** P4 framework-log 仅依赖 framework-api（§3.1 DAG；经 DomainEventPublisher/CurrentUserProvider 端口），
     *  禁反向依赖 security/system/core/cache/web/datascope（不耦合业务/安全，§3 framework-log）。 */
    @ArchTest
    static final ArchRule log_dep_boundary =
            noClasses().that().resideInAPackage("com.cherry.framework.log..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.cherry.framework.security..",
                            "com.cherry.system..",
                            "com.cherry.framework.core..",
                            "com.cherry.framework.cache..",
                            "com.cherry.framework.web..",
                            "com.cherry.framework.datascope..")
                    .because("framework-log -> framework-api（§3.1 DAG），经 DomainEventPublisher/CurrentUserProvider 端口发事件/取上下文、不依赖 security/system/core/cache/web/datascope（§3 framework-log 异步审计解耦）");

    /** §5.4 raw @Select 覆盖：forSelectByQuery 只处理 QueryWrapper、不覆盖 raw @Select。
     *  受约束表读必须走 QueryWrapper/mapper 方法经 dialect（强制数据范围注入）；禁 raw @Select 绕过（option ② 全 mapper 禁，§5.4）。 */
    @ArchTest
    static final ArchRule no_raw_select_annotation =
            noMethods().that().areDeclaredInClassesThat().resideInAPackage("com.cherry..")
                    .should().beAnnotatedWith(Select.class)
                    .because("§5.4：受约束表读走 QueryWrapper 经 dialect forSelectByQuery（dept_id/create_by 注入）；raw @Select 无 QueryWrapper 绕过数据范围注入，禁（§5.4 option ② 全 mapper 禁 @Select）");

    /** 顶层包无循环依赖（§3.1 DAG 无环；定向规则已锁模块间无反向，本规则为兜底）。 */
    @ArchTest
    static final ArchRule no_cycles =
            slices().matching("com.cherry.(*)..").should().beFreeOfCycles()
                    .because("模块包无循环依赖（§3.1 DAG 无环，自上而下单向）");

    /** P3 cherry-system 落地：framework 模块禁直接依赖业务模块（§3.1 DAG 单向：system -> framework-*）。
     *  唯一回桥是 LoginUserLoadPort 端口经 @ConditionalOnMissingBean 注入、非编译期依赖，§3.3。 */
    @ArchTest
    static final ArchRule framework_does_not_depend_on_system =
            noClasses().that().resideInAPackage("com.cherry.framework..")
                    .should().dependOnClassesThat().resideInAnyPackage("com.cherry.system..")
                    .because("framework 基础设施不反向依赖业务模块（§3.1 DAG 单向：system -> framework-*；唯一回桥 LoginUserLoadPort 经端口注入，§3.3）");

    /** §3.1 功能 controller（@RestController）仅在业务模块（cherry-system 等）；framework 基础设施不带功能 controller。 */
    @ArchTest
    static final ArchRule framework_has_no_rest_controllers =
            classes().that().resideInAPackage("com.cherry.framework..")
                    .should().notBeAnnotatedWith(RestController.class)
                    .because("§3.1 功能 controller 仅在业务模块（cherry-system），framework 基础设施不带 @RestController");

    /** §6.1 @PreAuthorize SPEL 须经 @pms 谓词（统一 RBAC 入口），禁裸 SPEL/hasRole/hasAuthority 绕过 pms（方法级）。 */
    @ArchTest
    static final ArchRule preAuthorize_method_uses_pms =
            methods().that().areAnnotatedWith(PreAuthorize.class)
                    .should(havePmsInPreAuthorize())
                    .because("§6.1 @PreAuthorize SPEL 须经 @pms 谓词判定（统一 RBAC 入口），禁裸 SPEL/hasRole/hasAuthority 绕过");

    /** P5 framework-openapi -> framework-api/core（§3.1 DAG）：自有 AppAuthFilter/OpenApiAuthorizationManager/
     *  RateLimitFilter，与 security 互不依赖、不反向 cache/web/datascope/log/system（经端口回桥 system，§3.2/§6.4）。 */
    @ArchTest
    static final ArchRule openapi_dep_boundary =
            noClasses().that().resideInAPackage("com.cherry.framework.openapi..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.cherry.framework.security..",
                            "com.cherry.framework.cache..",
                            "com.cherry.framework.web..",
                            "com.cherry.framework.datascope..",
                            "com.cherry.framework.log..",
                            "com.cherry.system..")
                    .because("framework-openapi -> framework-api/core（§3.1 DAG），自有 AppAuthFilter/OpenApiAuthorizationManager/RateLimitFilter，与 security 互不依赖、不反向 cache/web/datascope/log/system（经端口回桥 system，§3.2/§6.4）");

    /** §6.4 @OpenApi 方法禁 @PreAuthorize：app 鉴权无 SecurityContext，授权经 OpenApiAuthorizationManager + sys_app_api 矩阵（非 @pms）。 */
    @ArchTest
    static final ArchRule openapi_methods_not_preAuthorize =
            noMethods().that().areAnnotatedWith(OpenApi.class)
                    .should().beAnnotatedWith(PreAuthorize.class)
                    .because("§6.4 开放接口 app 鉴权无 SecurityContext，授权经 OpenApiAuthorizationManager + sys_app_api 矩阵，禁 @PreAuthorize/@pms");

    private static ArchCondition<JavaMethod> havePmsInPreAuthorize() {
        return new ArchCondition<JavaMethod>("SPEL 含 @pms. 谓词（§6.1 统一 RBAC 入口）") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                // getAnnotationOfType(Class<A>) 返回注解代理 A（非 JavaAnnotation），直接取 value() SPEL
                String spel = method.getAnnotationOfType(PreAuthorize.class).value();
                if (!spel.contains("@pms.")) {
                    events.add(SimpleConditionEvent.violated(method,
                            method.getFullName() + " 的 @PreAuthorize SPEL【" + spel + "】不含 @pms.（§6.1 统一 RBAC 入口）"));
                }
            }
        };
    }
}
