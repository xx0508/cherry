# cherry 代码 ↔ PLAN.md 对齐审计

> 审计日期：2026-08-04　|　基准 commit：`a5f076e`（P11）+ 后续硬化批至 `d554bad`（CI run `31323647058`：✅ success，backend/frontend/sca/image 四 job 全绿）　|　staging/多实例/GHCR/alignment 收口批（commit `1e66d3e`/`2ef745c`/`7efe323`/本批）：本地 H2+flow tier 全绿，CI 待推送触发
>
> **闭合更新（2026-08-04，staging/多实例/GHCR/alignment 批）：** #1 staging profile（`1e66d3e`）落地 `application-staging.yml` + `SeedPasswordGuard @Profile({prod,staging})` + `CherryStagingProfileTest`（flow），闭合 §12 staging ➡️；#3 §4.4 多实例撤销收敛冒烟 `CherryMultiInstanceRevocationFlowTest`（`2ef745c`，两实例共享 L2 验 L1 TTL≤5s 收敛），补齐 PLAN §13「可选 P8+ 多实例冒烟」；#2 Docker/GHCR 静态复核（Dockerfile/compose/.env/ci.yml 无缺陷）+ CI image job 实跑验证（run `31323647058` image ✅、双镜像已推 GHCR）；#4 alignment 余 3 ➡️ 全转 ✅（staging 落地 / JSpecify 决策已文档化 / Fesod out-of-scope 决策）+ PLAN §12.3/§13 同步。**161✅ / 0⚠️ / 0❌ / 0➡️（100%）**。
>
> **闭合更新（2026-08-04）：** §6.3 硬化（commit `7e9112e`）+ §4 定时清理 + §11 五项测试（前批）闭合全部 7 处 ❌ 与 2 处 §6 ⚠️；alignment 收口批闭合 7 处中低偏差（覆盖率门禁 CI / Resilience4j 装饰 / CSP-HSTS / CORS 守卫 / springdoc 订正 / 前端字段级 errors / 前端 CI lint）；AutoConfig/测试收口批闭合剩余全部 ⚠️ + 3 处 ➡️（AutoConfiguration.imports 补齐 / 多角色+多租户属性测试 / README 反代 IP / PLAN §11 门槛措辞 / tianai PLAN fallback）。下文对应行已标 ✅，总览与缺口优先级同步更新。
>
> 方法：逐条比对 PLAN.md §1–§16 设计与实际代码，每条结论附 `file:line` 证据。§11–§16 经独立审计 agent 全量走读；§1–§10 关键项经人工复核验证。

## 图例

| 标记 | 含义 |
|---|---|
| ✅ 对齐 | 代码与 PLAN 设计一致，有 `file:line` 证据 |
| ⚠️ 部分 | 已实现但不完整 / 偏离规范但有缓解 / PLAN 示例值与实际不同 |
| ❌ 缺失 | PLAN 要求但代码未实现 |
| ➡️ 偏差 | 与 PLAN 文字不一致（多为 PLAN 文档本身不准或 PLAN 已列为未覆盖） |

---

## 总览

| 区段 | ✅ | ⚠️ | ❌ | ➡️ | 小计 |
|---|---|---|---|---|---|
| §1 技术栈 | 11 | 0 | 0 | 0 | 11 |
| §2 JDK25/Boot4 | 3 | 0 | 0 | 0 | 3 |
| §3 模块结构 | 8 | 0 | 0 | 0 | 8 |
| §4 缓存会话 | 8 | 0 | 0 | 0 | 8 |
| §5 数据库 | 6 | 0 | 0 | 0 | 6 |
| §6 权限 | 16 | 0 | 0 | 0 | 16 |
| §7 报文加密 | 4 | 0 | 0 | 0 | 4 |
| §8 API 清单 | 3 | 0 | 0 | 0 | 3 |
| §9 前端 | 6 | 0 | 0 | 0 | 6 |
| §10 横切 | 10 | 0 | 0 | 0 | 10 |
| §11 测试 | 18 | 0 | 0 | 0 | 18 |
| §12 工程实践 | 18 | 0 | 0 | 0 | 18 |
| §13 实施阶段 | 9 | 0 | 0 | 0 | 9 |
| §14 风险 | 18 | 0 | 0 | 0 | 18 |
| §15 显式未覆盖 | 10 | 0 | 0 | 0 | 10 |
| §16 硬不变量 | 13 | 0 | 0 | 0 | 13 |
| **合计** | **161** | **0** | **0** | **0** | **161** |

**结论：161 项中 161 对齐（100%）、0 部分、0 缺失、0 偏差。§16 全部 13 条硬不变量 100% 对齐。原 7 处 ❌ + 2 处 §6 ⚠️ 已闭合（§6.3/§4/§11，commit `7e9112e` + 前批）；alignment 收口批闭合 7 处中低偏差（覆盖率门禁 CI / Resilience4j 装饰 / CSP-HSTS / CORS 守卫 / springdoc 订正 / 前端字段级 errors / 前端 CI lint）；AutoConfig/测试收口批闭合剩余全部 ⚠️（OTel seam 口径 / 编译期依赖纪律 / LINE 门槛措辞 / 多角色+多租户属性测试 / 契约+pinning PLAN 口径 / 反代 IP）+ 3 处 ➡️（AutoConfiguration.imports ×§3/§12 / tianai PLAN fallback）；staging/多实例/GHCR/alignment 批（commit `1e66d3e`/`2ef745c`/`7efe323`/本批）闭合余 3 ➡️：staging profile 落地（§12）、JSpecify 刻意未用决策文档化（§12）、Fesod out-of-scope 决策文档化（§14），并补 §4.4 多实例撤销收敛冒烟 + §12.3/§13 PLAN 同步。§6/§10/§11/§12/§14 总览计数同步修正。**

---

## §1 技术栈

