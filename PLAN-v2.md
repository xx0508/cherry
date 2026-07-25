# cherry 脚手架实施方案 v2

> 后端 cherry-server（Spring Boot 4.1.0 + JDK 25 + MyBatis-Flex）｜前端 cherry-web（Vue3 + Element Plus 2.14.3 + Vite + Pinia + Vue Router）

## 0. 目标与范围

**目标**：企业级可复用的后台管理系统基础脚手架。把系统层**地基做厚**——早焙入便宜、后补极贵的横切关注点（架构约束 / 可观测性 / 审计 / 配置外部化 / 幂等 / 弹性 / 测试金字塔 / 质量门）。

**当前范围（系统层）**：RBAC + 部门数据范围、基础设施、开放接口框架、横切地基。业务模块后续横向扩展。

**显式延后（功能层）**：多租户、ABAC、业务报文加密、业务模块——不在当前范围造大而全。

**硬约束（不降级）**：Boot 4.1.0 + JDK 25 绝对不降级到 Boot 3.x / JDK 21。任一关键库不兼容时，处置严格限于单库层面（fork/patch 或换等价库），平台版本不动。无平台降级逃生口。

**设计原则**：
- **显式优于隐式**：不透明 token、非全局 SQL 改写、显式数据范围。
- **DB 为事实源，缓存仅读加速**：会话原子性交给 DB，无需 Lua、无需双写。
- **依赖倒置**：跨切面模块经 SPI 端口取上下文，不依赖具体实现。
- **fail-fast 优于静默降级**：安全/正确性退化须显式报错。
- **分层**（DDD-lite / Clean Architecture）：`common`=纯 Java 内核 → `framework-api`=SPI 契约 → `framework-*`=技术实现 → `system`=业务；依赖单向自上而下。

---

## 1. 技术栈

### 后端
| 组件 | 版本 | 备注 |
|---|---|---|
| JDK | 25 | temurin-25 |
| Spring Boot | 4.1.0 | Framework 7 / Security 7 |
| MyBatis-Flex | 最新 | starter `mybatis-flex-spring-boot4-starter` 已发布（已查官方 maven.md）；须显式加 `spring-boot-starter-jdbc`（starter 不再含 datasource autoconfigure）。P0 实跑验证 Boot 4.1.0/JDK 25 + mybatis-spring 兼容 Spring 7。注解属性已核对 column.md：`@Column(isLogicDelete=true)`/`@Column(version=true)` 正确；乐观锁冲突返回 affected=0、不自动抛异常（仅 version 为 null 抛 `ENTITY_VERSION_NULL`）；`mybatis-flex-processor` APT 生成 `TableDef`。数据权限用 Flex 内置 `IDialect`（Flex 无 `DataPermissionProcessor`，见 §3.4）。回退梯度（仅 starter 缺失/有 bug）：① `mybatis-flex-core`+自写 `@AutoConfiguration`；② 退 `mybatis-spring-boot-starter`+自封装 BaseMapper（末选） |
| MySQL Connector/J | 9.x | |
| HikariCP | Boot 自带 | 调优见 §7.4 |
| Caffeine | 最新 | 默认缓存 |
| Redis (Lettuce) | Boot 自带 | **可选**，引入即接管 |
| Bucket4j | 8.x（8.19+） | 本地/Redis 双实现，随 `spring.cache.type` 耦合（§4.3）：`bucket4j_jdk17-core`（core）+ `bucket4j_jdk17-lettuce`+`bucket4j_jdk17-redis-common`（cache，optional）；**`bucket4j_jdk17-redis` 聚合包勿直接用** |
| MapStruct | 1.6.x | P0 验证 JDK 25 |
| Lombok | 1.18.x | P0 验证 JDK 25（与 JDK 强绑定，以实跑为准） |
| Flyway | Boot 自带 | §3.3 |
| springdoc-openapi | 3.x | P0 验证 Boot 4（2.x 是 Boot 3 的） |
| validation starter | Boot 自带 | **显式加**（`starter-web` 不再传递，§9 `@Valid` 依赖之） |
| ShedLock | 5.x | 多实例可选（§4.2 过期清理协调） |
| Resilience4j | 2.x | P0 验证 Boot 4；§7.4 |
| Micrometer | Boot 自带 | Prometheus 为可选 seam（§7.1） |
| tianai-captcha | 最新 | 行为验证码；P2 验证 Boot 4 starter，不兼容则核心库+自接 Spring Cache |
| 测试 | JUnit 5 + AssertJ + Testcontainers + ArchUnit + JaCoCo | §8 |
| 静态分析 | Spotless + Checkstyle + SpotBugs + ErrorProne | §8 |
| Excel | Apache Fesod（孵化中） | `org.apache.fesod:fesod-sheet`，API 同 EasyExcel；P0 核对 JDK 25/Boot 4 + POI 5.5.1 冲突 + 传递 Ehcache 不被 `CacheAutoConfiguration` 误拾（§4.1 已排除之） |

> **版本钉死**：表中"最新"项 P0 通过后回填确切版本号、经父 POM `<properties>` 锁定，防"最新"漂移引入回归。
>
> **类型与 ORM 约定**：不可变数据（DTO/VO/配置/`Result<T>`/查询参数）用 record；可变实体用 Lombok `@Data`/`@Setter`（实体 `@EqualsAndHashCode(of="id")`，避免 `version`/`deleted` 进 equals 误伤 Set/Map key）；DI 用 `@RequiredArgsConstructor`、日志 `@Slf4j`。
>
> **APT 处理器排序（canonical）**：`annotationProcessorPaths` = Lombok + `lombok-mapstruct-binding` + MapStruct + `mybatis-flex-processor` + ErrorProne；P0 验证四者同编译不冲突。
>
> 基础设施统一走 Spring `@AutoConfiguration`（`AutoConfiguration.imports` 登记），不裸用 `ServiceLoader`。密码 BCrypt；会话 token 落库（DB 事实源，§4）；鉴权用**不透明 token**（非 JWT，无需 JJWT）。Mongo/ES 不进默认脚手架。

### 前端
Vue 3.5 / Element Plus 2.14.3 / Vite / Pinia / Vue Router / TypeScript 5 / axios 1 / unplugin-auto-import + unplugin-vue-components / @vueuse/core / nprogress / js-cookie / echarts / vue-i18n。版本号更新快，P6 接入时核对实际可用版本。

### JDK 25 / Boot 4 特性落地
| 特性 | 用法 |
|---|---|
| 虚拟线程 | `spring.threads.virtual.enabled`（P0 确认 Boot 4 属性名）；Tomcat 请求线程 + `@Async`；P0 验证 Connector/J 9.x 不 pin 虚拟线程（`-Djdk.tracePinnedThreads=full`，必要时 DB 密集任务走平台线程池） |
| record / sealed + switch 模式匹配 / record pattern | DTO/VO/配置/`Result<T>`；类型枚举分发；日志事件解析 |
| JSpecify `@NullMarked` | 包级空安全（Spring 7 已采用）；MapStruct 生成代码默认不带空标注，P0 留意告警 |
| RestClient / @HttpExchange | 替代 RestTemplate，统一经 Resilience4j 装饰（§7.4） |
| ProblemDetail (RFC 9457) | 全局异常标准化错误体（§9） |
| Spring Security 7 `AuthorizationManager` | 自定义功能级 + 请求级鉴权（§5） |
| 结构化日志 + traceId/MDC | §7.1；虚拟线程下配 `TaskDecorator` 跨线程传递 MDC + SecurityContext |
| 优雅关停 | Boot 4 graceful shutdown + 超时（§7.4） |

> 具体属性名/API 以 P0 实跑为准。

---

## 2. 模块架构

### 2.1 模块树
```
cherry-server/
├─ pom.xml                     # 父 POM：版本 + pluginManagement + dependencyManagement
├─ cherry-common/              # 纯 Java 内核（JDK only）
│   └─ result/ exception/ enums/ constant/ model/ validator/ utils/
├─ cherry-framework/           # 聚合 POM，下列基础设施子模块
│   ├─ cherry-framework-api/       # SPI 契约层（纯 Java 接口，仅依赖 common）
│   ├─ cherry-framework-core/      # MyBatis-Flex 配置 + BaseEntity + 审计 listener + RateLimiter 端口
│   ├─ cherry-framework-cache/    # 自定义 CacheManager（Caffeine/Redis/none 三态）+ CacheSpec 贡献
│   ├─ cherry-framework-web/      # 全局异常/CORS/安全头/Jackson + DomainEventPublisher 适配
│   ├─ cherry-framework-security/ # 内网鉴权链 + TokenService + RBAC + 验证码
│   ├─ cherry-framework-datascope/ # Flex IDialect 数据权限
│   ├─ cherry-framework-log/       # @Log + OperLogAspect（发 OperLogEvent）
│   └─ cherry-framework-openapi/   # /openapi 鉴权链 + @OpenApi 扫描
├─ cherry-system/              # RBAC + 开放接口管理（内聚：domain/mapper/service/controller 自带）
└─ cherry-admin/               # 纯启动壳：main + yml + Flyway；不含功能 controller
```

**模块语义**：
- `common`：纯 JDK，不含 Spring/MyBatis/Security/Redis/Web。放 `Result<T>`/异常/枚举/常量/`PageQuery`/工具——真正稳定的领域基础库。
- `framework-api`：纯 Java 接口 + 端口 DTO，仅依赖 `common`。换实现不污染 `common`。
- `framework-*`：技术实现，各为独立 `@AutoConfiguration`。
- `cherry-system`（及将来 `cherry-business-*`）：自包含功能模块，自带 controller+service+mapper。
- `cherry-admin`：纯启动壳（main/yml/Flyway/component-scan），不含功能 controller。

### 2.2 依赖图（DAG，无环，自上而下）
```
admin              -> system(+将来 business-*) + 所需 framework-*    # 纯启动壳
system             -> framework-web/security/datascope/log/cache       # 内聚：自带 controller，不拆 system-api
framework-openapi  -> framework-api, framework-core                   # /openapi 链自有；与 security 互不引用
framework-security -> framework-api, framework-core                   # 经端口取上下文 + Spring Cache + DB
framework-core     -> framework-api                                    # 经 CurrentUserProvider 取用户
framework-cache    -> common                                           # 配 CacheManager + CacheSpec；不感知业务；不经 DB
framework-datascope-> framework-api, framework-core                   # Flex IDialect 需 mybatis-flex 类型
framework-log      -> framework-api                                    # 经 DomainEventPublisher 发事件
framework-web      -> framework-api, common                            # + web/jackson；DomainEventPublisher 适配
framework-api      -> common
common             -> (JDK only)
```

**关键约束**：
- **依赖倒置（DIP）**：`core`/`datascope`/`log` 需要"当前用户/事件"时，依赖 `framework-api` 的 `CurrentUserProvider`/`DomainEventPublisher` 端口，**不依赖 `framework-security` 实现**。缓存一律走 Spring `CacheManager`（标准抽象，无自定义 `CacheStore`）。
- **security 与 openapi 互不依赖**：两条 `SecurityFilterChain` 各自独立 `@Bean`、靠 `RequestMatcher`+`@Order` 共存，编译期互不引用（openapi 需 spring-security 类型，走外部依赖，不经 framework-security 模块）。访问 `cherry-system` 的表统一经 `framework-api` 端口。
- **security/openapi 编译期不依赖 cache 模块**：只用 Spring `CacheManager` 标准类型 + DB；引用 `common/CacheConstants` 的缓存名常量。`framework-cache` 必须始终在场（缺席即 fail-fast，§4.1）。
- **事件流向**：`OperLogEvent` 类型在 `framework-log`（producer），`cherry-system` `@EventListener` 落库（consumer→producer 正向）；`framework-log` 经 `DomainEventPublisher` 端口发布，不直接耦合 Spring 事件 API。
- **登录编排**：登录流程在 `cherry-system`（`SysUserService.loadForLogin` 构造 `UserContext`、`TokenService.issue` 组装 `LoginUser`），非 framework-security。

### 2.3 ArchUnit 约束（编译期强制，§8）
把上述 DAG 固化为可执行规则，反向依赖 CI 直接红：
- `common` JDK only：不得依赖 `org.springframework.*`/`com.mybatisflex.*`/任何内部模块。
- `framework-api` 仅依赖 `common`。
- `framework-core`/`datascope`/`log` **不得依赖 `framework-security`**（经端口）。
- `framework-security` 与 `framework-openapi` **互不依赖**；二者**不得依赖 `framework-cache`**。
- `framework-openapi` **不得依赖 `cherry-system`**（经 `AppCredentialPort`/`OpenApiAuthPort`/`OpenApiRegistryPort` 端口）。
- 任一 `framework-*` 不依赖 `cherry-system`/`cherry-admin`。
- web 控制器注解（`@RestController`/`@RequestMapping`）**仅出现在功能模块**（`cherry-system`/将来 `cherry-business-*`）；`framework-*`/`common`/`framework-api`/`cherry-admin` 均不得定义。controller-cohesion 规则 P3 `cherry-system` 出现后始可执行；P0/P1 只覆盖 framework-* 层化。