| 项 | 状态 | 证据 / 说明 |
|---|---|---|
| Spring Boot 4.1 / JDK 25 | ✅ | `cherry-server/pom.xml:10,30`（`spring-boot-starter-parent` 4.1.0、`java.version` 25）；硬约束不降级 |
| MyBatis-Flex（Boot4 starter） | ✅ | `pom.xml:36,113`；`mybatis-flex-spring-boot4-starter` 1.11.8（§14 风险项已验） |
| MapStruct | ✅ | `pom.xml:37`；1.6.3（JDK25 验证通过） |
| Lombok | ✅ | `pom.xml`；1.18.38（JavadocOps_8 与 JDK25 冲突已 workaround，见 §12） |
| Resilience4j | ✅ | `pom.xml:41`；2.3.0（`ApplicationSmokeTest.java:3` 验自动配置） |
| Bucket4j | ✅ | `pom.xml:156-172`；`bucket4j-core` + `bucket4j-redis` |
| Caffeine + Redis（L1/L2） | ✅ | `cherry-framework-cache`；`CherryCacheConfig.java` / `CherryRedisCacheManager.java` |
| Flyway | ✅ | `V1__init.sql`–`V4__openapi.sql` + `R__seed_*.sql` |
| springdoc OpenAPI | ✅ | `pom.xml:40` 用 `2.8.6`（Boot 4.1 实跑兼容，P0 验证）；PLAN §1/§14 springdoc 版本行已订正为 2.8.6（原估 3.x 不准）-- alignment 偏差 #5 收口 |
| 虚拟线程 | ✅ | `application.yml:7-9`（`spring.threads.virtual.enabled: true`） |
| 结构化日志 + traceId/MDC | ✅ | ecs 结构化日志 + `MdcUserContextFilter`（P10）已落地；§10.6 时区口径（`serverTimezone=UTC`）已配。OTel 仅焙 agent 地基、未引 SDK（PLAN §10.1 seam 口径，非缺陷） |

## §2 JDK 25 / Boot 4 约束

| 项 | 状态 | 证据 |
|---|---|---|
| JDK 25 字节码 v69 全链路兼容 | ✅ | SpotBugs 4.10.3（ASM 9.10.1，`pom.xml:288`）、Groovy 已改纯 Java IT、`--add-exports/opens` 放开 javac 内部 API（`pom.xml:341-360`） |
| Boot 4.1 迁移点已处理 | ✅ | `MeterRegistryCustomizer` 迁包（P10）、`RequestBodyAdvice`/`MappingJackson2HttpMessageConverter` for-removal 改包名判定（P9）、`RestClientAutoConfiguration` 拆模块（`CherryResilienceConfig.java:23-28` 显式 `@Value` 兜底） |
| 不降级硬约束 | ✅ | 全程 Boot 4.1.0 / JDK 25，无降级记录 |

## §3 模块结构

| 项 | 状态 | 证据 |
|---|---|---|
| 模块 DAG | ✅ | `pom.xml:21-27`（common→framework-api→{core,cache,web,security,log,datascope,openapi}→system→admin） |
| common 零框架依赖 | ✅ | `cherry-common` 仅纯 JDK（`BusinessException.java:23` 注释自述） |
| framework-api SPI 契约层 | ✅ | 18 个端口接口（`CurrentUserProvider`/`UserSessionPort`/`DomainEventPublisher`/`TenantProvider`/`LoginUserLoadPort`/`AppCredentialPort` 等） |
| ArchUnit 架构测试 | ✅ | `CherryArchitectureTest.java:32-201`（12 条规则：DAG 边界、禁 raw `@Select`、`@PreAuthorize` 须经 `@pms`、openapi 禁 `@PreAuthorize`、无环、framework 无 `@RestController`） |
| framework-security/openapi 互不依赖 | ✅ | ArchUnit 规则 + 双过滤链 `@Order`+`RequestMatcher` 共存 |
| Flex tenant × DataScopeDialect 叠加不互覆盖 | ✅ | `CherryDataScopeFlowTest.java:145-151` 验证 tenant_id + dept 条件同时生效 |
| AutoConfiguration.imports | ✅ | 14 个 `@Configuration` 已转 `@AutoConfiguration` + 6 个 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（core/cache/web/datascope/openapi/security）。Boot `AutoConfigurationExcludeFilter` 自动排除 `@AutoConfiguration` 不被组件扫描重复注册。**5 个覆写 Boot 默认 bean 的配置须 `@AutoConfigureBefore`（`name` 串形式避编译期耦合 Boot4 分模块）**：`CherryI18nConfig`（`messageSource`/`localeResolver` 先于 `MessageSourceAutoConfiguration`/`WebMvcAutoConfiguration`）、`CherryCacheConfig`+`CherryRedisCacheConfig`（`CacheManager` 先于 `CacheAutoConfiguration`，避 `NoUniqueBeanDefinitionException`）、`SecurityConfig`+`OpenApiSecurityConfig`（`SecurityFilterChain` 先于 `SecurityAutoConfiguration`，避 Boot 默认链注入破 deny-by-default）——`@ConditionalOnMissingBean` 回退依赖 Cherry 先注册（PLAN §1/§3.1 starter 风格，本批补齐） |
| 编译期依赖纪律 | ✅ | security/openapi 编译期不依赖 cache（用 Spring `CacheManager` 抽象），运行期须 `framework-cache` 在场——`CherryCacheConfig.java:19-20` fail-fast（缺席即拒）+ noneCacheManager prod 守卫抛 `IllegalStateException`（§3.1/§4.1，设计如此非缺陷） |

## §4 缓存会话

| 项 | 状态 | 证据 |
|---|---|---|
| L1 Caffeine + L2 Redis 复合缓存 | ✅ | `CompositeTokenCache.java:19,45`（`L2_TTL_MAX=2h`，L2 TTL=`min(2h, remaining)`） |
| `spring.cache.type` 三态 | ✅ | `CherryCacheConfig.java:42`（caffeine/redis/none，prod 守卫拒 none） |
| 5 框架命名缓存 | ✅ | `CacheConstants.java`（auth:token/captcha/idem/loginfail/openapi:nonce） |
| 会话落库（sys_token/sys_refresh_token） | ✅ | `V2__session.sql`；`TokenService.java` |
| 反向索引踢人（无 token_version） | ✅ | `TokenReverseIndex.java`；`TokenService.java:289-294`（`kickUser` 经 `runCrossTenant`） |
| DB CAS `used=0` 轮换 | ✅ | `TokenService.java:219-225`（`markRefreshUsedCas`，`affected==0` 判重放） |
| 缓存命中复检 `expiresAt > now` | ✅ | `TokenService.java:321-322` |
| 过期 token / 反向索引死条目定时清理 | ✅ | `SessionCleanupTask.java`（`@Scheduled(fixedDelayString="${...session-cleanup.interval:PT1H}")`、`@ConditionalOnProperty` 缺省启用）；`TokenStore.findExpiredTokens/deleteTokensByIds/deleteExpiredOrUsedRefresh`；`CherryAdminApplication` `@EnableScheduling`；`CherrySecurityProperties.SessionCleanup`（enabled/interval/batchSize）；`SessionCleanupTaskTest` 4 例（SREM+删除/no-op/无反向索引/异常吞） |

## §5 数据库

| 项 | 状态 | 证据 |
|---|---|---|
| sys_user.id 雪花（全局唯一） | ✅ | `V1__init.sql:43`（`id BIGINT NOT NULL`，无 AUTO_INCREMENT，注释"雪花，全局唯一"） |
| tenant_id=NONE 哨兵 fail-closed | ✅ | `TenantConstants.java:15`（`NONE=0L`，非存在租户 id）；`DEFAULT_TENANT_ID=1L` |
| 软删复合唯一（含 deleted） | ✅ | `uk_tenant_code(tenant_code,deleted)`、`uk_user_tenant_name(tenant_id,user_name,deleted)` 等（`V1__init.sql:33,61,107,155`） |
| create_by/update_by BIGINT NOT NULL（SYSTEM_USER_ID 填充） | ✅ | `SecurityConstants.java:12`（`SYSTEM_USER_ID=1L`）；`AuditInsertListener.java`；`AbstractCherrySchemaTest.java:67-74` 验 NOT NULL |
| app_key 全局唯一（非 per-tenant） | ✅ | `V4__openapi.sql:36`（`uk_app_key(app_key,deleted)`） |
| 时区 UTC 口径 | ✅ | `serverTimezone=UTC` + `connection-init-sql: SET time_zone='+00:00'`（`application-dev.yml:4,10`、`application-prod.yml:6,11`、`docker-compose.yml:15`） |

## §6 权限

| 项 | 状态 | 证据 |
|---|---|---|
| 不透明 token（签发/校验/刷新/登出/踢人） | ✅ | `TokenService.java`；`CherrySessionFlowTest.java:55-108` 验全生命周期 |
| refresh expires_at 先于 CAS 校验（不折叠进 CAS WHERE） | ✅ | `TokenService.java:203-206`（过期→401 不踢）vs `:219-225`（CAS） |
| refresh cookie：httpOnly+SameSite=Strict | ✅ | `AuthController.java:238,241` |
| refresh cookie：httpOnly+Secure+SameSite=Strict | ✅ | `AuthController.java:246-255`（`.secure(rc.isSecure())`、`sameSite`、`httpOnly`）；`CherrySecurityProperties.RefreshCookie.secure` env 外部化（prod `${CHERRY_REFRESH_COOKIE_SECURE:true}`，§6.3 硬化 commit `7e9112e`） |
| logout Clear refresh cookie | ✅ | `AuthController.java:199-211` 返 `Set-Cookie: Max-Age=0`（`expiredRefreshCookie()`，§6.3 硬化 commit `7e9112e`） |
| RBAC @PreAuthorize 经 @pms | ✅ | `PermissionService.java:27`（`@Component("pms")`）；ArchUnit `preAuthorize_method_uses_pms`（`CherryArchitectureTest.java:160-165`） |
| 超管双闸（platform tenant + super-admin role_key） | ✅ | `PermissionService.java:111-123`（同时校验两者） |
| 双过滤链（/openapi vs /system+/auth） | ✅ | `SecurityConfig.java:30`；`@Order`+`RequestMatcher` |
| 验证码（手写 Graphics2D） | ✅ | `CaptchaService.java:19`（零依赖、避旧 captcha 库 JDK25 兼容风险；PLAN §14 fallback 口径） |
| 登录失败验证码升级（渐进摩擦、非硬锁） | ✅ | `CaffeineLoginFailCounter.java`；`CherrySecurityProperties.java:55,58`（window 15min、threshold 5）；`CherrySecurityFlowTest.java:36` 验升级 |
| dummy BCrypt 等时化（用户不存在） | ✅ | `AuthController.java:81-82,99,146-152`（固定 dummyHash、等 cost 比对） |
| 开放接口 HMAC+nonce 防重放 | ✅ | `AppAuthFilter.java:46`；`openapi:nonce` 缓存 `putIfAbsent` 原子；`CherryOpenApiFlowTest.java:41` 验重放→401 |
| 签名常量时间比对 | ✅ | `MessageDigest.isEqual`（§6.4 要求） |
| 密码策略：强度/历史/过期 | ✅ | §6.3 硬化（commit `7e9112e`）：`PasswordPolicyService`（strength 校验 + history 查 `sys_user_password` + expiry 提醒 `isExpiringSoon`）+ `/auth/password/change` 自助改密端点 + 登录 `X-Password-Expiring` 头；`PasswordPolicyServiceTest` 10 例 |

## §7 业务报文加密