### 2.4 framework-api SPI 契约

`framework-api` 只放纯 Java 接口 + 端口 DTO（仅依赖 `common`）。**下述端口的实现一律落 `cherry-system`**（拥有相关 `sys_*` 表）；`framework-*` 编译期只依赖 `framework-api` 接口 + spring-security 等外部类型，不依赖 `cherry-system`。

- **`CurrentUserProvider`**：`UserContext current()`。`UserContext` 为纯 Java record，携带 `userId/username/deptId/deptIdSet/dataScope/roles`。
  - **统一契约**：任一实现（security 的 `SecurityCurrentUserProvider` 与 fallback）都须**先查 `UserContextHolder`**（ThreadLocal 持 `UserContext`，定义于 `framework-api`，使 `runAsSystem` 生效），再回退各自来源（security 读 `SecurityContextHolder`、fallback 返回 null）。
  - **null 分流**：审计 listener（`framework-core`）填**系统账号 id**（`SecurityConstants.SYSTEM_USER_ID`，`create_by`/`update_by` NOT NULL 不填 null，§3.1），不报错；datascope **fail-closed**——null `UserContext` + 受约束表 select 抛 `DataScopeContextRequiredException`（不退化为见全量，§3.4）。批处理需全量时显式 opt-in：`UserContext.systemScope()` 返回 `dataScope=ALL` 上下文，经 `UserContextHolder.runAsSystem(()->...)` 推送由 provider 消费。web 路径 security 提供真实 UserContext 永不 null。
  - **fallback impl**：`framework-security` 缺席时由 `framework-core` 经 `@ConditionalOnMissingBean`+`@ConditionalOnNotWebApplication` 注册（仅非 web 批处理场景生效）。叠加非 web 条件的目的：单 `@ConditionalOnMissingBean` 会在 web 场景也静默注册 fallback、掩盖漏配；叠加后 web 应用漏带 `framework-security` 时 fallback 不注册 → `InsertListener` 注入 `CurrentUserProvider` 找不到 bean → 启动期 `NoSuchBeanDefinitionException` = **fail-fast**（与 `DomainEventPublisher`/framework-cache 同口径）。