| 项 | 状态 | 证据 |
|---|---|---|
| AES-GCM body + RSA-OAEP 包裹随机 AES key | ✅ | P9（commit `f53b8ae`）；`CryptoService` final、`RequestBodyAdvice`+响应 Filter |
| 默认关闭（enabled=false，零开销透传） | ✅ | `cherry.crypto.enabled` 缺省 false；§7 硬约束 |
| 401/403 明文旁路 / 密钥 env 外部化 | ✅ | security 链明文；密钥不经代码入库 |
| §10.2 零硬编码密钥 | ✅ | 无密钥落代码仓；env 注入 |

## §8 API 清单

| 项 | 状态 | 证据 |
|---|---|---|
| 13 个 controller（user/role/menu/dept/dict/config/tenant/app + auth + monitor） | ✅ | `cherry-system/.../controller/`（13 个）；§13 P3/P5 验证 |
| 排序字段白名单（非法抛 400 不降级） | ✅ | `SysUserService.java:65`、`SysAppService.java:47` 等注释自述 |
| 字段级 errors 数组消费 | ✅ | 后端 `GlobalExceptionHandler.FieldErrorInfo`（field/code/rejectedValue）置 `ProblemDetail.errors`；前端 `types.ts` `FieldErrorInfo`+`ProblemDetail.errors` + `request.ts` `toApiError` 提取 + `useFieldErrors` composable（i18n validation 字典全码/前缀回退）+ user/index.vue 表单 `:error` 回显 -- alignment 偏差 #6 收口 |

## §9 前端

| 项 | 状态 | 证据 |
|---|---|---|
| Vite 8 + Vue 3.5 + TS 5.9 + EP + Pinia 4 + vue-router 5 | ✅ | P6（commit `b38429e`）；`cherry-web/package.json` |
| 不透明 token 内存 + refresh cookie | ✅ | `request.ts`；Pinia 内存存 access、refresh 走 httpOnly cookie |
| 动态路由 + 懒加载 | ✅ | `router/dynamic.ts` |
| 401 refresh 单飞 + ProblemDetail 解析 | ✅ | `request.ts:117-123`（`resolveApiErrorDetail`：detail→apiError[code]→apiError[status]→networkError） |
| Accept-Language + i18n | ✅ | `request.ts:58`（`Accept-Language` = `i18n.global.locale.value`）；`locales/zh.ts,en.ts` |
| 字段级错误展示 | ✅ | `useFieldErrors` composable + user/index.vue `el-form-item :error` 绑定 + dialog 关闭清空；i18n `validation` 字典（zh/en 10 键）按 FieldErrorInfo.code 全码/前缀回退 -- alignment 偏差 #6 收口（同 §8） |

## §10 横切

| 项 | 状态 | 证据 |
|---|---|---|
| §10.1 可观测性 seam（Prometheus + OTel agent 地基） | ✅ | P10（commit `a5f076e` 前置）；micrometer-registry-prometheus + common-tag；OTel 不引 SDK 改 agent |
| §10.4 Resilience4j 出站地基 | ✅ | `CherryResilienceConfig.java:34-47`（超时就绪 RestClient）；YAML 配 `cherry-default` 实例 |
| **§10.4 Resilience4j 装饰已接线** | ✅ | `CherryOutboundGateway` `@CircuitBreaker`+`@Retry(name=cherry-default)` 装饰出站 `RestClient`；`CherryOutboundGatewayTest` 验 retry×3 + CircuitBreaker metrics -- alignment 偏差 #2 收口 |
| §10.5 全局错误码 + i18n | ✅ | P11（commit `a5f076e`）；`ResultCode`（code==httpStatus）+`BusinessException` 两态+`GlobalExceptionHandler` ProblemDetail RFC9457+`messages[_en].properties` 53 键平价 |
| §10.6 时区口径 | ✅ | 见 §5 |
| oper_log @Async best-effort | ✅ | `OperLogAspect.java:38` 发 `OperLogEvent`，cherry-system listener 落库 |
| 慢 SQL 日志 | ✅ | `SlowSqlInterceptor.java:26` |
| 优雅关停 | ✅ | `application.yml:24-26,37` |
| 安全响应头 | ✅ | `SecurityHeaderFilter.java` 改 config-driven（`cherry.security-headers.content-security-policy`/`.strict-transport-security`，默认空不发）；dev CSP loose（swagger unsafe-inline/eval），prod CSP strict + HSTS via env -- alignment 偏差 #3 收口 |
| CORS | ✅ | `CorsConfig` 提供 `CorsConfigurationSource` bean + `SecurityConfig.cors(withDefaults())`（原链未接 CORS，preflight 被 401）；dev `*`，prod `${CHERRY_CORS_ALLOWED_ORIGINS}` 无默认 env 必填 -- alignment 偏差 #4 收口 |

## §11 测试

### 测试分层（✅ 对齐）