- **`UserSessionPort`**：`long currentTokenVersion(userId)` / `void bumpTokenVersion(userId)`。`TokenService` 经此端口读写 `sys_user.token_version`（`sys_user` 归 `cherry-system`）。**kick 统一入口**：`TokenService.kick(userId)` 内部调 `bumpTokenVersion` 做 DB bump + 驱逐 `auth:version`，不直接碰 `sys_user`、是唯一 kick 入口（§4.2）。
- **`LoginUserLoadPort`**：`UserContext loadByUserId(userId)`。`auth:token` 缓存 miss 时 `TokenService` 经此端口取 `UserContext` 并补 token 元数据（tokenId/expires/**tokenVersion 快照**，来自已查的 `sys_token`）组成 `LoginUser` 回填。**快照须随 `LoginUser` 入 `auth:token` 缓存**：踢人只 bump `token_version`+驱逐 `auth:version`、不驱逐 `auth:token`（无反向索引），故缓存命中路径须从 `LoginUser` 读快照与当前版本比对、失配即 401。**端口返回 `UserContext` 而非 `LoginUser`**（后者含 token 元数据，属 framework-security），故 `framework-api` 仍仅依赖 `common`。实现复用 `loadForLogin` 的 join 逻辑。
- **`AppCredentialPort`**：`Optional<AppCredential> lookup(appKey)` 返回 `app_secret`/`status`/`rate_qps`/`rate_day`，供 `AppAuthFilter` 校验 HMAC + 取限流配额；`AppCredential` 为纯 Java record。
  - **at-rest 加密**：`app_secret` 可逆加密存储（**AES-GCM 带完整性，非哈希**——HMAC 签名需明文重算），密钥经 §7.2 seam 注入，port 返回时解密。**明文不缓存**：port 可缓存记录（含密文）省查库，但明文仅签名校验瞬时解密、不入缓存（否则密钥轮换后旧 key 明文滞留 TTL，破坏轮换即时性）。
  - **密钥版本**：密文带 `key_version`（`sys_app.app_secret_key_version`），port 按版本选密钥（多版本共存，`cherry.security.app-secret-aes-keys` map 注入）；轮换时旧密钥保留过渡、渐进 re-encrypt（runbook §7.2，v1 可不实现轮换但须留机制）。此为**存储层**加密，与 §10 传输层报文加密区分。
- **`OpenApiAuthPort`**：`boolean isAuthorized(appId, apiPath, method, version)` / `Set<String> resolveScopes(appId, apiId)`，供 `OpenApiAuthorizationManager` 查 `sys_app_api` 授权矩阵/scope。
- **`OpenApiRegistryPort`**：`void upsertApi(OpenApiDescriptor)`，供 `@OpenApi(version/scope)` 启动扫描入 `sys_api`（§3.2）。
- **`DomainEventPublisher`**：`void publish(Object event)`；`framework-web` 提供 Spring `ApplicationEventPublisher` 适配。**无 `framework-web` 在场时 fail-fast**（不提供静默 no-op，避免操作日志悄悄丢失）。
- **缓存无端口**：token/captcha/幂等/字典一律走 Spring `CacheManager`，无 `CacheStore`/`IdempotentStore`；幂等用 `putIfAbsent`，captcha 用命名缓存+TTL。会话原子性/索引由 DB 承担。
- **`TenantProvider`**：Phase2 预留接口 seam。多租户数据隔离属大改非开关切换；Phase2 真做时优先评估 Flex 内置 `@Column(tenantId=true)` + tenant 处理器，而非自造贯穿+过滤。

---

## 3. 数据模型（前缀 `sys_`，单租户不做隔离）

> **`sys_user` 仅后台管理员**。前端业务用户（学生/老师/客户…）属业务层，归业务模块独立表（如 `edu_student`），当前不做。将来其鉴权复用 `framework-security` 不透明 token + `TokenStore`，走独立过滤链与 token realm（`userType` 区分），**禁止给 `sys_user` 加 `user_type` 把业务用户塞进来**。

| 表 | 说明 |
|---|---|
| `sys_user` `sys_dept` `sys_role` `sys_menu` | 用户/部门/角色/统一资源树 |
| `sys_user_password` | 密码历史（禁用最近 N 个旧哈希，§5.3）；继承 `BaseAuditEntity`（仅 `create_by`/`create_time`，**不带软删/乐观锁**——旧密码过期即物理删） |
| `sys_user_role` `sys_role_menu` `sys_role_dept` | 关联 |
| `sys_dict_type` `sys_dict_data` `sys_config` | 字典/配置（`sys_config` 仅存业务可调项；密钥/infra/安全开关走 env，§7.2） |
| `sys_logininfor` `sys_oper_log` | 登录/操作日志 |
| `sys_token` `sys_refresh_token` | 会话事实源：access/refresh token（DB 存，踢人用 `sys_user.token_version`，§4） |
| `sys_app` `sys_api` `sys_app_api` | 开放接口：应用/接口/授权矩阵 |

### 3.1 BaseEntity 企业版（`framework-core`，含 Flex 注解故不入 `common`）
所有 `sys_*` 业务表实体继承 `BaseEntity`，统一：
- **审计字段**：`create_by`/`create_time`/`update_by`/`update_time`，由 `InsertListener`/`UpdateListener` 自动填充（`MyBatisFlexCustomizer`+`FlexGlobalConfig.registerInsertListener/UpdateListener` 全局注册），经 `CurrentUserProvider` 取当前用户；无上下文填系统账号 id（§2.4）。
  - `create_by`/`update_by` 类型钉死 `BIGINT NOT NULL`（存 `user_id`，**无 FK**——审计历史完整性，用户删除后旧记录 `user_id` 仍可查但 join 落空；加 FK 会级联删/SET NULL 破坏 NOT NULL）。系统场景填 `SecurityConstants.SYSTEM_USER_ID`（V1__init 种子非登录 `__system__` 账号，固定 id、无密码哈希、`TokenService.issue` 拒发 token），**不填 null、不用哨兵 `0`、不存字符串 `"system"`**（与 BIGINT 列类型冲突）。
  - `create_time`/`update_time` 可用 `@Column(onInsertValue="now()")`（DB 级拼 SQL），但 `create_by`/`update_by` 需当前用户 → **必须走 listener**。**时间取值口径见 §7.6**：listener 填 UTC 须用 `Instant.now()`/`LocalDateTime.now(ZoneOffset.UTC)`，不裸用 `LocalDateTime.now()`。
- **`version`**：乐观锁（`@Column(version=true)`），冲突返回 affected=0、不自动抛异常 → service 层手查 `affected==0` 抛 `OptimisticLockException` → 全局处理器转 409（§9）。
- **`deleted`**：逻辑删除（`@Column(isLogicDelete=true)`），统一 `0`未删/`1`已删，查询自动过滤；**禁止物理删除业务数据**，除日志表与会话表按期物理清理外（§4.2）。**唯一约束须复合 `deleted`**：软删后旧行仍在，单列唯一索引会阻止同名重建；业务唯一列一律建 `(col, deleted)` 复合唯一索引。
- **主键**：统一 `BIGINT`。雪花用 `@Id(keyType=KeyType.Generator, value="生成器名")`+注册 `IKeyGenerator`，DB 自增用 `@Id(keyType=KeyType.Auto)`。**会话表例外**：lookup key 为高熵随机串而非顺序 bigint（§3.2，防枚举）。

### 3.2 表结构要点
- **sys_menu**：`id,parent_id,menu_name,order_num,path,component,menu_type(M/C/F),visible,status,perms,icon,is_cache,create_by...`
- **sys_role**：`id,role_name,role_key,role_sort,data_scope(1全部2自定义3本部门4本部门及以下5仅本人),menu_check_strictly,dept_check_strictly,status,...`
- **sys_app**：`app_id(appKey),app_secret(AES-GCM 可逆加密,§2.4),app_secret_key_version(密钥版本,§2.4),app_name,status,rate_qps,rate_day,...`
- **sys_api**：`id,api_name,path,method,version,scope,category,status,create_by...`（启动时由 `@OpenApi` 注解扫描，经 `OpenApiRegistryPort.upsertApi` 入库，§2.4；`version` 标 API 版本，便于 /v1、/v2 并存按版本授权与废弃）
- **sys_app_api**：`app_id,api_id`（UI 勾选授权；每个 `(path,version)` 在 `sys_api` 是独立行、不同 `api_id`，`sys_app_api(app_id,api_id)` 即授权特定 version 的 api）
- **sys_user**：`dept_id`(bigint，部门，受数据范围约束 §3.4；dept 维度受约束列，与 `create_by` 同) + `token_version`(bigint，踢人/强制重登标记，§4.2)
- **sys_token**：`token_id(高熵随机串,≥128bit,即 Bearer 值与缓存/查询 key,防枚举),user_id,refresh_id,token_version,expires_at,revoked,create_by...`（access 事实源）
- **sys_refresh_token**：`refresh_id,user_id,token_version,used,expires_at,create_by...`（refresh 事实源；`token_version` 快照=签发时 `sys_user.token_version` 不可变，CAS 校验失配即重放/已被踢，§4.2；`used` 行级 CAS 单次使用）
  > `sys_token`/`sys_refresh_token` 为临时会话数据：用只含审计字段的轻量 **`BaseAuditEntity`**（与 `BaseEntity` 并列，仅 `create_by`/`create_time`+审计 listener 填充，**不带软删/乐观锁**）（状态由 `revoked`/`used` 表达、过期物理清理）。`token_id`/`refresh_id` 同为高熵随机串（≥128bit，`SecureRandom`/CSPRNG 生成 32 字节 base64url，勿顺序/时间基 UUID）。随机串作聚簇 PK 有写碎片代价，高写量可改 bigint 自增 id 聚簇 + 随机串唯一索引（会话表读多写少，通常可接受）。可选 `client_ip`/`user_agent` 列供设备/IP 绑定（§5.3），`(user_id,revoked,create_time)` 索引供并发会话计数与"踢旧"查最旧 token。
  > **会话表所有权**：`sys_token`/`sys_refresh_token` 的 entity/mapper 归 `framework-security`（经 `framework-core`），**DDL 归 `cherry-admin` 的 Flyway `V2__session.sql`**（§3.3），`sys_user.token_version` 归 `cherry-system`（经 `UserSessionPort`，framework-security 不碰 `sys_user`）。**协同约定**：会话表 entity（framework-security）与 DDL（cherry-admin）跨模块，字段/类型漂移即运行期映射错；DDL 改动必同步 entity，ArchUnit 不管此跨模块语义，靠 review + 集成测试（§8）兜底。

### 3.3 Flyway 迁移约定
- `baseline` 初始化；版本迁移 `V{n}__{desc}.sql`（正向，不可修改已应用迁移）；可重复迁移 `R__{desc}.sql` 用于视图/种子。
- **expand-contract 纪律**：加列先可空/带默认 → 灰度 → 删旧，分多次迁移避免停机锁表。
- **索引策略**：高频查询字段（`sys_user.user_name`、`sys_logininfor.login_time`、`sys_oper_log.create_time`、外键关联列）建索引，脚本内带 `COMMENT` 说明。
- **种子**：admin 账号（`admin/admin123` BCrypt）入 `V1__init` 一次性插入（不进 R__，避免可重复迁移 upsert 覆盖改密后的密码，与 §8.2 prod 强改密自洽）；`__system__` 非登录账号入 `V1__init`（固定 id=`SecurityConstants.SYSTEM_USER_ID`、无密码哈希、`TokenService.issue` 拒发 token，作系统审计 `create_by` 来源，§3.1；取值 P1 定：建议非 `0` 正整数以避 MySQL `AUTO_INCREMENT` 视显式 `0` 为生成新 id，snowflake 无此限）；默认菜单树 + 超管角色 + 字典入 `R__seed_*.sql`（idempotent `INSERT ... ON DUPLICATE KEY UPDATE`，勿手工编辑 seed 行，自定义数据用新 id）；DDL 入 `V1__init`；密码种子不得明文。
- **会话表迁移**：`sys_token`/`sys_refresh_token`/`sys_user.token_version` 随 P2 落 `V2__session.sql`（P1 `V1__init` 不含，避免 P1 空表干扰）。

### 3.4 数据范围策略（Flex `IDialect` `forSelectByQuery`，读+查后改，admin 可配）

数据权限走 **MyBatis-Flex 内置数据权限机制**（自定义 `IDialect`），**非**自造 AOP/ThreadLocal/Interceptor、**非** `${}` 字符串拼接。策略值由 admin 经角色管理页配置（`sys_role.data_scope` + `sys_role_dept`），登录时载入 `UserContext`、会话内不实时刷新。

> **命名说明**（已核实官方 data-permission 文档）：「方式1」＝重写 `forSelectByQuery`（SELECT 专用单方法）；「方式3」＝重写 `prepareAuth` 三重载（select/update/delete + raw SQL），**降为升级路径**（方式1 漏 select / 需覆盖 raw SQL 时往同一 dialect 类加 `prepareAuth` 重载，平滑扩展非重做）；方式2 `DataPermissionProcessor` Flex 不存在。「读+查后改」＝select 走 dialect 注入、update/delete **不注入**而由前置 scoped select 把关（越权 null→404），否决原「读+写注入」（写侧 affected=0 静默跳过 footgun + 依赖 prepareAuth 写侧覆盖，两处承重风险一并消除）。

- **引擎（方式1，SELECT-only）**：`DataScopeDialect extends CommonsDialectImpl`，重写 `forSelectByQuery(QueryWrapper)`（单方法），经 `MyBatisFlexCustomizer`+`DialectFactory.registerDialect(DbType.MYSQL, ...)` 全局注册。经 `CPI.getQueryTables(qw)` 取涉及表，剔除 `DataScopeTables.EXCLUDED` 排除常量后对其余表注入 `dept_id IN (...)`，排除表原样放行。update/delete 不经此钩子。
- **null UserContext fail-closed**：`DataScopeResolver` 取 `CurrentUserProvider.current()`，null 即抛 `DataScopeContextRequiredException`（不退化为见全量，消除 over-privilege，§2.4）。批处理需全量时显式 opt-in 置 `UserContext.systemScope()`（§2.4）。
- **排除表清单（代码常量，非配置）**：`framework-datascope` 内 `DataScopeTables` 持 `static final Set<String> EXCLUDED`（dept 无关系统表＝§3 系统表除 `sys_user`[有 `dept_id` 受约束] 外全部，否则 fail-closed 报"无 dept_id 列"）+ `static final String SCOPE_COLUMN="dept_id"`。**安全考量**：数据范围是安全控制，哪些表有 dept 维度绑定 schema（实体是否含 dept 列），故代码常量声明而非 admin 运行时切换，避免误配泄露。**fail-closed 优于包含式白名单**：新业务表默认受约束（漏配则查询期报"无 dept_id 列"、开发期早暴露、集成测试兜底），而非漏标注解即静默泄露。
- **策略值（admin 页面配置）**：`sys_role.data_scope`（1全部/2自定义/3本部门/4本部门及以下/5仅本人）+ `sys_role_dept`（自定义部门集，data_scope=2 用），admin 经角色管理页（§9 role `dataScope` 子操作）配置；登录时由 `cherry-system` 的 `loadForLogin` 载入 `UserContext.dataScope`/`deptIdSet`，`DataScopeResolver` 纯逻辑消费、**不查库**。
- **条件注入（结构化，非 `${}`）**：`DataScopeResolver` 依 `UserContext`+策略算出 deptId 集合（**仅本人 data_scope=5 例外**：无 deptId 集合，改取 `UserContext.userId`、注 `create_by = userId`）；以 `qw.and(...)` 结构化追加 `AND {alias}.dept_id IN (...)`、deptId 经参数化 `?` 绑定。JOIN 表别名经 QueryWrapper 解析；复杂 JOIN/子查询/UNION 自动注入不便时退到"写侧"的 bulk 业务代码分支。
- **写侧：查后改（不注入）**：update/delete 不经 dialect，由前置 scoped select 把关。**单实体 CRUD**：service 先 `selectOneByQuery(QueryWrapper)`（受 `forSelectByQuery` 约束）载入实体，越权/不存在→null→**404**，再 update/delete（WHERE 仅 `id`；并发由 `version` 乐观锁管，§3.1）。**load 纪律**：一律 `selectOneByQuery(QueryWrapper)` 形式（不走 `selectById` 捷径，顺带消掉"selectById 是否经 forSelectByQuery"的不确定）。**bulk/特殊数据范围**：批量 update/delete、跨域、非 dept 维度规则走业务代码——service 手调 `DataScopeResolver.resolveDeptIds()` 取 deptId 集合传专用 mapper 方法（`#{deptIds}` 参数化）显式控制，不经 dialect。insert 无 WHERE 不注入、`dept_id` 由 service 按当前用户部门显式置、越权 insert 由 service 校验或超管放行。
- **raw `@Select` 覆盖**：`forSelectByQuery` 只处理 QueryWrapper，不覆盖 raw `@Select`。受约束表的读必须走 QueryWrapper/mapper 方法经 dialect；**ArchUnit 禁受约束表 mapper 写 raw `@Select`**。规则可执行性：ArchUnit 不天然具备 mapper→表映射知识，P4 落地降级为：①按 mapper 包名/类名约定禁 `@Select`；或②全 mapper 禁 `@Select`（最严）。P4 验证后回填。若 P0 验出方式1漏某 select 路径或确需覆盖 raw SQL，升级方式3 `prepareAuth` SQL-string 重载，或补只读 Interceptor 兜底。
- **维度与策略**：部门（内置 `DeptStrategy`，覆盖 5 种 data_scope：1全部→无条件短路、2/3/4→`dept_id IN (...)`、5仅本人→`create_by = userId`）；`DataScopeStrategy` 接口可插拔，业务维度 Phase2 扩展。**短路（不加 dept 条件）有两条来源**：`data_scope=1`（策略级，任意角色可配）与超管角色（角色级，`role_key` 判定，§5.2），`DataScopeResolver` 对二者均短路——合法跨域读的唯一默认通道；多角色取最宽。
- **模块归属**：`DataScopeDialect`/`DataScopeResolver`/`DataScopeStrategy`/`DataScopeTables` 在 `framework-datascope`（依赖 `framework-api`+`framework-core`）；**无自造 ThreadLocal 改 SQL**；上下文经 `CurrentUserProvider` 取（web 走 `SecurityContextHolder`、批处理走 `UserContextHolder` 推送，均上下文传递非 SQL 改写）；dialect 不依赖 `framework-security`/`cherry-system`。
- **缓存与变更生效**：排除常量 `static final`（编译期固定）；策略值在 `UserContext`（会话级）；`sys_role.data_scope`/`sys_role_dept` 变更经"刷新用户权限"操作调 `TokenService.kick(userId)`（§4.2，不直接调 `UserSessionPort.bumpTokenVersion`——否则发起实例 ≤60s 不失效）强制重登生效（会话内不实时刷新）。

---

## 4. 缓存与会话

**会话以 DB 为事实源，Spring Cache 仅作读加速**--原子性/索引交给 DB，无需自定义 `CacheStore`、无需 Lua、无需双实现。

### 4.1 缓存（统一 Spring `CacheManager`，单开关 `spring.cache.type`）

两种用法共用同一个 `CacheManager`（Caffeine/Redis 条件），非 L1/L2 分层：
1. **方法级 `@Cacheable`**：字典/配置读透（dict/config 为业务缓存，归 cherry-system：`@Cacheable`+自贡献 `CacheSpec` 定 TTL，不进 framework-cache 登记表）。
2. **命令式 `cacheManager.getCache(...)`**--6 框架缓存：
   - `auth:token::{tokenId}` -- 完整 `LoginUser` 主体（含 roles/dataScope/deptIdSet），miss 经 `LoginUserLoadPort` 取 `UserContext` 补 token 元数据回填（§2.4，不直接 join 业务表）；TTL=2h。
   - `auth:version:{userId}` -- 当前 `token_version`，踢人校验用；TTL=60s（决定多实例无 Redis 时踢人滞后上界，§4.4）。
   - `auth:captcha` -- 5min，校验即 `evict`（单次消费，无论成败--失败亦清防同码暴力枚举）。
   - `idem:{key}` -- 幂等去重 marker，v1 固定 TTL（默认 1~6h；24h 偏长高 QPS 膨胀，per-call TTL 留后）。
   - `auth:loginfail:{username}` -- 登录失败计数，TTL=失败窗口（§5.3）。
   - `openapi:nonce:{nonce}` -- 开放接口已用 nonce，TTL=时间戳窗口（±5min，§5.4）。

**后端选择（三态，按 `spring.cache.type`）**：framework-cache 独家提供 `CacheManager`：`caffeine`（缺省）-> `CaffeineCacheManager`、`redis` -> `RedisCacheManager`、`none` -> no-op manager（关停 `@Cacheable`、命令式读恒 miss->DB）。无 `cherry.cache.type`；`simple`/`jcache` 不提供。**⚠ 绑定补强**：`CacheProperties`（`spring.cache.*` 绑定）本由 Boot `CacheAutoConfiguration` 经 `@EnableConfigurationProperties` 注册，排除后者后该 bean 不再注册--framework-cache 须自行 `@EnableConfigurationProperties(CacheProperties.class)`（P2 验证）。

**`none` 态边界**：会话不关停（`auth:token`/`auth:version` 走 DB 兜底，§4.2）；但 4 个 cache-only 存储（无 DB 兜底）读恒 miss 即功能失效：`auth:captcha`（恒校验失败）、`idem`（不去重）、`auth:loginfail`（计数归零、验证码升级失效->退化为无摩擦）、`openapi:nonce`（重放防护失效）。故 `none` 仅限测试/调试，prod 只允许 `caffeine`/`redis`；**prod 守卫**：`profile=prod` 且 `spring.cache.type=none` 启动即拒（与 §8.2 默认密码拒启同口径）。限流不随 `none` 关停（§7.4）。

**fail-fast**：framework-cache 为 `CacheManager` 唯一提供者--**排除 Boot `CacheAutoConfiguration` 的声明须放在始终在场的 `cherry-admin` 的 `application.yml`/共享 base 配置，不得放在 framework-cache 内**（放 framework-cache 内则其缺席时排除随之消失、Boot 兜底出无 TTL 的 `CaffeineCacheManager` 静默退化、fail-fast 不触发，安全网成自指；放 admin 则排除恒活、framework-cache 缺席即无 `CacheManager` bean -> `TokenStore` 等注入方启动期 `NoSuchBeanDefinitionException`，fail-fast 才真成立）。另有：`spring.cache.type=redis` 但无 `RedisConnectionFactory` -> `RedisCacheManager` bean 启动期即失败。**在场保证**：P3+ 经 `cherry-system` 传递、P2（无 `cherry-system`）由 `cherry-admin` 直接依赖（security/openapi 编译期不依赖它，须显式带入，§2.2）。

**自定义 CacheManager + 默认 TTL 兜底（不用 `spring.cache.caffeine.spec`）**：单一全局 spec 无法表达各缓存不同 TTL，故自定义 CacheManager 全权管理 per-cache TTL（Caffeine `registerCustomCache(name, Caffeine.newBuilder().expireAfterWrite(ttl).build())`、Redis `withInitialCacheConfigurations` 每缓存 `entryTtl(ttl)`）。两 manager 注册同一缓存集：6 框架缓存 + 业务 `CacheSpec` 贡献的 dict/config。**默认 TTL 兜底**（避未注册缓存永驻）：Caffeine `setCaffeine(Caffeine.newBuilder().expireAfterWrite(1h).maximumSize(...))`、Redis `cacheDefaults(defaultCacheConfig().entryTtl(1h))`，未注册缓存走默认而非永驻，免去"所有缓存名必须登记否则启动失败"的重检查。业务缓存归业务自管：`cherry-system` 依赖 framework-cache 贡献 `CacheSpec(name, ttl)` bean（类型在 framework-cache），framework-cache 收集业务 `CacheSpec`+注册自身 6 框架缓存统一配到两 manager--全程不引用 dict/config，不感知业务。框架 6 缓存名常量在 `common/CacheConstants`（`AUTH_TOKEN`/`AUTH_VERSION`/`CAPTCHA`/`IDEMPOTENT`/`LOGIN_FAIL`/`NONCE`），security/openapi 直接引用、无需依赖 framework-cache。

**幂等**：`Cache.putIfAbsent(idemKey, marker)` 仅做去重，命中即拒绝重复请求（409/"重复提交"），不返回首次结果（marker 不存响应体）；无 `IdempotentStore` 端口。业务失败 evict marker 允许重试、成功保留（§7.3；cache marker 不与 DB txn 原子，commit-then-response-loss 边界不覆盖）。

**空缓存防御**：`none` 时 no-op manager 使 `getCache(name)` 恒返回 no-op cache（读恒 miss、写 no-op），不返回 `null`；`TokenStore` 等命令式用法对 miss 回落直查 DB。调用方按 no-op 契约直接用、不 null-check。

### 4.2 会话（DB 事实源）
- **access token**：`sys_token` 表（§3.2），`auth:token` 缓存读透（命中免查库，miss 查库回填）。重启不丢、多实例无 Redis 也正确（DB 共享，指会话有效性；撤销时效见 §4.4）。
- **refresh token**：`sys_refresh_token` 表（§3.2）。
- **踢人（无需反向索引）**：`sys_user.token_version`（bigint）。每请求校验 `sys_token.token_version`（签发快照，不可变）== `sys_user.token_version`（当前值，走 `auth:version:{userId}` 缓存）--命中路径从缓存的 `LoginUser` 读快照（§2.4；`auth:token` 不随踢人驱逐、无反向索引）、miss 路径从已查 `sys_token` 取，免每请求查库。踢人 = `UPDATE sys_user SET token_version=token_version+1 WHERE user_id=?` + 驱逐 `auth:version:{userId}` 缓存，一条原子写+一次缓存驱逐。无需枚举会话、无 `auth:idx` 索引；多实例滞后见 §4.4。
- **refresh 原子轮换（无需 Lua）**：事务内 `UPDATE sys_refresh_token SET used=1 WHERE refresh_id=? AND used=0 AND token_version=?` 行级 CAS（`token_version` 取当前值，经 `auth:version` 缓存读；失配=已被踢/改密，按重放处理）+ 旧 `sys_token.revoked=1` + 插新对 + 回填新 `auth:token` 缓存。受影响行=1 才发新对（仅本设备旧 access 失效--须驱逐旧 `auth:token:{oldTokenId}` 缓存，与登出口径对齐：缓存命中时不复查 `sys_token.revoked`，靠驱逐使旧 token 立即失效，§5.3），=0 说明重放/重用或版本失配 -> 触发踢人。**refresh 受 `token_version` 约束**（`sys_refresh_token.token_version` 快照，§3.2）：bump 后旧 refresh 快照失配、CAS 不命中、stolen refresh 无法刷新续命，故"踢人/改密强制重登"真正成立（§5.3）。
- **登出**：`sys_token.revoked=1` + 驱逐 `auth:token` 缓存 + refresh 标 `used`。发起实例立即失效；多实例滞后见 §4.4。
- **过期清理**：定时任务清 `sys_token`/`sys_refresh_token` 过期行（或懒删）。多实例须协调（N 实例各跑一份 -> N 倍删除 SQL + 行锁竞争），走分布式锁/leader 选举（Redis 锁或 `ShedLock`）；单实例 docker-compose 无碍。
- **`TokenStore`/`TokenService` 在 `framework-security`**，经 MyBatis（`framework-core`）+ `CacheManager` 操作；`token_version` 读写经 `UserSessionPort`（`cherry-system` 实现，拥有 `sys_user`）。**`TokenService.kick(userId)` 是唯一 kick 入口**，内部调 `UserSessionPort.bumpTokenVersion(userId)` 做 DB bump，再由 `TokenService` 驱逐自己持有的 `auth:version:{userId}` 缓存（版本缓存属主是 security、端口实现只做 DB bump 不碰缓存）。**所有触发踢人的场景--改密、角色 `data_scope`/`sys_role_dept` 变更、refresh 重放、admin"刷新用户权限"--一律经此入口，不直接调 `UserSessionPort.bumpTokenVersion`**（否则 `auth:version` 未驱逐、发起实例 ≤60s 内不失效）。**读亦经 `auth:version` 缓存透传**：`TokenService` 读当前版本先查 `auth:version:{userId}`，miss 才调 `UserSessionPort.currentTokenVersion(userId)` 查 DB（TTL 60s，免每请求打 DB）。

### 4.3 Redis Key 命名空间
统一前缀 `cherry.cache.key-prefix`（默认 `cherry:`，常量在 `common` 的 `CacheConstants`；framework-cache 的 RedisCacheManager 与 framework-core 的 Bucket4j 各自 `@Value` 独立绑定同一属性--因 core 不依赖 cache，无法共享 `CacheProperties` bean）：
- 自定义 `RedisCacheManager`（framework-cache）：`RedisCacheConfiguration.prefixCacheNameWith("cherry:")` -> `cherry:auth:token::{tokenId}` 等；框架 6 缓存 + 业务 `CacheSpec` 经 `withInitialCacheConfigurations` 各自 `entryTtl(ttl)`；默认 TTL `cacheDefaults(...)` 兜底。
- Bucket4j（`bucket4j_jdk17-lettuce`+`bucket4j_jdk17-redis-common`，复用 Spring Lettuce）：`cherry:ratelimit:{bucket}`。
- **Bucket4j 后端随 `spring.cache.type` 耦合**（避免 cache=redis 但 bucket=local 错配）：`caffeine`/`none`->framework-core 本地 `LocalBucket`（`bucket4j_jdk17-core`，仅单实例有效，多实例下有效上限 ≈ N×实例数，与 §4.4 同口径）、`redis`->framework-cache `LettuceBasedProxyManager`（跨实例共享计数，复用 Spring Data Redis 的 Lettuce `StatefulRedisConnection`）；lettuce 作 framework-cache optional dep（保 Redis 可选，§1）；按 `spring.cache.type` 条件装配（`@ConditionalOnProperty`+`@ConditionalOnClass`），不引入独立 `cherry.ratelimit.type` 开关；**redis 模式缺 bucket4j-lettuce 即 fail-fast**（不静默退本地，避限流=N×实例的静默退化，与 §4.1 RedisCacheManager 同口径）。
- 会话 token 在 DB 表（无 Redis key，除非走缓存层，键名同上）。

> 多个 cherry 应用共一 Redis 时，各设不同 `cherry.cache.key-prefix` 隔离；共库则靠 `sys_app`/租户前缀或分库。Caffeine 单实例下前缀无害。

### 4.4 多实例撤销时效（部署规范：Caffeine 单节点 / Redis 多节点）

**问题**：登出/踢人/nonce 去重/幂等的"即时生效"依赖缓存驱逐；Caffeine 进程内，实例 A 的驱逐不传到实例 B，故多实例无 Redis 时撤销在非发起实例有 ≤ TTL 滞后。会话*有效性*不受影响（DB 共享，合法 token 任意实例可认证、重启不丢）。

**两类撤销的滞后上界不同（须区分，非笼统"≤ TTL"）**：
- ① **踢人**（`token_version` bump）靠 `auth:version` 缓存（TTL 60s）传播，旧 `LoginUser` 即便仍在 `auth:token` 缓存也被版本校验拒 -> 非发起实例滞后 **≤60s**。
- ② **登出/refresh 轮换**（per-token `revoked=1`）靠驱逐 `auth:token`（TTL 2h）传播，且 §4.2 明确缓存命中不复查 `revoked` -> 非发起实例的旧 `auth:token` 副本至 **2h** 内仍可能放行一个已撤销 token（会话模型最弱的安全窗口）。

即：压 `auth:version` TTL 救得了踢人(≤60s)、救不了 per-token 撤销(≤2h)；per-token 撤销的即时性只能靠 Redis，压 `auth:token` TTL 代价是 miss 的主体 join 成本。

**取舍**：
- **dev / docker-compose 单实例**（§8.2 默认形态）：Caffeine 即可，所有"立即失效"承诺成立。
- **多实例 prod**：撤销需即时生效则引 Redis（共享缓存，驱逐跨实例传播）；不引则接受 ≤ TTL 滞后，并把 `auth:version` TTL 压到 ≤60s（代价：更频的 `sys_user.token_version` 回填，可接受；`auth:token` TTL 不宜过短，否则 miss 的主体 join 成本高，故登出滞后主要靠 Redis 解决而非压 TTL）。
- nonce 去重（§5.4）/幂等（§7.3）/限流（§7.4）同理：跨实例正确性依赖共享缓存，多实例 prod 须 Redis；**限流**本地 Bucket per-IP/per-user 在多实例下每实例独立计数 -> 有效上限 ≈ N×实例数，分布式须 Redis bucket（`bucket4j_jdk17-lettuce`，§4.3）。

**结论**："Redis 可选" = 单实例/dev 可选；多实例 prod 的撤销即时性与 nonce/幂等跨实例正确性须 Redis。此条入 README/部署规范（缓存后端属部署选择，非架构取舍，不入 ADR）。

---

## 5. 权限模型与认证

> v1: RBAC + 部门数据范围；ABAC 留待 Phase2（§5.5）。鉴权走原生 Spring Security 7：`@PreAuthorize` + `PermissionService`(`@pms`，RBAC 功能权限) + Flex `IDialect` 数据权限（§3.4，按 `DataScopeTables.EXCLUDED` 排除后对 select 逐表加条件、QueryWrapper 结构化注入、非全局盲改；update/delete 经查后改前置 select 把关；策略值 admin 经角色页配置、登录载入）。不引入 jcasbin，不实现完整 ABAC。

### 5.1 双 SecurityFilterChain（分属两模块，无环，§2）
```
链1 /openapi/**    [framework-openapi] AppAuthFilter(API Key+HMAC+nonce，经 AppCredentialPort 取 sys_app 凭证/限流配额) -> OpenApiAuthorizationManager(经 OpenApiAuthPort 查 sys_app_api/scope) -> 限流
链2 /auth/** /system/** /monitor/**  [framework-security] TokenAuthFilter(不透明 token) -> @PreAuthorize(@pms,RBAC)；数据范围由 Flex IDialect 在查询层自动注入(非过滤链环节,§3.4)
```
> 链2 内 `/auth/login`、`/auth/captcha`、**`/auth/refresh`** permitAll（公开）；**`/auth/refresh` 经 refresh_id cookie + DB CAS 鉴权、不依赖 access Bearer**（access 过期/失效正是触发 refresh 的前提，若列为 authenticated 则过期 access 被 TokenAuthFilter 401 拦在端点之外、"401->refresh" 恢复链断裂，§6；与 `/auth/login` 同列--均公开敏感端点、per-IP 限流见 §5.3）；其余 authenticated。
>
> **未匹配路径 deny-by-default**：`/actuator/**`、`/v3/api-docs`、`/swagger-ui`、`/error`、静态资源不落入业务链--actuator 走独立 management port 或鉴权+内网、springdoc dev 开/prod 关（§7.1）、`/error` permitAll；默认无匹配即拒。
>
> **须显式 catch-all 链**：两条业务链的 `RequestMatcher` 仅覆盖 `/openapi/**` 与 `/auth/**,/system/**,/monitor/**`，对其余路径须注册一条优先级最低（`@Order(Ordered.LOWEST_PRECEDENCE)`）、匹配 `/**` 的兜底 `SecurityFilterChain`（归 `framework-security`、与内网链同模块装配，deny-by-default，仅 `/error`/actuator/静态资源按上述 permitAll/独立端口放行），否则 Spring Security 对无链匹配请求行为不确定、`/error` 渲染易与 deny 互相打架；P2 验证 catch-all 命中与 `/error` permitAll 不串链（§8）。

### 5.2 内网鉴权
- **功能级**：`@PreAuthorize("@pms.hasPermission('system:user:delete')")`（RBAC 权限串）；`@pms` 另提供 `hasAnyPermission/hasRole/hasAnyRole`。点操作(按 id 改/删/查) v1 = 功能权限 **+** dept 数据范围（scoped select：越权 `selectOneByQuery` 返回 null->404、update/delete 经查后改前置 select 把关,§3.4），**缺资源归属校验**(Phase2,§5.5)。
- **数据级**：Flex `IDialect` `forSelectByQuery` 自动按排除常量剔除 dept 无关表 + `UserContext` 策略对其余表 select 注入 `dept_id` WHERE（读+查后改，§3.4）；QueryWrapper 列表/分页/`selectOneByQuery` 自动覆盖、raw `@Select` 不覆盖（ArchUnit 禁，§3.4）；列表查询按部门/本人过滤（含"仅本人"=`create_by = userId`，非 dept 维度，§3.4）。
- 多角色取最宽；**超管直通（短路，不参与取宽逻辑）**：超管 = `role_key` 命中超管键（配置项 `cherry.security.super-admin-role-key`，默认 `admin`）的角色，功能权限 + 数据范围双直通。**与 `data_scope=1` 区分**：`data_scope=1` 是数据范围**策略级**短路（仅数据全可见、功能权限仍受 RBAC `@pms`），任意角色可配；超管短路是**角色级**判定（全功能 + 全数据）。二者"不加 dept 条件"结果相同但层级不同，`DataScopeResolver` 对二者均短路（§3.4）。

### 5.3 认证流程（不透明 Token）+ 安全加固
- **登录**：由 `cherry-system` 编排（`AuthController` 内聚于此，P3）：校验码 -> `SysUserService.loadForLogin` 构造 `UserContext`（含角色/数据范围/自定义部门集 sys_role_dept）+ BCrypt 校验 -> `framework-security` 的 `TokenService.issue` 生成 access（2h）+ refresh（7d），**组装 `LoginUser`**（`UserContext` + token 元数据，与 §2.4 miss 重建同一路径）后**落库 `sys_token`/`sys_refresh_token`**（带当前 `token_version`）+ 回填 `auth:token` 缓存；写登录日志。scope 登录时一次性载入，`DataScopeResolver` 纯逻辑消费、不查库。
- **请求** -> `TokenAuthFilter` 取 Bearer -> 查 `auth:token` 缓存（命中即得 `LoginUser`；miss 查 `sys_token` 校验 + 经 `LoginUserLoadPort`（§2.4）取 `UserContext` 补 token 元数据重建 `LoginUser` 回填，§4.1）-> 未过期且 `token_version == 当前版本`（当前版本走缓存） -> 构造 `Authentication` 注入上下文；未命中/过期/版本不符 -> 401。
- **刷新** -> `UPDATE sys_refresh_token SET used=1 WHERE refresh_id=? AND used=0 AND token_version=?`（行级 CAS，`token_version` 当前值经 `auth:version` 缓存；失配即重放/已被踢）命中才发新对（事务内），未命中=重放 -> 触发踢人；refresh 轮换原子、防并发重放（无需 Lua）。refresh 受 `token_version` 约束（§4.2）：bump 后旧 refresh CAS 不命中 -> 全踢，stolen refresh 无法续命。
- **登出** -> `sys_token.revoked=1` + 驱逐 `auth:token` 缓存，发起实例立即失效；无需黑名单。踢人经 `TokenService.kick(userId)`（§4.2），发起实例该用户所有旧 token 下一请求 401（无需会话索引）；多实例滞后见 §4.4。
- **refresh_id cookie 生命周期（不入体，§6）**：login `Set-Cookie` / refresh 轮换 `Set-Cookie` 覆写 / logout `Clear`（`Max-Age=0`），均 `httpOnly+Secure+SameSite`；refresh_id 仅经 cookie、不入响应体（防 XSS 窃取），access token 入响应体供前端内存（Pinia）存储。

**安全加固（P2 落地）**：
- **密码策略**：强度校验（长度/复杂度）、密码历史（禁用最近 N 个，存 `sys_user_password` 表，§3）、过期提醒、**登录密码失败 N 次升级强制 captcha**（渐进摩擦，非硬锁，避 DoS；计数仅计密码失败，验证码失败不计数、仅消费验证码，验证码暴力枚举由 per-IP 限流 + 单次消费有界）（计数存 `auth:loginfail:{username}` 命名缓存，TTL=失败窗口 `cherry.security.login-fail-window`，§4.1）：超阈值 N 后该 username 后续登录**强制带 captcha**（全局 captcha 关时亦然），**不硬锁账号**--受害者解 captcha 即可登录（消除"知用户名即反复失败登录锁定之"的 DoS）；攻击者每步撞 captcha + §7.4 per-IP 限流。**计数对全部 username 一致**（不判存在--"仅对存在用户计数"会经 captcha 触发泄露用户存在性；缓存膨胀由 TTL+per-IP 限流有界）；登录错误统一泛化（"用户名或密码错误"/"需验证码"，不泄露存在性）；成功登录即清计数。改密强制重登经 `TokenService.kick(userId)`（§4.2；硬锁已去，无"解锁"操作，monitor 仅 `reset-fail` 清计数解 captcha 升级，§9）。**已知限制（残余）**：受害者被触发后需解 captcha（自愈于窗口 TTL/成功登录，非硬锁可解）；captcha 解析攻击者被减速非阻断（可接受）；等保"限制非法登录次数"由 captcha 升级满足（硬锁为非目标--DoS 代价；如审计硬性要求硬锁，作 `cherry.security.login-fail-mode` 升级项，v1 不做）。
- **会话治理**：并发会话上限（超限踢旧/拒新）；**"踢旧"是 per-token**（对最旧那条 `sys_token` 做 `revoked=1` + 驱逐 `auth:token`，仅失效那一条），**不要用 `token_version` bump**（那是全设备失效，粒度太粗）；token 可选绑定设备指纹/IP 段，异地登录告警（登录日志记 IP/UA）。
- **登录/刷新端点限流**：`/auth/login`、`/auth/captcha`、**`/auth/refresh`** 加 Bucket4j **per-IP 限流**（过滤器归 `framework-security`、用 `framework-core` 的 `RateLimiter`；防单 IP 撞库，与 username 粒度验证码升级互补，§7.4）。**`/auth/refresh` 须限流**：refresh CAS 未命中即经 `TokenService.kick(userId)` 全踢（§4.2），攻击者拿到一个 `refresh_id`（cookie 泄漏/设备失窃）即可**反复重放 refresh 端点强制受害者全设备反复下线**（DoS）--前端单飞只防合法并发、挡不住攻击者独立重放；per-IP 限流削峰，并见下"分级处置"。
- **已知限制（写明）**：scope 登录时一次性载入 -> **会话内角色/数据范围变更不实时生效**，需重登或被踢（管理端"刷新用户权限"操作经 `TokenService.kick(userId)`（§4.2）强制该用户全部会话失效、须重登--refresh 同受 `token_version` 约束、无法静默恢复，"强制重登"成立；代价是全设备下线、重于按 token 选择性驱逐，但无需反向索引，§4.2/§3.2）；正常刷新只失效本设备的旧 access（同事务 `revoked=1`）；**重放/重用/版本失配**（refresh CAS 未命中）才经 `TokenService.kick(userId)` 全踢（含其它设备，§4.2），安全优先。**全踢以前端 refresh 单飞为前提**：CAS 未命中即判重放，仅当前端保证不并发发同一 `refresh_id`（单标签单飞 + 多标签经 `storage` 事件/BroadcastChannel 协调，或记为已知限制，§6）时成立；否则合法并发误触全踢。**重放->全踢的 DoS 副作用分级处置**：`/auth/refresh` per-IP 限流削峰（见上）；v1 仍"首次重放即全踢"（安全优先），后续可演进"首次重放只 per-token revoke 那一条、累积异常才 bump 全踢"以降低爆炸半径（v1 不做、留后）。

### 5.4 开放接口
默认 API Key+HMAC 签名+**时间戳 + nonce 防重放**：
- 签名串 = `method\npath\ntimestamp\nnonce\nbodyHash`（`method` 大写；`path` 为不含 query string 的 URL 路径，**GET 等带参请求的 query 须另行纳入签名**：参数按名排序拼 `k1=v1&k2=v2` 追加到签名串末尾，防参数篡改；`bodyHash` = body 的 SHA-256 十六进制小写，空 body 取空串的 SHA-256；HMAC 算法 HMAC-SHA256、输出 hex），HMAC key = app_secret（**明文**，由 `AppCredentialPort` 返回经解密值，瞬时解密、不缓存，§2.4）；后端校验签名 + 时间戳窗口（±5min）+ **nonce 去重**（`openapi:nonce:{nonce}` 命名缓存存已用 nonce，TTL=窗口，§4.1，防窗口内重放）。**跨实例正确性依赖共享缓存**：多实例 prod 须 Redis，否则 nonce 去重在非处理实例失效（§4.4）。app 凭证/限流配额经 `AppCredentialPort`、授权矩阵经 `OpenApiAuthPort`（实现落 cherry-system，§2.4），`framework-openapi` 不直接查 cherry-system 表。
- OAuth2 client_credentials（Spring Authorization Server）作升级项。接口注册由 `@OpenApi(version="v1", scope="user.read", category=...)` 注解启动扫描入 `sys_api`(含 version)；授权矩阵 `sys_app_api` 可按版本粒度授权（app 授权特定 version 的 api 经 `api_id` 区分：每个 `(path,version)` 在 `sys_api` 是独立行、不同 `api_id`，`sys_app_api(app_id,api_id)` 即授权"特定 version 的 api"，§3.2）。

### 5.5 权限演进（Phase2，不在当前 P0~P8）
v1 只做 RBAC + 部门数据权限，不造 ABAC 引擎。将来确有需要再增量叠加，扩展点已留：
- **用户属性/时间/地域/业务属性**：引入 `@abac` 注解 + `AbacPolicy` SPI，组合多维度策略（在 `@PreAuthorize` 之外）。
- **资源归属点操作**：补归属校验（现 v1 点操作 = 功能权限 + dept 数据范围，缺资源归属校验；列表"仅本人"=`create_by = userId` 为归属的粗粒度代理，真归属校验留 Phase2）。
- `DataScopeStrategy` 接口加业务维度（课程、购买等）。
- 现有 `PermissionService`/数据权限契约不破坏，Phase2 纯增量叠加。

---

## 6. 前端结构

```
cherry-web/src/
  api/ store/ router/ layout/ directive/ components/ utils/ styles/ types/ views/ locales/
  views: login, index(dashboard), system/{user,role,menu,dept,dict,config,app(开放接口授权)},
         monitor/{operlog,logininfor}, error/{401,404}
```
关键：
- **axios 拦截器**：access 401 -> 尝试 refresh（**单飞**：并发 401 共享一个 refresh promise、仅发一次，避免并发同 `refresh_id` 误触全踢，§5.3）；**refresh 本身 401 -> 强制登出**（refresh 被重放/重用/版本失配触发全踢，§5.3），不再无限重试；登录响应下发 TTL；不透明 token 前端不可解码过期；错误体统一 ProblemDetail，解析 detail 字段提示；开启加密时请求体加密/响应体解密（P8 后,§10）。
- **token 存储（XSS 防护）**：access token 仅存内存（Pinia，刷新/关页即失，不落 localStorage/JS 可读 cookie）；refresh token 经 **httpOnly + Secure + SameSite cookie** 下发（前端 JS 不可读、自动随请求带、防 XSS 窃取）；**SameSite 策略与部署拓扑绑定**：前后端同源/同站用 `SameSite=Lax`（refresh 是 POST，Lax 不在跨站 POST 带 cookie，CSRF 基本挡住），跨源须 `SameSite=None; Secure`（CSRF 防护削弱，须补 double-submit token 或自定义头校验）；v1 部署形态为 docker-compose 同源（§8.2），默认 `Lax`；**`Secure` 依赖 HTTPS**：浏览器不在 http 上发 Secure cookie，故 `Secure` 标志按 profile 注入（dev http 关、prod https 开，由 `/auth` 端点手动 `Set-Cookie` 构造按环境属性注入--refresh cookie 非 Spring Session cookie、不走 `server.servlet.session.cookie.secure`），或 dev 经 nginx 起 mkcert 本地 https 与 prod 同口径（§8.2）；prod 由 nginx 终止 TLS、`Secure` 恒开。axios 从内存读 access 放 `Authorization: Bearer`，refresh 走 cookie（不发 Bearer）。`js-cookie` 仅用于非敏感偏好，**不存任何 token**。
- **动态路由**（getRouters）、`v-permission` 按钮、字典前端缓存。
- **i18n**（vue-i18n）：错误提示以后端 `ProblemDetail.detail`（`Accept-Language` 本地化，§7.5）为主、前端 `ResultCode` 字典兜底；成功态文案前端自渲染。

---

## 7. 横切关注点（企业级地基）

### 7.1 可观测性（地基 + 扩展点，与 Redis 可选同思路）
- **结构化日志**：JSON 格式（logback `LogstashEncoder` 或 Boot 4 原生 structured logging），含 `timestamp/level/logger/traceId/spanId/thread/userId`。
- **traceId/MDC 贯穿**：请求入口生成/透传 traceId（支持传入头），MDC 全链路；**虚拟线程下配 `TaskDecorator` 保证 MDC 跨虚拟线程传递**（P0 焙入）。**身份上下文同步传递（P0 一并焙入，与 MDC 同 `TaskDecorator`）**：`SecurityCurrentUserProvider` 读 `SecurityContextHolder`（默认 `ThreadLocal` 策略），`@Async`/虚拟线程/定时任务不会自动继承调用方 SecurityContext -> 异步线程 `CurrentUserProvider.current()` 为 null -> 审计 listener 误填系统账号（审计记错操作者）、datascope select 触发 fail-closed 抛 `DataScopeContextRequiredException`（异步直接挂）；故 `TaskDecorator` 须同时 copy `SecurityContextHolder` + MDC 到异步线程（执行完清理，与 `DelegatingSecurityContextAsyncTaskExecutor` 同效），不止传 MDC。`UserContextHolder.runAsSystem()` 是显式 opt-in 置系统上下文（批处理/`@Scheduled` 全量），与本条"透明传递调用方身份"互补、非替代；依赖 `CurrentUserProvider` 实现先查 `UserContextHolder`（§2.4 契约），否则推送的 systemScope 无消费者、恒 fail-closed。
- **指标（Micrometer）**：基础指标（JVM/HTTP/HikariCP/缓存命中）经 actuator 暴露；**Prometheus registry 为可选 seam**（`@AutoConfiguration`+`@ConditionalOnClass(PrometheusMeterRegistry)`，引入 `micrometer-registry-prometheus` 即激活）。
- **OTel Tracing（可选 seam）**：留 autoconfig 扩展点，按需引 OTel agent 即接入，不锁 APM 厂商。
- **日志脱敏**：敏感字段（密码/手机号/身份证/app_secret、`Authorization` 头/`token_id`/`refresh_id`）经自定义序列化 + 日志 mask（§5.3）；**Bearer token 不进日志**（日志泄漏=会话劫持，token 作缓存 key 同理不记明文）；`token_id`/`refresh_id` 全量 mask、不截断明文（截断=部分泄漏，禁），需会话级关联时记 `sha256(token_id)[:8]` 不可逆哈希前缀（traceId/userId 已覆盖请求级/用户级，tokenHash 仅多会话同用户场景用）。
- **慢 SQL 日志**：阈值（如 500ms）记录，便于性能排查。
- **健康检查 / 探针（liveness/readiness，P0 焙入地基）**：区分两类探针--**liveness**（进程存活，崩溃即重启，**不依赖下游**）与 **readiness**（就绪可接流量，依赖 DB/Redis/磁盘连通）。actuator `/actuator/health` 拆 `liveness`/`readiness` 两组（Boot 4 `management.endpoint.health.probes.enabled` 属性名 P0 实跑确认），各自聚合 `HealthIndicator`：readiness 含 DB 连接探活、Redis（在场时）、磁盘；liveness 仅进程级（`PingHealthIndicator`），**不把下游放进 liveness**（下游抖动致重启雪崩 footgun）。`HealthIndicator` 地基 P0 焙入；docker-compose `depends_on`+子容器 `healthcheck` P8 落地（§8.2）。探针端点归下条 management port/鉴权管控（不裸露公网）。
- **端点暴露管控**：actuator（`/actuator/**`）走独立 management port 或鉴权 + 内网（prod 不裸露公网）；springdoc（`/v3/api-docs`、`/swagger-ui`）prod 关闭或鉴权，dev 开。
- **不内建 Grafana/Jaeger 栈**（部署形态为 docker-compose 单机，§8.2）。

### 7.2 配置与密钥管理（12-factor）
- **多 profile**：`dev/test/staging/prod`，`application-{profile}.yml` 分层 + env override（`${ENV}` 占位）。
- **代码库零密钥**：DB 密码、RSA 私钥、app_secret 等不得硬编码；dev 用本地 `.env`（不入库，`.gitignore`），prod 经环境变量/外部配置注入。
- **密钥注入 seam**：定义统一的 `@ConfigurationProperties` 入口（如 `cherry.crypto.rsa-*`、`cherry.security.*`、`cherry.security.app-secret-aes-keys`[map，支持多版本共存，§2.4]），来源由 env/外部配置决定；预留 Vault/云 KMS 接入点（不实现，仅留接口形态）。**密钥轮换 runbook**：AES（app_secret at-rest）/RSA（§10 报文加密）密钥轮换时，旧密钥保留过渡、按 `key_version` 解旧密文、新写入用新密钥、渐进 re-encrypt；v1 schema 留版本字段、可不实现轮换但须留机制。
- **`.env.example`** 入库作为模板，列全部可配置项与说明。
- **`sys_config` vs 12-factor 配置边界（须划清，勿混）**：
  - **走 env / 外部配置（部署期不可变）**：密钥（DB 密码/RSA/AES 加密密钥/app_secret 加密密钥）、infra（数据源/Redis/actuator 端口）、**安全敏感开关**（验证码启停、登录失败窗口/阈值、token TTL、CORS 白名单、限流配额）--变更须走部署/评审，**不入 `sys_config`**（admin 运行时改安全开关 = 绕过部署评审，footgun）。
  - **走 `sys_config`（DB 存、admin 运行时可配、`cherry-system` 拥有、业务缓存 + `refreshConfig` 驱逐，§4.1）**：仅业务可调项（站点标题/Logo、展示类阈值、非安全功能开关），变更经 `refreshConfig` 主动驱逐缓存 + 审计（`sys_oper_log`）。
  - **判定原则**：能否被 admin 运行时安全地改。涉密钥/infra/安全控制 -> env；纯展示/业务可调 -> `sys_config`。存疑默认走 env（更严）。

### 7.3 幂等性
- `@Idempotent` 注解 + Spring `Cache.putIfAbsent`（命名缓存，随 Caffeine/Redis 自动切换）；无自定义存储。**多实例正确性依赖共享缓存**：Caffeine 下重复请求打到不同实例不被去重，多实例 prod 须 Redis（§4.4）；单实例/docker-compose 默认形态无碍。
- 客户端 `Idempotency-Key` 头（UUID），服务端 `putIfAbsent` 命中即**拒绝重复请求**（409/业务码"重复提交"），防重复提交/重复扣减；**v1 不缓存首次响应**（marker 去重，非"返回首次结果"，§4.1）；**业务失败 evict marker**（`@Idempotent` AOP 外层包 `@Transactional`：putIfAbsent -> [txn 业务 commit] -> 成功保留/抛错 rollback 后 evict），允许同 key 重试、成功才 409 拒重试；**已知边界**：cache marker 不与 DB txn 原子，覆盖客户端重试/并发双提交，**commit-then-response-loss**（已提交、响应序列化失败误触发 evict）极端场景不覆盖（严格防重复执行须 DB txn-coupled marker，v1 不做、留后）。
- 默认应用于资源型 POST/PUT；查询不启用。

### 7.4 弹性与容错
- **出站调用**：`RestClient`/`@HttpExchange` 统一经 Resilience4j 装饰（超时 / 熔断 / 重试 / 隔离），默认超时值 + 可配置；不裸调无超时的客户端。
- **优雅关停**：Boot 4 graceful shutdown + `spring.lifecycle.timeout-per-shutdown-phase` 超时，部署/重启时不中断在途请求。
- **HikariCP 调优**：连接数、超时、泄漏检测按 profile 配置（prod 严，dev 宽）。
- **限流分层**：Bucket4j（请求级 per-IP/per-user、开放接口 per-app rate_qps/rate_day），与 §5.4 一致；含 `/auth/login`、`/auth/captcha` per-IP 限流防撞库（§5.3）。**Bucket4j 本地/Redis 后端随 `spring.cache.type` 耦合**（caffeine=本地、redis=分布式、none=本地仅单实例），§4.3。

### 7.5 全局错误码与 i18n
- 统一错误码字典（`ResultCode` + 业务模块扩展码段），与 ProblemDetail 的 `detail`/`type` 对齐；`ResultCode` 置 `ProblemDetail.type`（URI）或自定义扩展属性，供前端按码兜底。
- **本地化归属（后端主导）**：`ProblemDetail.detail` 由后端 `MessageSource` 按 `Accept-Language` 国际化下发；前端直接渲染 `detail`，缺 `detail` 时按 `ResultCode` 查自身 i18n 字典兜底。`Result<T>` 成功态不带本地化文案（前端自渲染）。

### 7.6 时区与时间处理策略（贯穿约定，P0 焙入）
审计字段（§3.1）、token 过期（§4.2）、日志时间戳（§7.1）、nonce 时间戳窗口（§5.4）均涉时间，须统一口径避免跨时区错乱：
- **DB 层 UTC**：MySQL 连接 `serverTimezone=UTC`（JDBC URL 显式带，勿依赖容器默认时区）；时间列存 UTC 语义。P0 核对 Connector/J 9.x `serverTimezone` 行为 + Flex/MyBatis-Spring 对 `TIMESTAMP`/`DATETIME`/`LocalDateTime`/`Instant` 映射（`TIMESTAMP` 自动时区转换 vs `DATETIME` 字面值，以实跑为准）。
- **Java 层**：实体时间字段统一 `LocalDateTime`（UTC 语义，对齐 `DATETIME`）或 `Instant`（绝对时刻）；**不裸用 `java.util.Date`**。审计字段由 listener 填 UTC `now()`（`Instant.now()`/`LocalDateTime.now(ZoneOffset.UTC)`，不裸用 `LocalDateTime.now()`--JVM 时区，§3.1；经 `framework-core` 的 listener）。
- **序列化（Jackson）**：响应时间字段 ISO-8601 带时区偏移（全局 `JavaTimeModule` + `WRITE_DATES_AS_TIMESTAMPS=false` + `TimeZone.UTC`，或 `@JsonFormat(shape=STRING, pattern="yyyy-MM-dd'T'HH:mm:ssXXX")`，`framework-web` 的 `JacksonConfig` 装配）；入参反序列化接受带偏移 ISO-8601 解析为绝对时刻；前端按浏览器本地时区渲染。
- **业务计算**：过期判定（token/nonce 窗口/密码过期）一律基于 `Instant` 绝对时刻比较，不比较裸 `LocalDateTime` 字面值；定时任务（§4.2 过期清理）cron 调度显式指定业务时区（`CronExpression` 带 `TimeZone`），避免 UTC 凌晨误触业务峰值。
> 时区属横切约定，P0 焙入（JDBC URL + Jackson 全局配置 + InsertListener UTC `now()`），后补需全局改序列化与已存数据口径、代价高。**`serverTimezone` ≠ 会话 `time_zone`**：`onInsertValue="now()"` 与 MySQL `now()` 走会话 `time_zone`，须 `connectionInitSql=SET time_zone='+00:00'` 或 MySQL `default-time-zone='+00:00'` 保 UTC（`serverTimezone` 仅告知驱动服务器时区、不设会话），P0 实测。Connector/J / Flex 时间映射行为 P0 实跑确认。

---

## 8. 测试与质量门

### 8.1 测试策略
- **测试金字塔**：单元（service/util，占多数）> 集成（mapper/controller 真起依赖）> 契约 > 端到端（少量）。
- **Testcontainers 集成测试骨架**：MySQL + Redis 真实容器起，测 mapper CRUD、缓存切换、鉴权链、数据范围；不依赖外部常驻环境。
- **ArchUnit 架构测试**（§2.3）：固化模块 DAG，CI 强制；防 `security->openapi` 等反向依赖回归。
- **双过滤链运行期共存测试**（集成）：ArchUnit 只管编译期互不依赖；运行期须测 `/openapi/**` 只走 `AppAuthFilter`、`/system/**`/`/auth/**` 只走 `TokenAuthFilter`、`/auth/login`/`/auth/captcha` permitAll、catch-all `/**` 兜底链 deny-by-default 命中（其余路径拒）且 `/error` permitAll 不串链，确认 `@Order`+`RequestMatcher` 命中无串链（§5.1）。
- **撤销时效测试**：登出/踢人在单实例即时失效；（多实例）验证 Redis 在场时跨实例即时、Redis 缺席时滞后 ≤ TTL（§4.4）。
- **虚拟线程 pinning 实测**：P0 用 `-Djdk.tracePinnedThreads=full` 跑真实 DB 压测，确认无 JDBC `synchronized` pin（§1）。
- **覆盖率门槛（JaCoCo）**：行/分支覆盖设下限（如 70%），CI 不达则红；关键模块（鉴权/数据范围/缓存）要求更高。
- **属性测试**：鉴权判定、数据范围解析(含 5 种 data_scope,仅本人=`create_by` 过滤、EXCLUDED 排除表放行、null UserContext fail-closed 抛错、越权 scoped select 返回 null->404、JOIN+别名/子查询下 dialect 逐表注入不畸变 SQL)、token 轮换等关键逻辑用属性测试覆盖边界。
- **契约测试**：开放接口对外契约稳定化（可选，P5）。

### 8.2 工程实践与质量门
**CI/CD（GitHub Actions）**，流水线 `build -> test -> 静态分析 -> SCA -> 构建镜像 -> 部署`，每环有门槛：
- **build + unit test**：`./mvnw -B verify`。
- **集成测试**：Testcontainers（GitHub Actions runner 支持 Docker）。
- **静态分析**：Spotless（代码格式化，google-java-format/palantir-java-format）+ Checkstyle（风格规则检查，与 Spotless 分工：前者重排格式、后者查命名/圈复杂度等规则）+ SpotBugs + ErrorProne + ArchUnit。
- **SCA**：依赖漏洞扫描（如 `org.owasp:dependency-check` 或 Trivy），有高危则红。
- **覆盖率**：JaCoCo 报告 + 门槛检查。
- **构建镜像**：多阶段 Dockerfile（构建层 + 运行层，JDK 25 runtime，非 root）。
- **部署**：触发条件按分支（main -> 发布镜像 tag）；P8 起接 docker-compose 部署示例。

**静态分析**：Spotless 统一代码风格；SpotBugs/ErrorProne 查缺陷；ArchUnit 查架构违规；可选 SonarQube 集成。**ErrorProne + Lombok + Flex APT 共存**：均挂 javac，须在 `annotationProcessorPaths`/`maven-compiler-plugin` 配置中正确排序（见 §1 canonical 排序），P0 验证同编译不冲突。pre-commit 钩子（可选）本地跑 Spotless + 快速测试。

**部署形态（docker-compose 单机）**：
- `docker-compose.yml`：MySQL + Redis（可选）+ cherry-admin app + **nginx 反代**（统一对外端口、`/`->前端静态、`/api`->admin，使前后端同源--§6 `SameSite=Lax` refresh cookie 依赖同源；不同端口=跨源、Lax 不带跨站 POST cookie、refresh 断；前端构建产物由 nginx 托管静态资源），**nginx 终止 TLS**：prod 终止 HTTPS（§6 `Secure` cookie 依赖），dev 经 mkcert/自签本地证书起 https 与 prod 同口径（或 dev profile 关 `Secure`、走 http），一键起。
- `.env` 注入配置/密钥；`.env.example` 入库。
- 不引入 K8s manifests/Helm（按既定选择）；但镜像按 12-factor 构建，将来可平滑上 K8s。
- 默认账号 `admin/admin123` 仅 dev；**prod 启动检查硬化**：profile=prod 时若 `sys_user` 仍存**种子默认密码哈希**（与 `V1__init` 写入的 BCrypt 哈希逐字节比对；**非弱口令检测**--BCrypt 随机盐，改回 `admin123` 也不会命中同一哈希，仅捕获"从未改过种子"）即**拒启**，强制首次改密后方可运行。

**文档与 ADR**：
- **ADR**：`docs/adr/` 下记录架构级选型与取舍（不透明 token 鉴权、显式数据范围、DB 事实源会话、加密延后、单租户等），便于团队溯源与演进；本 PLAN 即 ADR 集的纲领。**非 ADR**：缓存后端（Caffeine/Redis）、多实例撤销时效属部署规范，入 README。
- **README + runbook**：起停、配置、迁移回滚、排障、默认账号与安全提示、API 文档入口；**部署规范：Caffeine 单节点/dev、Redis 多实例 prod**（撤销即时性 + nonce/幂等跨实例正确性须共享缓存，§4.4）。

---

## 9. API 清单与规范（RESTful）

**鉴权**：`POST /auth/login|logout|refresh` `GET /auth/captcha|userInfo|getRouters`
**system**：user/role/menu/dept/dict/config 各 CRUD + 子操作（resetPwd/changeStatus/dataScope/treeselect/authRole/refreshCache/import/export 等）
**monitor**：`/monitor/operlog` `/monitor/logininfor`（list/delete/clean/reset-fail）
**开放接口**：`/openapi/v1/**`（按授权矩阵）

**企业级约定（P2/P5 落地）**：
- **响应形态边界**：错误响应**统一走 `ProblemDetail`（RFC 9457，含 `BusinessException`->4xx/5xx）**，`Result<T>` 仅成功 200 携带 `data`；客户端按二分形态处理（错误不进 `Result` 包装，避免双形态混用）。`ResultCode` 作业务码置 `ProblemDetail.type`（URI）或自定义扩展属性。**`ResultCode -> HTTP status` 映射约定**：`ErrorCode`/`BusinessException` 携带显式 HTTP 状态码（认证 401、鉴权 403、资源不存在 404、参数校验 400、乐观锁冲突 409、业务规则违反 422、限流 429、其余 5xx 500）；`GlobalExceptionHandler`（framework-web）按码映射，未显式声明的业务码默认 400/422、系统异常默认 500，映射表集中维护、可测（§8）。**void 返回（DELETE/void 操作）-> 200 + `Result<Void>`（`data=null`），不用 204 No Content**（204 空体为第三形态，破坏"成功-Result / 错误-ProblemDetail"二分模型；`Result<Void>` 保统一、可携成功业务码）。
- **校验错误**：Bean Validation（`@Valid`）失败 -> 400 ProblemDetail，字段级违规经 `errors`/自定义扩展属性下发（`field`/`rejectedValue`/`code`），与业务错误同形态（不另起 400 包装）。
- **幂等性**：资源型 POST/PUT 支持 `Idempotency-Key` 头（客户端生成 UUID），服务端 Spring `Cache.putIfAbsent`（`idem:{key}` 命名缓存）去重，窗口内重复请求拒绝（409/业务码"重复提交"），防重复提交/重复扣减；v1 仅去重、不缓存首次响应（§4.1/§7.3）。
- **限流响应规范（429 + Retry-After）**：限流命中（§5.3/§7.4 per-IP/per-user/per-app）统一返回 **`429 Too Many Requests` + `Retry-After` 头**（秒数或 HTTP-date，取 Bucket4j 令牌恢复所需剩余时间）+ **`ProblemDetail`**（与响应形态边界二分一致，错误走 ProblemDetail 不进 `Result<T>`）；前端拦截器识别 429 按 `Retry-After` 退避提示"请求过频，请稍后重试"，**不计入 401 refresh 重试链**（§6）。
- **版本化**：URL 版本 `/v1/`（开放接口强制、内网可选），配合 `Deprecation`/`Sunset` 响应头标注废弃接口，给客户端迁移窗口。
- **分页/排序**：统一 `PageQuery` 入参、`PageResult` 出参；mapper 层走 Flex `BaseMapper.paginate(Page, QueryWrapper)` / `QueryWrapper.limit().offset()`（`Page` 为 `com.mybatisflex.core.paginate.Page`，非 MP 的 `IPage`+`PaginationInnerInterceptor`）；列表支持 `ETag`/条件查询可选。
- **排序字段注入防护（order by 列名非值，无法参数化）**：`SortQuery` 排序字段来自前端，`order by` 的列名是 SQL 标识符而非值、**不能经 `?` 参数化**，用户可控 `sortField` 拼进 SQL 即注入点（与 WHERE 的 `${dataScope}` 值参数化是两类问题，§3.4）。强制白名单：每个可排序资源声明允许排序字段集（**代码常量声明、非 admin 运行时配置，与 §3.4 `DataScopeTables` 排除常量同口径**--排序字段绑定实体列结构、误配致越权/注入），排序方向限 `ASC`/`DESC` 枚举；非法字段/方向经 `QueryWrapper.orderBy` 前拦截**抛错（400 业务码）不降级**（不静默忽略致行为不可预期）。实现经 `@Sortable` 注解或 `SortableFields` 常量 + 校验器（service 层 QueryWrapper 构造前校验）；Flex `QueryWrapper.orderBy(field, ...)` 的 `field` 必须取自白名单、**不接受裸字符串拼接**；排序入参不随 `raw @Select`（§3.4 已禁受约束表）进 SQL 字符串。

---

## 10. 业务报文加密（可选，配置开关，延期至 P8 后）

> **延期至 P8 后，不进 P0~P8 主线**：HTTPS 已覆盖传输加密与防窃听，应用层报文加密仅金融/政务/强监管等场景需要--99% 后台系统无需。设计保留备用，按需启用。

应用层报文加密，HTTPS 之上的纵深防御 / 无 HTTPS 兜底。默认关闭，配置开启，关闭时零开销透传。
- **开关与范围**：`cherry.crypto.enabled`（master 开关，缺省 `false`）+ `cherry.crypto.paths`（路径匹配，缺省 `/auth/login,/system/**`）；命中路径的请求/响应体加密，未命中与 `/openapi/**`（已走 HMAC）、`/auth/captcha`（图片）不加密。
- **算法**：AES-GCM 加密报文体（带完整性校验）；RSA-OAEP 包裹每次请求的随机 AES 密钥--前端生成 AES key+iv，用后端 RSA 公钥加密 key，body 用 AES 加密；后端 RSA 私钥解出 AES key 再解 body。避免静态共享密钥泄露。`cherry.crypto.mode=rsa`（默认，动态密钥）/ `=shared`（固定配置密钥，开发调试用，勿用于生产）。
- **实现**：`cherry-framework-web/crypto/`，用 `RequestBodyAdvice`/`ResponseBodyAdvice`（与 Jackson 解耦）；`@AutoConfiguration @ConditionalOnProperty(cherry.crypto.enabled)`，关闭即不装配。JDK 内置 `javax.crypto`，无额外依赖。
- **密钥**：RSA 公私钥对 `cherry.crypto.rsa-public-key`/`rsa-private-key`，私钥外部化、不进代码库（§7.2）；前端内嵌公钥。
- **前端**：开启时 axios 请求拦截器随机 AES key/iv -> 加密 body -> `X-Crypto-Key`=RSA 包裹的 AES 密钥、`X-Crypto-Iv`=iv（GCM nonce 非密，明文）；响应拦截器先解密再按 `Result<T>`/ProblemDetail 解析。
- 与错误体一致：解密后仍是 `Result<T>`（成功）/ `ProblemDetail`（业务异常），加密层在序列化之下；**安全过滤链层 401/403 不经 Advice，返回明文 ProblemDetail**，前端在加密路径上解密失败即按鉴权错误处理。

---

## 11. 实施阶段（每阶段可检视）

| 阶段 | 内容 | 检查点 |
|---|---|---|
| P0 版本验证+地基 | 父POM+最小admin 启动 Boot4.1/JDK25；连 MySQL；验证 MyBatis-Flex(含回退梯度)/MapStruct/Lombok/springdoc/虚拟线程属性+JDBC pinning/Resilience4j；结构化日志+traceId/MDC+TaskDecorator 地基（§7.1）；actuator health+liveness/readiness 探针骨架（§7.1）；时区口径（§7.6）；BaseEntity 企业版（§3.1）；多 profile+env 配置骨架（§7.2）；ArchUnit 规则骨架（§2.3）；GitHub Actions 基础流水线（§8.2） | `mvn spring-boot:run` 通 + 日志含 traceId + `/actuator/health` 就绪探针 UP |
| P1 骨架 | 多模块 POM；common(纯Java)+framework-api(SPI 契约:CurrentUserProvider/UserSessionPort/DomainEventPublisher;`LoginUserLoadPort` 等余端口随用随加)；framework-core(BaseEntity+MyBatis-Flex,经 CurrentUserProvider)/framework-cache(自定义 CaffeineCacheManager bean)/framework-web(异常+CORS+安全头+DomainEventPublisher 适配)；Flyway baseline+V1__init(admin 账号+DDL,BCrypt)+R__seed_*(菜单树/字典/超管角色)；ArchUnit 规则就位(含 common JDK-only) | 建表+种子+架构测试绿 |
| P2 缓存+会话+安全 | framework-cache/security/core：自定义 CacheManager(`spring.cache.type` 三态,§4.1)+命名缓存(6 框架缓存,openapi:nonce 至 P5 始消费)；会话落库(sys_token/sys_refresh_token)+token_version 踢人(含 auth:version 缓存驱逐)+DB CAS 轮换（§4.2）；RateLimiter 走 Bucket4j；LoginUser/SecurityUtils/SecurityCurrentUserProvider 落 framework-security；UserSessionPort 端口在 framework-api、实现落 cherry-system；双过滤链(/openapi 链归 framework-openapi,与 security 互不依赖,§5.1)；RBAC(@PreAuthorize+PermissionService)；不透明 token(签发/校验/刷新/登出/踢人)+验证码；安全加固(密码策略/失败验证码升级/会话上限/脱敏/安全头/CORS,§5.3) | token 机制通(签发->受保护接口 200/无 token 401->刷新->登出->踢人即失效) |
| P3 系统业务 | cherry-system：user/role/menu/dept/dict/config CRUD；`SysUserService.loadForLogin`->`UserContext`、`TokenService.issue` 组装 `LoginUser`；AuthController 内聚于 cherry-system 真实登录(组合 loadForLogin+`TokenService.issue`)；角色-菜单；菜单树/getRouters/userInfo；Resilience4j 出站+优雅关停+慢 SQL 日志（§7.4） | 各模块可用 + 真实登录拿 token + controller 随 service 内聚产出可跑 endpoint |
| P4 权限+日志 | framework-datascope/log：数据权限走 Flex `IDialect`（`DataScopeDialect` 重写 `forSelectByQuery`：SELECT 注入、`QueryWrapper.and` 参数化、null UserContext fail-closed、写侧查后改、ArchUnit 禁受约束表 raw `@Select`、`DeptStrategy` 覆盖 5 种 data_scope，详见 §3.4）+ `@Log`/`OperLogAspect`（发 `OperLogEvent`，cherry-system listener 落库）；操作/登录日志查询；鉴权/数据范围属性测试 + 覆盖率门槛 | 不同角色看不同数据 + 越权改/删经查后改前置 select 返回 404（§3.4）+ 仅本人过滤生效 + null UserContext 抛错 + 架构测试绿 |
| P5 开放接口 | cherry-system/framework-openapi(+core 限流)：sys_app/api/app_api；AppAuthFilter(HMAC+nonce 防重放,openapi:nonce 缓存)；OpenApiAuthorizationManager；Bucket4j 限流；@OpenApi(version) 注解扫描；幂等键+版本化/Deprecation（§9） | 外部带 Key 调通+限流+防重放 |
| P6 前端骨架 | Vite+Vue3+TS+EP+Pinia+Router；axios(401 refresh/ProblemDetail 解析)；动态路由；layout；登录页；v-permission；401/404；i18n；前端版本核对 | 登录进首页+动态菜单 |
| P7 前端系统页 | system/monitor 各页面；dashboard(echarts) | 全功能可用 |
| P8 收尾 | docker-compose(MySQL+Redis+app)+.env/.env.example；README+runbook；默认账号(仅 dev+prod 启动检查拒启,§8.2)；API 文档；ADR 集整理；GitHub Actions 全流水线(含 SCA/镜像) | 一键起+文档+CI 绿 |

> Redis 为可选性能/一致性增量：会话以 DB 为事实源（会话有效性含 Redis 也正确、无 Redis 多实例也正确；撤销时效/nonce/幂等的跨实例即时性多实例需 Redis，§4.4）；缓存统一 `spring.cache.type`，引入 starter 即接管，无 `cherry.cache.type`。ES/Mongo 不纳入。业务报文加密(§10)延期至 P8 后。可观测性仅焙地基，OTel/Prometheus 为可选 seam。部署为 docker-compose 单机，不做 K8s。

> **P2 阶段说明**：P2 内容密集，可按 P2a（缓存 + 会话/Token 生命周期 + token_version 踢人 + 内网单链 + 验证码）/P2b（RBAC `@pms` + 安全加固 + 限流 + `/openapi` 链）切分以利检视（阶段编号不变）。**序列澄清**：(1) `/openapi` `SecurityFilterChain` 其端口 `AppCredentialPort`/`OpenApiAuthPort` 实现落 P5 `cherry-system`，P2 可整链延至 P5（openapi 链与三端口均延后、无须 stub，P2 检查点不含 openapi）；若 P2 欲提前注册链骨架，openapi 三端口须与 `LoginUserLoadPort`/`UserSessionPort` 同样提供 stub。(2) P2 缺 `cherry-system`，Token 签发经测试桩或最小 login 直接调 `TokenService.issue`；`auth:token` miss 重建经 `LoginUserLoadPort`（§2.4）、`token_version` 读写经 `UserSessionPort`（§2.4），二者实现均落 P3 `cherry-system`，故 P2 须为 `LoginUserLoadPort` + `UserSessionPort` 同时提供 stub（踢人/版本校验在 P2 用 stub 验证 `TokenService` 编排，真表 `sys_user.token_version` 端到端留 P3）；miss 路径 P2 测试走命中缓存回避，或经 stub 兜底以免 NPE。

> **P3/P4 序列澄清**：P3 CRUD 点操作查后改（`selectOneByQuery` 载入 -> `update/delete WHERE id`）代码模式 P3 落地、数据范围强制在 P4 `DataScopeDialect` 注册前为惰性--P3 未注册 dialect，`selectOneByQuery` 不注入 dept 条件、越权返回实体（非 null/404）；P4 注册 `forSelectByQuery` 后同一 `selectOneByQuery` 自动经 dialect 注入、越权 -> null -> 404 生效（查后改代码不改、dialect 透明接管）。故 P3 检查点只验"查后改代码模式 + 功能权限"，越权->404 留 P4（与 P4 检查点自洽）。

> **多实例验证边界**：§4.4 多实例撤销时效（kick ≤60s、per-token 登出/refresh ≤2h 跨实例）P0~P8 不验证--P8 docker-compose 单实例无跨实例场景；多实例 Redis 跨实例正确性延后至部署期/多实例环境（或可选 P8+ 多实例冒烟）。P0~P8 覆盖单实例全功能 + Redis 模式单实例下共享缓存路径，不覆盖多实例驱逐传播。

---

## 12. 风险与验证（P0 首要）

| 风险 | 应对 |
|---|---|
| MyBatis-Flex Boot 4/JDK 25 starter | `com.mybatis-flex`；starter 已发布（§1）；P0 实跑验证最新版在 Boot 4.1.0/JDK 25 下运行正常 + mybatis-spring 兼容 Spring 7（文档已发≠运行兼容）；starter 须显式 `spring-boot-starter-jdbc`。回退梯度见 §1 |
| MyBatis-Flex 乐观锁冲突行为 | 已核对文档（§1/§3.1）：冲突返回 affected=0、不自动抛异常（仅 version 为 null 抛 `ENTITY_VERSION_NULL`）-> service 层手查 `affected==0` 抛 `OptimisticLockException`（全局处理器转 409）。P0 实跑确认文档行为 |
| 时区映射（Connector/J 9.x + Flex/MyBatis-Spring） | `serverTimezone=UTC` 行为 + Flex/MyBatis-Spring 对 `TIMESTAMP`/`DATETIME`/`LocalDateTime`/`Instant` 映射以实跑为准（§7.6）；P0 确认实体时间字段读写无时区漂移、Jackson 序列化为 ISO-8601 带偏移。`serverTimezone` ≠ 会话 `time_zone`，须 `connectionInitSql=SET time_zone='+00:00'` 或 MySQL `default-time-zone='+00:00'` 保 UTC，P0 实测 |
| springdoc Boot 4 | P0 验证 3.x；不过则文档暂缓 |
| 虚拟线程属性名(Boot 4) + MDC 跨虚拟线程传递 + JDBC pinning | P0 确认属性名 + 配 `TaskDecorator`，验证 traceId 贯穿 `@Async`/虚拟线程；实测 Connector/J 9.x 不 pin 虚拟线程（`-Djdk.tracePinnedThreads=full`） |
| Resilience4j Boot 4 | P0 验证 2.x |
| MapStruct JDK 25 | P0 验证 1.6+ |
| Apache Fesod(孵化中) JDK 25/Boot 4 | P0 核对 `org.apache.fesod:fesod-sheet` 显式兼容 + 底层 POI 5.5.1 版本冲突 + 传递 Ehcache 不被 `CacheAutoConfiguration` 误拾（framework-cache 已排除之，§4.1，P0 实测确认隔离）；孵化中治理风险，§1 |
| Lombok↔MapStruct↔Flex APT 处理器顺序 | canonical 排序见 §1；P0 验证 mapper/`TableDef` 编译期生成不冲突 |
| 自定义 CacheManager 后端选择 | P2 验证 `spring.cache.type` 缺省=caffeine、`=redis` 切 Redis、`=none` no-op 关停（§4.1）；`=redis` 无 Redis 时 fail-fast |
| Caffeine 无 TTL 默认陷阱 + 缓存属主 | framework-cache 自定义 CacheManager（§4.1）：只注册 6 框架缓存 + 默认 TTL 兜底（不用 `spring.cache.caffeine.spec`，不做重启动检查）；业务缓存自贡献 `CacheSpec`；framework-cache 不感知业务 |
| Bucket4j Redis 依赖形态 | 本地 `bucket4j_jdk17-core` 在 framework-core、Redis `bucket4j_jdk17-lettuce`+`redis-common` 在 framework-cache（§4.3）；lettuce 作 framework-cache optional dep；`bucket4j_jdk17-redis` 聚合包勿直接用；redis 模式缺 lettuce 即 fail-fast（与 §4.1 RedisCacheManager 同口径）；复用 Spring Lettuce；P2 验证 |
| 多实例无 Redis 撤销时效 | 单实例/Redis 即时；多实例+Caffeine 撤销滞后 ≤ TTL。多实例 prod 须 Redis，`auth:version` TTL≤60s（§4.4） |
| tianai-captcha Boot 4 starter | P2 接入时验证 starter 兼容；不兼容则核心库 + 自接 Spring Cache（captcha 命名缓存） |
| 前端版本(Pinia/Router/Vite) | P6 接入时核对实际可用版本 |
| HMAC 窗口内重放 | nonce 去重（Spring Cache 命名缓存），P5 验证（§5.4） |
| token_version 并发踢人/轮换竞态 | DB 行级 CAS（refresh `used=0 AND token_version=?`、踢人 `token_version+1`）保证原子，P2 验证并发 refresh 不重放、踢人后 access+refresh 双双失效（refresh 受版本约束、stolen refresh 无法续命，§4.2/§3.2/§5.3） |
| 数据权限 forSelectByQuery 覆盖范围（读+查后改，已核实官方文档） | 方式1 只覆盖 QueryWrapper select，不覆盖 raw `@Select`--ArchUnit 禁受约束表 raw `@Select` 强制经 dialect（§3.4）。P0 验证 `selectById` 是否经 `forSelectByQuery`（已用"查后改 load 统一 selectOneByQuery"纪律规避）。漏路径则升级方式3 `prepareAuth` SQL-string 重载或补只读 Interceptor 兜底。写侧不注入（查后改）-> 写侧覆盖风险消除。P4 显式验 JOIN+别名/子查询/UNION 下 `CPI.getQueryTables` 别名解析与逐表注入不畸变 SQL（最易翻车处）；不便注入即退 bulk 业务代码（§3.4），或升级方式3 `prepareAuth` |

> 不透明 token 方案免除了 JJWT 依赖与密钥/黑名单管理，P0 无需再验证 JWT 库兼容性。

> **Boot 4.1.0 + JDK 25 为硬约束，绝对不降级**（用户拍板）：不允许退到 Boot 3.x / JDK 21 LTS 或更低版本。原"全局回退梯度（≥3 项不兼容即整体退 Boot 3.4 + JDK 21）"作废--不存在平台降级逃生口。P0 验证项密度高不构成降级理由，而是逐库 go/no-go：任一关键库在 Boot 4.1.0/JDK 25 下不兼容时，处置严格限于单库层面--fork/patch、或换用 Boot 4 兼容的等价库（Flex 不兼容走 §1 ①②梯度、Fesod 不行换 FastExcel/EasyExcel 等价库、springdoc 不行换备选或暂缓 API 文档），平台版本不动。此约束抬升 P0 临界性：每项验证即该库真实通行证、无平台回退兜底；P0 结束据实跑结果决定的是"换哪库/打哪补丁"，而非"退哪个版本"。§1 ②梯度末选节点（`mybatis-spring-boot-starter`）本身须 Boot 4 兼容方为有效 fallback--若 vanilla MyBatis 亦无 Boot 4 starter，则 Flex 须工作、无 ORM 退路，P0 一并核验。

---

## 13. 范围与节奏

工程量大。按 P0->P8 顺序推进，每阶段结束暂停供检视。默认先做后端 P0~P5，确认后再做前端 P6~P8。

> 批准后即从 P0 开始。如对企业级地基的范围、技术选型或阶段顺序有调整，请在批准前指出。

### 显式未覆盖（企业级，当前范围不做，列明边界以免误判已做）
- **合规审计不可篡改性**：`sys_oper_log` 为可查可删日志（`/monitor/operlog` 支持 clean，§9），非 append-only/WORM 审计链。SOX/GDPR/等保合规须独立 append-only 审计存储，当前不做。
- **PII / 数据留存 / 被遗忘权**：未涉数据留存策略与 right-to-erasure（GDPR），涉欧盟/监管行业须补。
- **DB 连接 TLS / TDE**：MySQL 连接 TLS（`ssl-mode`）与静态数据加密（TDE）未提，prod 由 infra 侧配。
- **反代后限流 IP 提取**：Bucket4j per-IP 限流在反代/LB 后须正确配 `X-Forwarded-For` 信任（`server.forward-headers-strategy`），否则被绕过/误计--部署期配置，README 须提示。
- **安全响应头枚举**：framework-web 装"安全响应头"（§2.1），但 CSP/HSTS/`X-Frame-Options`/`X-Content-Type-Options`/`Referrer-Policy` 具体策略与 prod 值须落地枚举（当前未逐项定）。
- **CORS prod 收紧**：`allowed-origins` prod 须显式白名单（非 `*`），部署期核对。
- **SBOM / 供应链**：CI 有 SCA（§8.2），无 SBOM 产物（CycloneDX）。
- **HA / DR / 备份**：部署为 docker-compose 单机（SPOF，§8.2），多实例/灾备/备份策略为部署侧扩展，当前不做。