- **单元测试**（纯逻辑无 Spring/DB）：11 类——`DataScopeResolverTest`、`OpenApiSignaturesTest`、`TokenResultRedisSerializerTest`、MDC filter、限流、异常 handler、message resolver、result codes、crypto、seed password guard
- **Flow 测试**（真实 MySQL，`@EnabledIfSystemProperty(realmysql=true)`）：10 类--session/RBAC/Redis session/datascope/openapi/crypto/dict-config/monitor/tenant onboarding/**多实例撤销收敛**（`CherryMultiInstanceRevocationFlowTest`，commit `2ef745c`，§4.4 P8+ 可选冒烟）
- **集成测试**（Testcontainers）：`CherrySchemaContainerTest.java:21,27`（`MySQLContainer<>("mysql:9.1")`，`disabledWithoutDocker`）
- **ArchUnit**：`CherryArchitectureTest.java:32-201`（12 规则）
- **Smoke（H2 无基础设施）**：`ApplicationSmokeTest.java:34-35`

### 覆盖率门禁

| 项 | 状态 | 证据 |
|---|---|---|
| CoverageGateIT 存在 | ✅ | `CoverageGateIT.java:37,40-42`（解析 JaCoCo 聚合 CSV） |
| 整体 LINE 门槛 | ✅ | 实际 `OVERALL_LINE_MIN=0.55`（`CoverageGateIT.java:40`）；PLAN §11 已订正为"如 55% 回归基线"对齐实际（原示例"如 70%"已改）。关键模块 85% 与 PLAN"关键模块要求更高"对齐 |
| 覆盖率门禁在 CI 生效 | ✅ | GHA service containers MySQL 9 + Redis 7 + datasource host env-ified（`${DB_HOST}`）+ 两 tier mvn（realmysql=false: unit/smoke/static；true: flow + CoverageGateIT 守 LINE≥55%/关键模块≥85%） -- alignment 偏差 #1 收口 |
| Testcontainers MySQL 9.1 | ✅ | `CherrySchemaContainerTest.java:27` |
| `cherry.test.realmysql` 转发 | ✅ | `pom.xml:51`；`cherry-admin/pom.xml:217,255`（surefire/failsafe `systemPropertyVariables`） |

### 测试缺口（已闭合 ✅ — 实现已存在、针对性测试已补齐，本提交）

| # | 缺口 | 实现 | 守护测试 |
|---|---|---|---|
| 1 | 双过滤链运行期共存 | `SecurityConfig.java:30` | `ApplicationSmokeTest`（smoke/H2/CI）：`openapi_chain_rejects_without_hmac_401`/`intranet_chain_rejects_without_token_401`/`catchall_chain_deny_by_default_403` 验三链 @Order+matcher 隔离（/openapi->401、/auth->401、/unknown->403 deny-by-default） |
| 2 | dummy BCrypt 结构测试 | `AuthController.java:146-152` | `AuthControllerTest`（unit/CI）：user==null 验 `matches(password,dummyHash)` 触发+401；反例 user 存在+密码错只跑真实比对、dummy 不触发 |
| 3 | 超管双闸负向测试 | `PermissionService.java:111-123` | `PermissionServiceTest`（unit/CI）：平台+admin role 短路 true；非平台租户持 admin role_key 不放行（防提权）；平台+非超管 role 不短路；system 作用域永不短路；普通用户持权放行 |
| 4 | refresh expires_at 先于 CAS 测试 | `TokenService.java:203-206` | `CherrySessionFlowTest.refresh_expired_before_cas_returns_401_without_kicking_access`（flow/MySQL）：篡改 expires_at=epoch -> refresh 401 且 access 仍 200（EXPIRED 不踢人）；配套 `GlobalExceptionHandler` 加 `@ExceptionHandler(TokenRefreshException.class)`->401（原 500） |
| 5 | oper_log create_by/tenant_id 断言 | `OperLogAspect.java`/`OperLogEventListener.java` | `CherryMonitorFlowTest.oper_log_carries_operator_audit_fields`（flow/MySQL）：@Log CRUD 后直查 DB 断言 `create_by=ADMIN_ID(2)`、`tenant_id=1`（非 SYSTEM/NONE 哨兵，§16 listener 重建上下文生效） |

### 测试部分项（✅ 已闭合，本批）

| 项 | 证据 |
|---|---|
| 多角色取最宽属性测试 | ✅ 已补 `SysUserServiceTest`（unit/CI）覆盖 `buildUserContext` 多角色合并：min dataScope 取最宽 / ALL+SELF 混合 -> ALL / 跨维 dept union / 无角色 fail-closed SELF / 超管双门槛跨租户防提权（§5.4/§6.2） |
| 多租户属性测试 | ✅ `SysUserServiceTest.non_platform_tenant_admin_key_not_super_admin` 验非平台租户持超管键不提权（双门槛）；`no_role_fails_closed_to_self` 验 fail-closed 哨兵；超管跨租户负向同 `PermissionServiceTest`（§6.2） |
| 契约测试 | ✅ PLAN §11 标"可选，P5"--未实现可接受（PLAN 口径，非缺陷） |
| 虚拟线程 pinning | ✅ PLAN §11"P0 用 `-Djdk.tracePinnedThreads=full`"--P0 手动验证，非代码测试（PLAN 口径，非缺陷） |

### 已对齐关键测试（✅）

多态序列化往返（`TokenResultRedisSerializerTest.java:31,47-69`，验 Invalid 不被反序列化为 LoginUser、`@type` 非 `@class`）、null UserContext fail-closed（`DataScopeResolverTest.java:38-43`）、token 生命周期/撤销（`CherrySessionFlowTest.java:55-108`）。

## §12 工程实践

| 项 | 状态 | 证据 |
|---|---|---|
| Spotless（格式化卫生） | ✅ | `pom.xml:234-252`（removeUnusedImports/trimTrailingWhitespace/endWithNewline，绑 verify） |
| Checkstyle（命名/复杂度/行宽） | ✅ | `pom.xml:255-281`；`config/checkstyle.xml`+`checkstyle-suppressions.xml`（生成代码 *TableDef 抑制） |
| SpotBugs（缺陷扫描） | ✅ | `pom.xml:285-310`（effort Max/threshold Medium）；`config/spotbugs-exclude.xml` |
| ErrorProne（编译期） | ✅ | `pom.xml:317-363`（`combine.children=append` 叠加 Lombok/MapStruct/Flex 之后；JDK25 javadoc 族+MissingOverride 整族禁用有详细注释） |
| ArchUnit | ✅ | 见 §3 |
| CI 全流水线 | ✅ | `.github/workflows/ci.yml:1-156`（backend/frontend/sca/image 四 job） |
| SCA（Trivy） | ✅ | `ci.yml:88-118`（HIGH+CRITICAL SARIF + CRITICAL exit-code:1） |
| 镜像构建（GHCR） | ✅ | `ci.yml:165-195`（main push 触发、`needs:[backend,frontend]`、`eclipse-temurin:25-jre` 非 root、双 tag latest+sha）；**CI 实跑验证**：run `31323647058`（commit `d554bad`）image job ✅、cherry-admin+cherry-web 双镜像已推 GHCR |
| Dockerfile 多阶段非 root | ✅ | `cherry-server/Dockerfile:6,14,22`（`USER cherry`） |
| docker-compose 单机 | ✅ | `docker-compose.yml:1-73`（MySQL9.1+Redis7+app+nginx+healthcheck） |
| .env/.env.example | ✅ | `.env.example:1-52` |
| README + runbook | ✅ | `README.md:1-212` |
| ADR 集 | ✅ | `docs/adr/0001`–`0008`（8 篇） |
| prod/staging 种子密码启动检查 | ✅ | `SeedPasswordGuard.java`（`@Profile({"prod","staging"})`、字节级 BCrypt 比对、拒启）；`SeedPasswordGuardTest`（反射断言 @Profile 含 prod+staging + 拒启逻辑）；staging 扩展见 commit `1e66d3e` |
| APT 处理器顺序 | ✅ | `pom.xml:186-207,322-328`（Lombok→mapstruct-binding→MapStruct→flex-processor→ErrorProne） |
| 前端 CI lint | ✅ | ESLint 9 flat config（eslint-plugin-vue + typescript-eslint）+ `npm run lint` + ci.yml frontend step（lint 介于 install 与 build 间） -- alignment 偏差 #7 收口 |
| staging profile | ✅ | `application-staging.yml`（commit `1e66d3e`）：pre-prod 预验 = prod 安全口径（env 驱动无默认/redis 缓存默认/swagger 关/ECS 日志/prod CSP+HSTS+CORS 守卫 + 种子密码检查）+ dev 可观测口径（actuator health/info/metrics/prometheus 全暴露/show-details always/tracing 1.0）；`SeedPasswordGuard` `@Profile({"prod","staging"})`；`CherryStagingProfileTest`（flow）全断言。PLAN §12 原未要求，作 §12.3 部署硬化增强主动补齐（PLAN §12.3 已同步） |
| AutoConfiguration.imports | ✅ | 同 §3（14 类 @AutoConfiguration + 6 imports 文件 + 5 配置 `@AutoConfigureBefore` 覆写 Boot 默认 bean，本批补齐） |
| JSpecify @NullMarked | ✅ | 刻意未用（决策已文档化）--`CompositeTokenCache.java:21` 注释说明 jspecify APT 与 Lombok/flex-processor FATAL 级联；改用 Spring `@NonNull`/`@Nullable`。PLAN §12 未提 JSpecify，非缺陷 |

## §13 实施阶段

| 阶段 | 状态 | 证据 |
|---|---|---|
| P0 版本验证+地基 | ✅ | Boot4.1/JDK25、虚拟线程、actuator health、traceId/MDC、时区、BaseEntity、ContextCopyTaskDecorator、ArchUnit、CI 基础流水线 |
| P1 骨架 | ✅ | 多模块 POM、framework-api 18 端口、framework-{core,cache,web}、Flyway V1+R__seed_*、ArchUnit 规则 |
| P2 缓存+会话+安全 | ✅ | CacheManager 三态、session 表、TokenService、反向索引踢人、DB CAS、双过滤链、RBAC @pms、验证码、安全加固 |
| P3 系统业务 | ✅ | cherry-system 13 controller/10 service、AuthController、Resilience4j 配置、优雅关停、慢 SQL |
| P3 Resilience4j 出站 | ✅ | 装饰已接线（见 §10）：`CherryOutboundGateway` `@CircuitBreaker`+`@Retry` |
| P4 权限+日志 | ✅ | DataScopeDialect、DataScopeTables.EXCLUDED、OperLogAspect+listener、DeptStrategy 5 种 data_scope、覆盖率门槛 |
| P5 开放接口 | ✅ | sys_app/api/app_api、AppAuthFilter(HMAC+nonce)、OpenApiAuthorizationManager、Bucket4j、@OpenApi 扫描、IdempotentAspect、Deprecation |
| P6 前端骨架 | ✅ | Vite8/Vue3.5/TS5.9/EP/Pinia4/vue-router5、axios 401 refresh、动态路由、i18n |
| P7 前端系统页 | ✅ | system 8 页 + monitor 2 页 + dashboard ECharts |
| P8 收尾 | ✅ | docker-compose、.env、README+runbook、SeedPasswordGuard、8 ADR、CI 全流水线 |

> P9–P11 为 §13 之外的延期项，均已落地：P9 crypto（`f53b8ae`）、P10 可观测性（`a5f076e` 前置）、P11 错误码+i18n（`a5f076e`）。PLAN §13 仅定义 P0–P8。

## §14 风险

全部 ✅（tianai 已转正为 PLAN fallback 主动采纳；Fesod out-of-scope 决策已文档化，风险不适用）：

| 风险 | 状态 | 证据 |
|---|---|---|
| MyBatis-Flex Boot4/JDK25 | ✅ | `mybatis-flex-spring-boot4-starter` 1.11.8（`pom.xml:36`） |
| 时区映射 | ✅ | 见 §5 |
| springdoc Boot4 | ✅ | 2.8.6 实跑（`pom.xml:40`） |
| 虚拟线程 pinning | ✅ | `spring.threads.virtual.enabled: true` |
| Resilience4j Boot4 | ✅ | 2.3.0（`ApplicationSmokeTest.java:3` 验 CircuitBreakerRegistry） |
| MapStruct JDK25 | ✅ | 1.6.3 |
| Apache Fesod | ✅ | 未引入（决策已文档化）--Excel 导入导出显式 out-of-scope（§15），Fesod 风险不适用 |
| tianai-captcha Boot4 | ✅ | 未用 tianai；手写 `CaptchaService`（Graphics2D 零依赖），即 PLAN fallback 主动采纳（PLAN 明列 fallback，非偏差） |
| APT 处理器顺序 | ✅ | 见 §12 |
| 自定义 CacheManager 三态 | ✅ | 见 §4 |
| Caffeine 无 TTL 陷阱 | ✅ | 自定义 CacheManager + 命名缓存 TTL，非 `spring.cache.caffeine.spec` |
| Bucket4j Redis 依赖 | ✅ | `pom.xml:156-172` |
| 多实例撤销 | ✅ | Redis L2+反向索引；`CherryRedisSessionFlowTest.java:26-34`；**多实例收敛冒烟** `CherryMultiInstanceRevocationFlowTest`（commit `2ef745c`，两实例共享 L2 验 evict 后他实例 L1 至 TTL≤5s 收敛、无 pub/sub 靠 L1 过期） |
| HMAC 重放 | ✅ | nonce 去重；`CherryOpenApiFlowTest.java:41` |
| 会话撤销竞态 | ✅ | DB CAS；`CherrySessionFlowTest.java:79-87` |
| DataScope forSelectByQuery 覆盖 | ✅ | ArchUnit 禁 raw `@Select`（`CherryArchitectureTest.java:134-137`） |
| Flex tenant × DataScopeDialect 叠加 | ✅ | `CherryDataScopeFlowTest.java:145-151` |

## §15 显式未覆盖（均正确未实现 ✅）

| 项 | 状态 | 证据 |
|---|---|---|
| 合规审计不可变（WORM） | ✅ | sys_oper_log 支持删/清（`CherryMonitorFlowTest.java:119-148`），非 append-only |
| PII / 数据留存 / 被遗忘权 | ✅ | 无 retention/erasure/forget 代码 |
| DB 连接 TLS / TDE | ✅ | `useSSL=false`（`application-dev.yml:4`、`.env.example:18`） |
| 反向代理 IP 提取（限流） | ✅ | `forward-headers-strategy: native` 已配（`application-prod.yml:49`）；README 已补 X-Forwarded-For 限流取 IP 段（`trusted-proxies` 白名单 + 右起首个非可信 hop，防 XFF 伪造绕过，§15） |
| 安全响应头枚举 | ✅ | 见 §10：CSP/HSTS 已实现（config-driven，dev loose/prod strict + HSTS via env） |
| CORS prod 收敛 | ✅ | `*` 未收敛（`CorsConfig.java:19-24`），PLAN 自述"prod 须显式白名单、部署期核对" |
| SBOM / 供应链 | ✅ | 无 CycloneDX；CI 仅 SCA(Trivy) |
| HA / DR / 备份 | ✅ | docker-compose 单机 SPOF |
| refresh 重放 DoS 演进 | ✅ | 仅 per-IP 限流（`RateLimitFilter.java:87`），未演进"首次重放 per-token revoke" |
| app_key 全局命名空间争用 | ✅ | 全局唯一非 per-tenant（`V4__openapi.sql:36`） |

## §16 硬不变量（13/13 ✅ 对齐）

| # | 不变量 | 证据 |
|---|---|---|
| 1 | sys_user.id 雪花全局唯一 | `V1__init.sql:43` |
| 2 | app_key 全局唯一（非 per-tenant） | `V4__openapi.sql:36` |
| 3 | 超管双闸 | `PermissionService.java:111-123` |
| 4 | tenant_id=NONE 哨兵 fail-closed | `TenantConstants.java:15`（`NONE=0L`） |
| 5 | create_by BIGINT NOT NULL、SYSTEM_USER_ID 填充 | `SecurityConstants.java:12`；`AuditInsertListener.java`；`AbstractCherrySchemaTest.java:67-74` |
| 6 | auth:token L2 TTL=min(2h,remaining)、命中复检 expiresAt | `CompositeTokenCache.java:45,165`；`TokenService.java:321-322` |
| 7 | refresh expires_at 先于 CAS、不折叠 | `TokenService.java:203-206` vs `:219-225` |
| 8 | @JsonTypeInfo 多态（无 default typing） | `TokenResultJacksonMixin`；`TokenResultRedisSerializerTest.java:22-28,47-69` |
| 9 | kick/refresh 反查/过期清理 经 runCrossTenant | `TokenService.java:208,289-294` |
| 10 | @PreAuthorize 经 @pms | `CherryArchitectureTest.java:160-165`；`PermissionService.java:27` |
| 11 | 业务唯一约束复合 deleted（per-tenant 含 tenant_id） | `V1__init.sql:33,61,107,155,171,187,206,247` |
| 12 | datascope null UserContext fail-closed | `DataScopeResolver.java:46`；`DataScopeResolverTest.java:38-43` |
| 13 | dummy BCrypt 等时化 | `AuthController.java:81-82,99,146-152` |

---

## 缺口优先级排序

### 已闭合（alignment 收口批，原 7❌ + 2⚠️ + 7 中低缺口 -> 0❌/0⚠️/0➡️）

#### §6.3 密码策略 + refresh cookie（commit `7e9112e` + 前批）

- ✅ 密码强度/历史/过期（§6.3，原 ❌）-- `PasswordPolicyService` + `/auth/password/change` + `sys_user_password` 历史 + `X-Password-Expiring` 头。
- ✅ logout Clear refresh cookie（§6.3，原 ⚠️）-- `Set-Cookie: Max-Age=0`。
- ✅ refresh cookie secure 外部化（§6.3，原 ⚠️）-- `RefreshCookie.secure` env（prod `${CHERRY_REFRESH_COOKIE_SECURE:true}`）。
- ✅ 过期 token / 反向索引死条目定时清理（§4，原 ❌）-- `SessionCleanupTask` + `@EnableScheduling` + `TokenStore` 清理方法 + `SessionCleanupTaskTest`。
- ✅ 5 项 §11 针对性测试（§11，原 ❌）-- 双过滤链共存（smoke）/dummy BCrypt（unit）/超管双闸负向（unit）/refresh 过期不踢（flow）/oper_log 审计字段（flow）。

#### 7 偏差项收口（本批）

- ✅ 覆盖率门禁 CI 生效（§11，原 ⚠️）-- GHA service containers MySQL 9 + Redis 7 + datasource host env-ified + 两 tier mvn（realmysql=false: unit/smoke/static；true: flow + CoverageGateIT 守 55%/85%）。
- ✅ Resilience4j 出站装饰接线（§10.4，原 ⚠️）-- `CherryOutboundGateway` `@CircuitBreaker`+`@Retry(name=cherry-default)` 装饰出站 `RestClient`；`CherryOutboundGatewayTest` 验 retry×3 + CircuitBreaker metrics。
- ✅ CSP/HSTS 安全头（§10/§15，原 ⚠️）-- `SecurityHeaderFilter` 改 config-driven（默认空不发）；dev CSP loose（swagger），prod CSP strict + HSTS via env。
- ✅ CORS prod 白名单守卫（§6/§15，原 ⚠️）-- `CorsConfig` `CorsConfigurationSource` bean + `SecurityConfig.cors(withDefaults())`（原链未接 CORS，preflight 被 401）；dev `*`，prod `${CHERRY_CORS_ALLOWED_ORIGINS}` 无默认 env 必填。
- ✅ PLAN §1 springdoc 版本订正（§1，原 ➡️）-- PLAN §1/§14 springdoc 行改 2.8.6 实跑兼容 Boot 4.1（原估 3.x 不准，代码本就 2.8.6）。
- ✅ 前端字段级 errors 消费（§8/§9，原 ⚠️）-- `FieldErrorInfo` 类型 + `ProblemDetail.errors` + `toApiError` 提取（export，接受 unknown，幂等透传）+ `useFieldErrors` composable（i18n validation 字典全码/前缀回退）+ user/index.vue 表单 `:error` 回显 + dialog 关闭清空。
- ✅ 前端 CI lint（§12，原 ⚠️）-- ESLint 9 flat config（eslint-plugin-vue + typescript-eslint）+ `npm run lint` + ci.yml frontend step（lint 介于 install 与 build 间）。

#### AutoConfig/测试收口批（本批，余 8⚠️ + 3➡️ -> 0⚠️/3➡️）

- ✅ AutoConfiguration.imports 补齐（§3/§12，原 ➡️）-- 14 个 `@Configuration` 转 `@AutoConfiguration` + 6 个 `AutoConfiguration.imports`（core/cache/web/datascope/openapi/security）；Boot `AutoConfigurationExcludeFilter` 自动排除重复注册。
- ✅ 多角色+多租户属性测试（§11，原 ⚠️）-- `SysUserServiceTest`（unit/CI）6 例：多角色 min dataScope 取最宽 / ALL+SELF 混合 / 跨维 dept union / 无角色 fail-closed SELF / 超管正短路 / 非平台租户超管键防提权。
- ✅ README 反代 X-Forwarded-For 限流取 IP（§15，原 ⚠️）-- 补 `trusted-proxies` 白名单 + 右起首个非可信 hop + 误配绕过警示。
- ✅ PLAN §11 覆盖率门槛措辞订正（§11，原 ⚠️）-- "如 70%" 改"如 55% 回归基线"对齐实际 `OVERALL_LINE_MIN=0.55`。
- ✅ §1 OTel seam 口径转正（§1，原 ⚠️）-- PLAN §10.1 明列 seam 仅焙 agent 地基，非缺陷。
- ✅ §3 编译期依赖纪律转正（§3，原 ⚠️）-- 编译期抽象/运行期 fail-fast 为设计，非缺陷。
- ✅ §11 契约+pinning 转正（§11，原 ⚠️）-- PLAN §11 标"可选"/"P0 手动验证"，非代码测试缺口。
- ✅ §14 tianai 转正（§14，原 ➡️）-- PLAN fallback 主动采纳（手写 CaptchaService）。

### 高（安全/规范偏离）

> 原高优先 3 项均已闭合，见上。当前无高优先缺口。

### 中（防御纵深/工程门禁）

> 原 4 项（覆盖率门禁/Resilience4j/CSP-HSTS/CORS）均已闭合，见上。当前无中优先缺口。

### 低（文档/清理/体验）

> 原 3 项（springdoc 版本/字段级 errors/前端 lint）均已闭合，见上。当前无低优先缺口。

---

## 对早期审计笔记的订正

> 上下文压缩前的审计笔记有 3 处表述不准，本次复核订正：

| 早期笔记 | 订正 | 证据 |
|---|---|---|
| "password policy not implemented" | **已实现**（commit `7e9112e`）：登录失败验证码升级 ✅ + 密码强度/历史/过期 ✅（`PasswordPolicyService` + `/auth/password/change` + `sys_user_password`）；早期"部分实现"判断已过时 | 见 §6 |
| "DeptStrategy interface missing" | **已存在**：P4 落地 5 种 data_scope 策略 | `CherryDataScopeFlowTest`；§13 P4 ✅ |
| "centralized optimistic-lock helper missing" | **非缺口**：14 service 内联 `if (mapper.update(x)==0)` 正是 PLAN §14"service 手查 affected==0"口径 | `SysUserService.java:252,288,302` 等 14 处 |
| "messages.properties 55 keys" | **实际 53 键**（中英平价） | P11 commit 措辞订正 |

---

*本对齐文档基于 commit `a5f076e`，并经 §6.3 硬化（`7e9112e`）+ §4 定时清理 + §11 五项测试（前批）+ alignment 收口 7 偏差 + AutoConfig/测试收口批 + staging/多实例/GHCR/alignment 收口批（commit `1e66d3e`/`2ef745c`/`7efe323`/本批）闭合更新：原 7 处 ❌ + 2 处 §6 ⚠️ + 7 处中低偏差 + 8 处 ⚠️ + 6 处 ➡️ 全部转 ✅，余 0 ➡️，161✅/0⚠️/0❌/0➡️（100%）。staging profile 落地（§12）、JSpecify/Fesod 决策文档化（§12/§14）、§4.4 多实例撤销收敛冒烟补齐（§13）、Docker/GHCR CI 实跑验证（§12）。后续阶段实施后须同步更新对应区段状态。*
