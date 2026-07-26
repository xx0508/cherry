# cherry 脚手架实施方案（终稿）

> 后端 cherry-server（Spring Boot 4.1.0 + JDK 25 + MyBatis-Flex）｜前端 cherry-web（Vue3 + Element Plus 2.14.3 + Vite + Pinia + Vue Router）
> 目标：**企业级**可复用的后台管理系统基础脚手架。**当前范围限定在系统层**（RBAC / 基础设施 / 开放接口框架 / 横切地基），业务模块后续按需横向扩展。
>
> **企业级原则**：把系统层**地基做厚**--早焙入便宜、后补极贵的横切关注点（架构约束 / 可观测性地基 / 审计字段 / 配置外部化 / 幂等 / 弹性 / 测试金字塔 / 质量门）；而 ABAC、业务报文加密、业务模块等**功能层**继续延后，不在当前范围造大而全；**多租户经 Flex 内置机制焙入系统层地基**（per-tenant 表 `tenant_id` 列 + `TenantFactory` 自动过滤 + `TenantProvider` SPI，§3.3/§5），不属功能层延后之列。**显式优于隐式**（不透明 token、非全局 SQL 改写、显式数据范围）。分层采用 DDD-lite / Clean Architecture：`common`=纯 Java 内核（JDK only），`framework-api`=扩展契约（SPI），`framework-*`=技术实现，`system`=业务；依赖单向自上而下（见 §3）。

---

## 1. 技术栈与版本

### 后端
| 组件 | 版本 | 备注 |
|---|---|---|
| JDK | 25 | 已配置 temurin-25 |
| Spring Boot | 4.1.0 | Framework 7 / Security 7 |
| MyBatis-Flex | 1.11.8 | Boot 4 starter `mybatis-flex-spring-boot4-starter`；须显式加 `spring-boot-starter-jdbc` |
| MySQL Connector/J | 9.x | |
| HikariCP | Boot 自带 | 默认连接池，调优见 §10.4 |
| Caffeine | 最新 | 默认缓存 |
| Redis (Lettuce) | Boot 自带 | **可选**，引入即接管 |
| Bucket4j | 最新 8.x（8.19+） | 限流；本地/Redis 双实现，随 `spring.cache.type` 切换（见 §10.4） |
| MapStruct | 1.6.x | **P0 验证 JDK 25**；实体↔DTO 编译期映射 |
| Lombok | 最新 1.18.x | **P0 验证 JDK 25 支持**（Lombok 与 JDK 强绑定，每版 JDK 常需新版 Lombok，勿假设版本号，以实跑为准） |
| Flyway | Boot 自带 | baseline + 约定见 §5 |
| springdoc-openapi | 3.x | **P0 验证 Boot 4**；Boot 4 对应 3.x（2.x 是 Boot 3 的，不混用） |
| spring-boot-starter-validation | Boot 自带 | **显式加**（Boot 3+ `starter-web` 不再传递 validation，§8 `@Valid` 依赖之） |
| ShedLock | 5.x | **多实例可选**（§4.2 过期清理 leader 选举协调；单实例 docker-compose 不需要） |
| Resilience4j | 2.x | **P0 验证 Boot 4**；出站调用超时/熔断/重试/隔离（§10.4） |
| Micrometer | Boot 自带 | 指标地基；Prometheus registry 为可选 seam（§10.1） |
| 验证码 | tianai-captcha | 行为验证码 + 轨迹 + 风险评分；**P2 接入时验证 Boot 4 starter**，不兼容则核心库 + 自接 Spring Cache（captcha 命名缓存，5min TTL） |
| 测试 | JUnit 5 + AssertJ + Testcontainers + ArchUnit + JaCoCo | 见 §11 |
| 静态分析 | Spotless + SpotBugs + ErrorProne | CI 质量门（§12） |
| Excel 导入导出 | Apache Fesod（`org.apache.fesod:fesod-sheet`，孵化中） | §8 system import/export；流式读写控内存；P0 兼容验证见 §14 |

> **版本钉死（P0 后）**：表中"最新"项（Caffeine/Bucket4j/MapStruct/Lombok/MySQL Connector/J 等）P0 验证通过后须在 §1 回填**确切版本号**并经父 POM `<properties>` 锁定，保 CI 可复现、防"最新"漂移引入回归；P0 前不臆测版本。
>
> 不可变数据（DTO/VO/配置/`Result<T>`/查询参数）用 record；可变实体（MyBatis 实体需无参构造+setter）用 Lombok `@Data`/`@Setter`（实体建议 `@EqualsAndHashCode(of="id")`，避免 `version`/`deleted` 进入 equals/hashCode 误伤 Set/Map key），DI 注入用 `@RequiredArgsConstructor`、日志用 `@Slf4j`。ORM 用 MyBatis-Flex + MapStruct；Lombok 与 MapStruct 共存需 `lombok-mapstruct-binding` + 处理器排序（`annotationProcessorPaths` 中 Lombok + `lombok-mapstruct-binding` + MapStruct + **`mybatis-flex-processor`（Flex APT 生成 `TableDef`）**，P0 验证 mapper/`TableDef` 编译期生成，ErrorProne 共存见 §12.2）。不裸用 Java `ServiceLoader` SPI，基础设施统一走 Spring `@AutoConfiguration`（`AutoConfiguration.imports` 登记）。密码 BCrypt；验证码状态存 Spring Cache（captcha 命名缓存，5min TTL）；会话 token 落库（DB 事实源，见 §4/§6）；鉴权用**不透明 token**（非 JWT，无需 JJWT 依赖）。

### 前端
Vue 3.5 / Element Plus 2.14.3 / Vite / Pinia / Vue Router / TypeScript 5 / axios 1 / unplugin-auto-import + unplugin-vue-components / @vueuse/core / nprogress / js-cookie / echarts / vue-i18n。
> 前端版本号（Pinia/Vue Router/Vite 主版本）更新快，**P6 接入时核对实际可用版本**，不凭假设。

---

## 2. JDK 25 / Spring Boot 4 特性落地

| 特性 | 用法 |
|---|---|
| 虚拟线程 | `spring.threads.virtual.enabled`（P0 确认属性名）；Tomcat 请求线程 + `@Async`；JDBC pinning 风险与处置见 §14 |
| record | DTO / VO / 配置属性 / `Result<T>` / 查询参数 |
| sealed + switch 模式匹配 | 类型枚举、菜单/日志类型分发 |
| record pattern | 解析日志事件、复杂结果 |
| JSpecify `@NullMarked` | 包级空安全（Spring 7 已采用）；**注意 MapStruct 生成代码默认不带空标注**，P0 编译期留意告警 |
| RestClient / @HttpExchange | 替代 RestTemplate；**统一经 Resilience4j 装饰**（§10.4） |
| ProblemDetail (RFC 9457) | 全局异常标准化错误体 |
| Spring Security 7 `AuthorizationManager` | 自定义功能级 + 请求级鉴权 |
| 结构化日志 + traceId/MDC | 可观测性地基（§10.1），**虚拟线程下 MDC 跨线程传递需配 `TaskDecorator`**，P0 焙入 |
| 优雅关停 | Boot 4 graceful shutdown + 超时（§10.4） |

> 具体属性名/API 以 P0 实跑为准，不凭记忆假设。

---

## 3. 后端模块结构

采用 DDD-lite / Clean Architecture 分层：`common`=语言基础能力，`framework-api`=扩展契约（SPI），`framework-*`=技术实现，`system`=业务。依赖严格单向自上而下。**功能模块内聚**：`cherry-system`（及将来 `cherry-business-*`）自带 controller+service+mapper，是自包含功能模块；`cherry-admin` 为纯启动壳（main+yml+Flyway），不含功能 controller（见 §3.2）。

```
cherry-server/
├─ pom.xml                     # 父 POM 统一版本 + pluginManagement + dependencyManagement
├─ cherry-common/              # 纯 Java 内核（JDK only：无 Spring/MyBatis/Security/Redis/Web）
│   ├─ result/    Result<T>, PageResult, ResultCode
│   ├─ exception/ BusinessException, ErrorCode
│   ├─ enums/    DataScope, BusinessType, MenuType, StatusEnum...
│   ├─ constant/ CommonConstants, RegexConstants, CacheConstants, SecurityConstants, TenantConstants(DEFAULT_TENANT_ID/NONE 哨兵)
│   ├─ model/    PageQuery, SortQuery, IdRequest
│   ├─ validator/ ValidationUtils
│   └─ utils/    StringUtils, CollectionUtils, JsonUtils, DateUtils
├─ cherry-framework/           # 父 POM(packaging=pom)，聚合下列基础设施子模块
│   ├─ cherry-framework-api/       # SPI 契约层（纯 Java 接口，仅依赖 common）：CurrentUserProvider+UserContext、UserSessionPort、LoginUserLoadPort、AppCredentialPort、OpenApiAuthPort、OpenApiRegistryPort、DomainEventPublisher、TenantProvider+TenantContextHolder(本版实现,见 §3.3)
│   ├─ cherry-framework-core/      # mybatis(MybatisFlexConfig/InsertListener+UpdateListener 审计填充[经 MyBatisFlexCustomizer+FlexGlobalConfig.registerInsertListener 全局注册]/**BaseEntity 企业版**+BaseEntityMapper extends Flex BaseMapper)、ratelimit(RateLimiter 端口+本地 bucket impl `bucket4j_jdk17-core`；Redis bucket impl 归 framework-cache)；经 CurrentUserProvider 取用户填审计字段
│   ├─ cherry-framework-cache/     # **自定义 CacheManager**(`spring.cache.type` 三态:`CaffeineCacheManager` 缺省/`RedisCacheManager`/none no-op,见 §4.1)+`CacheSpec`(name+ttl) 贡献机制：**只注册 5 框架缓存**(auth:token/captcha/idem/loginfail/openapi:nonce)+自定义默认 TTL 兜底(不用 spring.cache.caffeine.spec,免重启动检查)；业务缓存(dict/config/未来)由业务自贡献 CacheSpec，**不感知业务**；key-prefix 经独立 @Value 绑定(默认在 common CacheConstants)；DB 不经此层
│   ├─ cherry-framework-web/       # GlobalExceptionHandler(ProblemDetail)、XssFilter、JacksonConfig、CORS、安全响应头、DomainEventPublisher 的 Spring 适配；crypto 延后至 P8 后(见 §7)
│   ├─ cherry-framework-security/  # LoginUser(认证主体 record)、SecurityUtils、SecurityCurrentUserProvider(实现 CurrentUserProvider)；内网 SecurityFilterChain(TokenAuthFilter+@PreAuthorize 链)+catch-all 兜底链(`/**` deny-by-default,§6.1)；RBAC(PermissionService `@pms`)；handler；**TokenStore+TokenService(DB 事实源+L1/L2 复合缓存读透；miss 经 LoginUserLoadPort 取 UserContext 重建 LoginUser)**、**UserSessionPort 实现(会话生命周期 login/logout/refresh/kickUser/validateToken；token_version 已删、经反向索引 Redis SET 踢人)**；CaptchaService(Spring Cache)+tianai-captcha
│   ├─ cherry-framework-datascope/ # 数据权限走 Flex 内置 IDialect 引擎方式1(DataScopeDialect extends CommonsDialectImpl,重写 forSelectByQuery 单方法,经 DialectFactory.registerDialect 全局注册;SELECT-only 注入、CPI.getQueryTables 剔除 DataScopeTables.EXCLUDED 后逐表加条件;QueryWrapper.and 参数化非 ${};null UserContext fail-closed 抛错;写侧查后改不经 dialect、bulk/特殊走业务代码;经 CurrentUserProvider 取 UserContext)+DataScopeResolver+DataScopeStrategy(内置 DeptStrategy,可扩展);策略值 sys_role.data_scope/sys_role_dept 登录载入 UserContext、admin 经角色页配置
│   ├─ cherry-framework-log/       # @Log + OperLogAspect(经 DomainEventPublisher 发 OperLogEvent，不落库) + OperLogEvent 类型；cherry-system listener **@Async**（+虚拟线程）落库 sys_oper_log，不阻塞请求线程
│   └─ cherry-framework-openapi/   # /openapi SecurityFilterChain 自有(AppAuthFilter+OpenApiAuthorizationManager+@Order 链 bean)、@OpenApi(version/scope) 注解扫描；sys_app/sys_api/sys_app_api 数据经 framework-api 端口(AppCredentialPort/OpenApiAuthPort/OpenApiRegistryPort)向 cherry-system 取，不依赖 cherry-system
├─ cherry-system/              # 通用 RBAC + 开放接口管理（内聚功能模块：domain/mapper(+xml)/service/controller 自带）
│   └─ domain/mapper(+xml)/service/controller: User, Role, Menu, Dept, Dict, Config,
│            Logininfor, OperLog, App, Api, AppApi
└─ cherry-admin/               # 纯启动壳：main + yml(profile) + Flyway 迁移；不含功能 controller、不含 mapper xml
```

### 3.1 模块依赖（DAG，无环，自上而下单向）
> 下文 `framework-*` 为 `cherry-framework-*`（§3 树）的简写，二者同物。

```
admin              -> system（+ 将来 cherry-business-*）+ 所需 framework-*    # 纯启动壳：main/yml/Flyway + component-scan，不含功能 controller
system             -> 所需 framework-*（含 framework-web[controller 用 web 层+异常处理]、framework-security、framework-datascope[DataScopeTables.EXCLUDED 常量排除 dept 无关系统表；sys_user 等业务表默认受约束]、framework-log 接收 OperLogEvent 落库、framework-cache 贡献 CacheSpec 定 dict/config TTL）# 内聚：自带 controller，不拆 system-api
framework-openapi   -> framework-api, framework-core   # /openapi 链自有；spring-security 类型走外部依赖，与 framework-security 互不引用；sys_app/sys_api/sys_app_api(归 cherry-system)经 framework-api 的 AppCredentialPort/OpenApiAuthPort/OpenApiRegistryPort 端口取(实现落 cherry-system)，编译期不依赖 cherry-system
framework-security  -> framework-api, framework-core  # 用 CurrentUserProvider/LoginUserLoadPort 端口 + 实现 UserSessionPort（会话生命周期）+ Spring Cache(L1/L2 CacheManager) + DB(MyBatis-Flex token/会话表) + RedisTemplate(反向索引 SET, spring-data-redis optional)；编译期不依赖 framework-cache，运行期由 framework-cache 配 CacheManager+框架缓存 TTL（auth:*/idem:*），framework-cache 必须始终在场（缺席即 fail-fast 启动报错，见 §4.1）
framework-core      -> framework-api          # 经 CurrentUserProvider 取用户（不依赖 framework-security）
framework-cache     -> common                 # 配置 Spring CacheManager(Caffeine/Redis)+CacheSpec 贡献；只注册框架缓存，不感知业务；无自定义缓存抽象，不经 DB
framework-datascope -> framework-api, framework-core  # Flex IDialect 引擎需 mybatis-flex 类型(经 core)；经 CurrentUserProvider 取 UserContext（不依赖 framework-security/cherry-system；策略值登录时载入 UserContext，不查库）
framework-log       -> framework-api          # 经 DomainEventPublisher 发事件（不依赖 cherry-system/framework-security）
framework-web       -> framework-api, common  # + web/jackson；DomainEventPublisher Spring 适配
framework-api       -> common                 # 纯 Java SPI 契约
common              -> (JDK only)
```

- **`common` 纯 JDK**：不知道 Spring/MyBatis/Security/Redis/Web。`BaseEntity`（含 `@Id/@Column(isLogicDelete)/@Column(version)` 等 Flex 注解）下沉到 `framework-core`；`LoginUser`/`SecurityUtils`（依赖 `SecurityContextHolder`）下沉到 `framework-security`。`common` 只放 `Result<T>`/异常/枚举/常量/`PageQuery`/工具--真正稳定的领域基础库，替换 ORM/Security 不影响它。
- **依赖倒置（DIP）**：跨切面模块（`core`/`datascope`/`log`）需要"当前用户/事件"时，依赖 `framework-api` 的 SPI 端口（`CurrentUserProvider`/`DomainEventPublisher`），**不依赖 `framework-security` 实现**；`framework-security` 提供 `SecurityCurrentUserProvider` 等适配实现。缓存一律走 Spring `CacheManager`（标准抽象，**无自定义 `CacheStore`**），不引入缓存端口。这是对"把 `SecurityUtils` 塞进 `common` 以避免环"那个取舍的升级--既无环，`common` 又不污染。
- **多租户归属（本版焙入）**：`TenantProvider`+`TenantContextHolder` 端口在 `framework-api`（仅依赖 common）；`FlexTenantFactory`（实现 Flex `TenantFactory`、委托 `TenantProvider`、经 `MyBatisFlexCustomizer`+`TenantManager.setTenantFactory` 注册 + 全局 `setTenantColumn`）在 `framework-core`（依赖 `framework-api`、不依赖 `framework-security`，与 `CurrentUserProvider` 同 DIP 范式）；`SecurityTenantProvider` 实现（读 `LoginUser`/`UserContext`+超管判定）在 `framework-security`；`sys_tenant` 实体/mapper/service/controller 归 `cherry-system`（与 user/role 同范式）；per-tenant `sys_*` 表 `tenant_id` 列 + `sys_tenant` DDL 归 `cherry-admin` Flyway（§5）。**始终启用**（`FlexTenantFactory` 恒注册，无 `cherry.tenant.enabled` 开关）。
- **security 与 openapi 互不依赖**：`/openapi` 的 `SecurityFilterChain` 由 `framework-openapi` 自定义并注册（自带 `AppAuthFilter`+`OpenApiAuthorizationManager`+`@Order` 链 bean），`framework-security` 只拥有**内网链**；两条链各自独立 `@Bean`、靠 `RequestMatcher`+`@Order` 共存，**编译期互不引用**（openapi 需 `SecurityFilterChain`/`AuthorizationManager` 等 spring-security 类型，走外部依赖，不经 framework-security 模块）。openapi 访问 `sys_app`/`sys_api`/`sys_app_api`（归 cherry-system）同样走 `framework-api` 端口（`AppCredentialPort`/`OpenApiAuthPort`/`OpenApiRegistryPort`，见 §3.3），与 security 经 `LoginUserLoadPort` 访问 `sys_user`（cache-miss 重建 `UserContext`）同范式，编译期不依赖 cherry-system。
- **security/openapi 编译期不依赖 cache 模块**：`framework-security`/`framework-openapi` 只用 Spring `CacheManager` 标准类型（spring-context 传递可见）+ DB（经 `framework-core`），引用 `common/CacheConstants` 的框架缓存名常量；运行期由 `framework-cache` 配 `CacheManager`+框架缓存 TTL（编译期不依赖它、运行期须在场，见 §4.1）。
- `OperLogEvent` 类型放 `framework-log`（producer），`cherry-system` 依赖 `framework-log` 经 `@EventListener` 接收并落库（consumer->producer 正向）；`framework-log` 经 `DomainEventPublisher` 端口发布，不直接耦合 Spring 事件 API。
- 登录流程在 `cherry-system`（`SysUserService.loadForLogin` 构造 `UserContext`、`TokenService.issue` 组装 `LoginUser`），非 framework-security。
- 各 `framework-*` 为独立 `AutoConfiguration`，按 `AutoConfiguration.imports` 登记。业务模块后续按需横向再加（如 `cherry-business`，直接依赖 `cherry-system` + 所需 `framework-*`；**controller 跟随功能内聚、与 cherry-system 同范式**；单体方案，不拆 system-api）。

### 3.2 架构约束（ArchUnit 强制，§11）

用 ArchUnit 把上述 DAG 固化为**编译期可执行的规则**，任何反向依赖 CI 直接红，永久防回归：
- `common` **JDK only**：不得依赖 `org.springframework.*` / `com.mybatisflex.*` / 任何内部模块。
- `framework-api` 仅依赖 `common`，不得依赖任何 `framework-*` 实现或 Spring/MyBatis-Flex。
- `framework-core`/`framework-datascope`/`framework-log` **不得依赖 `framework-security`**（必须经 `framework-api` 的 `CurrentUserProvider`/`DomainEventPublisher` 端口）。
- `framework-security` 与 `framework-openapi` **互不依赖**（两条过滤链编译期独立，运行期靠 `@Order`+`RequestMatcher` 共存）；二者均**不得依赖 `framework-cache`**（用 Spring `CacheManager` 抽象 + DB）。
- `framework-openapi` **不得依赖 `cherry-system`**：访问 `sys_app`/`sys_api`/`sys_app_api`（app 凭证 / 授权矩阵 / `@OpenApi` 扫描入库）必须经 `framework-api` 的 `AppCredentialPort`/`OpenApiAuthPort`/`OpenApiRegistryPort` 端口（实现落 cherry-system），与 `framework-security` 经 `LoginUserLoadPort` 访问 `sys_user`（cache-miss 重建 `UserContext`）同范式。
- 任一 `framework-*` 不依赖 `cherry-system`/`cherry-admin`。
- **多租户（tenant）**：`TenantProvider`/`TenantContextHolder` 在 `framework-api`（仅依赖 common）；`FlexTenantFactory` 在 `framework-core`（依赖 `framework-api`，不依赖 `framework-security`/`cherry-system`，与上条 DIP 同口径）；`framework-datascope` 的 `DataScopeDialect` 与 Flex 内置 tenant 过滤须**叠加不互覆盖**（`tenant_id=? AND dept_id IN(...)`，运行期集成测试覆盖见 §11，P0 实跑确认见 §14）。
- 包分层规则：**功能 controller 内聚于各功能模块**（`cherry-system`/将来 `cherry-business-*`，controller+service+mapper 同模块）；`cherry-admin` 为纯启动壳、**不含功能 controller**；service 不直接持有 controller 类型；web 控制器注解（`@RestController`/`@RequestMapping`/`@Controller`）**仅出现在功能模块**，`framework-*`/`common`/`framework-api`/`cherry-admin` 均不得定义 web 控制器。（controller-cohesion 规则 P3 `cherry-system` 出现后始可执行；P0/P1 ArchUnit 骨架只覆盖 framework-* 层化）

### 3.3 framework-api SPI 契约

`framework-api` 只放纯 Java 接口 + 端口 DTO（仅依赖 `common`），是"扩展契约层"--换实现不污染 `common`：

- **`CurrentUserProvider`**：`UserContext current()`。`UserContext` 为纯 Java record，携带 `userId/username/deptId/deptIdSet/dataScope/roles`。`framework-security` 由 `LoginUser` 映射实现（`SecurityCurrentUserProvider`），`core`/`datascope`/`log` 注入此端口取上下文。**provider 契约（统一）**：任一实现都须**先查 `UserContextHolder`**（ThreadLocal 持 `UserContext`，定义于 `framework-api`；`runAsSystem` 推送的 systemScope 优先），再回退各自来源（security 读 `SecurityContextHolder`、fallback 返回 null）--否则 `runAsSystem` 无消费者、批处理与 `@Scheduled` 全量恒 fail-closed（§5.4/§10.1）。**fallback 与 fail-fast**：`framework-security` 缺席时由 `framework-core` 经 `@ConditionalOnMissingBean` + `@ConditionalOnNotWebApplication` 注册 fallback（仅非 web 批处理生效，`current()` 先查 `UserContextHolder`、无则返回 null）；叠加非 web 条件是为让 web 漏带 security 时 fallback 不注册 -> `InsertListener` 注入找不到 bean -> 启动期 `NoSuchBeanDefinitionException` fail-fast（与 `DomainEventPublisher`/framework-cache 同口径）。**null 分流由消费方**：审计 listener 填系统账号（§5.1）、datascope fail-closed 抛 `DataScopeContextRequiredException`（§5.4）；批处理需全量经 `UserContextHolder.runAsSystem` opt-in（§5.4/§10.1）；web 路径 security 提供真实 `UserContext` 永不 null。
  > 偏离说明：比极简 `UserIdentity(userId, username)` 更厚，因 `datascope` 需要 `deptIdSet`/`dataScope` 才能解析数据范围；若某处只需身份，可另行在 `framework-api` 留极简 `UserIdentity`，`UserContext` 内嵌之。把"当前用户上下文"作为跨切面契约集中在 `framework-api`，避免各模块各自定义取用户接口。
- **`UserSessionPort`**（会话生命周期契约，impl `framework-security`）：`TokenPair login(UserContext)` / `void logout(tokenId)` / `TokenPair refresh(refreshId)` / `void kickUser(userId)` / `LoginUser|Invalid validateToken(tokenId)`。`token_version` 已全删（§4.2/§5.2），原 `currentTokenVersion`/`bumpTokenVersion` 移除；会话操作于 `sys_token`/`sys_refresh_token`（framework-security 自有表）+ `auth:token` 复合缓存 + 反向索引 Redis SET，**不碰 `sys_user`**（唯一回 cherry-system 的桥是 `LoginUserLoadPort`，cache-miss 重建 `UserContext`）。kick 统一入口 `kickUser(userId)` 见 §4.2（不再有 `bumpTokenVersion` 可直调）。
- **`LoginUserLoadPort`**（鉴权主体重建）：`UserContext loadByUserId(userId)`。`auth:token` 复合缓存 miss 时 `framework-security` 的 `TokenService`（`UserSessionPort` impl）经此端口取**`UserContext`**（复用 `CurrentUserProvider` 的 record，仅依赖 common）并补 token 元数据（tokenId/expires，来自已查的 `sys_token`）组成 `LoginUser` 回填 L2(2h)+L1(5~10s)（§4.1）。**读路径不校验版本**（`token_version` 全删）：命中即直返 `LoginUser`、踢人靠删 `auth:token` L2 key（经反向索引枚举，§4.2）、不靠版本比对，**不直接 join `sys_role`/`sys_menu`/`sys_dept` 等业务表**（归 `cherry-system`，ArchUnit 禁 `framework-security` 依赖 `cherry-system`，见 §3.2）。实现落 `cherry-system`（复用 `loadForLogin` 的 join 逻辑），与开放接口端口同范式。**端口返回 `UserContext` 而非 `LoginUser`**（后者是 `framework-security` 认证主体 record、含 token 元数据），故 `framework-api` 仍仅依赖 `common`、不被 `framework-security` 污染。
- **`AppCredentialPort`**（开放接口凭证）：`Optional<AppCredential> lookup(appKey)` 返回 `app_secret`（**可逆加密存储、非哈希不可逆**--HMAC 签名需明文重算，故 at-rest 用 AES-GCM、port 返回时解密明文；存储层，与 §7 传输层加密区分，见 §6.4）/`status`/`rate_qps`/`rate_day`，供 `framework-openapi` 的 `AppAuthFilter` 校验 HMAC 签名 + 取限流配额；`AppCredential` 为纯 Java record（仅依赖 common）。`sys_app` 归 `cherry-system`，由其实现本端口。**明文不缓存**：port 可缓存 `AppCredential` 记录（含密文）省查库，但**明文 `app_secret` 仅签名校验瞬时解密、不入缓存**（否则密钥轮换后旧明文滞留、破坏轮换即时性）。密文带 `key_version`，port 按版本选密钥解密（多版本共存、轮换 runbook 见 §10.2）。
- **`OpenApiAuthPort`**（开放接口授权）：`boolean isAuthorized(appId, apiPath, method, version)` / `Set<String> resolveScopes(appId, apiId)`，供 `OpenApiAuthorizationManager` 查 `sys_app_api` 授权矩阵/scope；实现落 `cherry-system`。
- **`OpenApiRegistryPort`**（开放接口注册）：`void upsertApi(OpenApiDescriptor)`，供 `@OpenApi(version/scope)` 启动扫描入 `sys_api`（见 §5.2）；实现落 `cherry-system`。
  > 与 `UserSessionPort` 同范式：`framework-openapi` 编译期只依赖 `framework-api` 端口 + spring-security 外部类型，不依赖 `cherry-system`，避免与 §3.2 ArchUnit 规则冲突。
- **缓存无端口**：token/captcha/幂等/字典一律走 Spring `CacheManager`（标准抽象），无自定义 `CacheStore`/`IdempotentStore`；幂等用 `Cache.putIfAbsent`，captcha 用命名缓存 + TTL。会话原子性/索引由 DB 承担（见 §4）。
- **`DomainEventPublisher`**：`void publish(Object event)`；`framework-web` 提供 Spring `ApplicationEventPublisher` 适配实现。`framework-log` 经此发 `OperLogEvent`，`cherry-system` `@EventListener` 落库--`framework-log` 不直接依赖 Spring 事件 API。**无 `framework-web` 在场时 fail-fast**：`framework-log` 切面注入本端口，缺适配实现即启动报错（不提供静默 no-op，避免操作日志悄悄丢失）。
- **`TenantProvider`**（多租户隔离，**本版实现**，非 Phase2 预留）：`Object[] currentTenantIds()` -- 返回当前上下文租户 id 数组，供 `framework-core` 的 `FlexTenantFactory`（实现 Flex `TenantFactory`）委托。**契约（优先级）**：(1) **`TenantContextHolder`**（ThreadLocal，定义于 `framework-api`，与 `UserContextHolder` 同范式）设值时优先--供**解析期**取租户（token/app_key/登录用户查询发生在 SecurityContext 建立之前，见下）；(2) `UserContext`/`LoginUser`（经 `CurrentUserProvider`/`SecurityContextHolder`）--普通已认证请求返回 `[userContext.tenantId]`；**超管角色**（`cherry.security.super-admin-role-key`，§6.2）或 `UserContext.systemScope()`（批处理/`runAsSystem`，见 CurrentUserProvider）返回 **`[]` 空数组** -> Flex **不加 `tenant_id` 条件** -> 跨租户见全量（平台运维/批处理有意旁路，与超管数据范围短路同口径 §6.2）；(3) 无上下文且非解析期（web 漏带 security、批处理未 `runAsSystem`）-> 返回 **fail-closed 哨兵 `[TenantConstants.NONE]`**（`common` 常量、非存在租户 id）-> Flex `WHERE tenant_id=?` 匹配零行 -> **不泄露跨租户数据**（与 datascope null UserContext fail-closed 抛 `DataScopeContextRequiredException` 同口径 §5.4，防"无上下文默认见全量"的 over-privilege footgun）。
  > **`TenantContextHolder` 解析期旁路**：token 解析（`TokenAuthFilter` 查 `sys_token` by `token_id`，§6.3）、开放接口凭证解析（`AppAuthFilter` 查 `sys_app` by `app_key`，§6.4）、登录用户查询（`loadForLogin(tenantId,username)`，§6.3）均发生在 SecurityContext 建立前--这三类查询须先 `TenantContextHolder.runCrossTenant()`（空数组、跨租户查 by 全局唯一 key）或 `runAsTenant(loginTenantId)`（登录按表单租户查），解析出 tenant 后让 `LoginUser`/SecurityContext 接管后续请求内查询。
  > **Flex 内置机制**：per-tenant 实体标 `@Column(tenantId=true)`，`FlexTenantFactory`（经 `MyBatisFlexCustomizer`+`TenantManager.setTenantFactory` 注册 bean + 全局 `FlexGlobalConfig.setTenantColumn("tenant_id")`）对所有 BaseMapper select/update/delete **自动追加 `tenant_id=?`**（多 id 则 `IN`、空数组则不追加），insert 时实体 `tenantId` 被 `TenantFactory` 返回值覆写（空数组则保留实体显式值--onboarding 建新租户首条数据时超管空数组须显式置 `tenant_id`，§5.3）。
  > **实现归属**：`framework-security` 提供 `SecurityTenantProvider`（读 `UserContext`/`LoginUser`+超管判定）；`framework-core` 的 `FlexTenantFactory` 依赖 `framework-api` 的 `TenantProvider` 端口（不依赖 `framework-security`，与 `CurrentUserProvider` 同 DIP 范式）；**始终启用**（恒注册，无 `cherry.tenant.enabled` 开关）。`UserContext`/`LoginUser` 增 `tenantId`（Long，登录载入）。

---

## 4. 缓存与会话设计（重点）

**会话以 DB 为事实源，Spring Cache 仅作读加速**--原子性/索引交给 DB（已在栈中），无需自定义 `CacheStore`、无需 Lua、无需双实现。

> **"无 Redis 多实例也正确"的口径校正**（详见 §4.4）：指**会话有效性**正确（合法 token 在任意实例都能认证、重启不丢、DB 共享）；**撤销时效**（登出/踢人/nonce 去重/幂等）的*即时性*依赖共享缓存--单实例或带 Redis 时即时生效，多实例 + Caffeine（进程内）时非发起实例有 ≤ 缓存 TTL 的滞后。故：dev/单实例可用 Caffeine；多实例 prod 想要"撤销立即生效"须引 Redis。Redis 仍为**可选性能/一致性增量**，不引则按 §4.4 口径。

### 4.1 缓存（L1 Caffeine + L2 Redis，单开关 `spring.cache.type` 选部署模式）
`spring.cache.type` 三态选**部署模式**（非单后端）：`caffeine`（缺省，单实例/dev）全 Caffeine；`redis`（多实例/prod）= **L1 Caffeine + L2 Redis 分层**（`auth:token` 走 L1->L2->DB 复合缓存、共享缓存走 Redis、`dict`/`config` 走 Caffeine 本地）；`none` = no-op（仅测试，见下）。复合 `Cache` 仍实现 `org.springframework.cache.Cache`、经 `cacheManager.getCache(...)` 取（无自定义 `CacheStore` 端口，§3.3"缓存无端口"不破）。两种用法：
1. **方法级 `@Cacheable`**：字典/配置读透（dict/config 为**业务缓存**，归 cherry-system：`@Cacheable` + 自贡献 `CacheSpec` 定 TTL，不进 framework-cache 登记表，见下条）。
2. **命令式 `cacheManager.getCache(...)`**：
   - `auth:token::{tokenId}` -- **`redis` 模式：L1 Caffeine(5~10s 影子) + L2 Redis(2h) 复合缓存**；`caffeine` 模式退化单层 Caffeine(2h)。**缓存值是完整 `LoginUser` 主体**（含 roles/dataScope/deptIdSet）；L1->L2 均未命中时经 `LoginUserLoadPort`（§3.3，实现落 `cherry-system`）取 `UserContext` + 补 token 元数据组成 `LoginUser` 回填 L2(2h)+L1(5~10s)（不直接 join 业务表、不依赖 `cherry-system`，§3.3）。**读路径不校验版本**（`token_version` 已全删，§4.2/§5.2）：命中即直返 `LoginUser`，免每请求查库/查版本。**驱逐语义**：evict 删 L2 Redis key（UNLINK）+ 同实例 L1 立即失效；跨实例 L1 至 TTL(5~10s) 自然过期（或可选 pub/sub 即时清，见 §4.2）。
   - **空值缓存（防穿透）**：DB 命中 `revoked=1`/过期/用户不存在 -> 写 **L2 Redis 空标记**(sentinel, TTL 30s) + **L1 Caffeine 空标记**(TTL 5s)，命中即直返"无效"(401)。踢人删 key 后首批 miss 落 DB 写空标记、其后 5~30s 内全实例 Caffeine/Redis 直返无效、DB 零压（"真空值缓存"，契合权限撤销场景）。`caffeine` 模式只写 L1 空标记(5s)。
   - ~~`auth:version:{userId}`~~ -- **已删除**（`token_version` 全删、读路径不校验版本，无需版本缓存，见 §4.2/§5.2）。
   - `auth:captcha` -- 5min，**校验即 `evict`（单次消费，无论成败--失败亦清，防同码暴力枚举；失败需重新 `GET /auth/captcha`）**。
   - `idem:{key}` -- 幂等，**v1 固定 TTL**（framework-cache 注册，默认 1~6h；24h 偏长、高 QPS 场景缓存膨胀，v1 固定、按端点可配留后）；per-call TTL 需 expiry 入值 + 命中校验，v1 不做。
   - `auth:loginfail:{tenantId}:{username}` -- 登录失败计数（username 按租户唯一，须带租户维度，§5.1），TTL=失败窗口（配置 `cherry.security.login-fail-window`，如 15min），超 N 次升级强制 captcha（渐进摩擦，非硬锁，见 §6.3）。
   - `openapi:nonce:{nonce}` -- 开放接口已用 nonce，TTL=时间戳窗口（±5min），防重放（§6.4）。
- 后端选择：framework-cache **独家**提供 `CacheManager`（**排除 Boot `CacheAutoConfiguration`** 使其为唯一 provider、缺席即 fail-fast 见下）：自定义 bean 按 cache 名返回不同 `Cache`：`caffeine` 模式全 `CaffeineCacheManager`；`redis` 模式 = `auth:token` 复合 `Cache`（L1 Caffeine 5~10s + L2 Redis 2h，`get`→L1→L2→DB、`put`→L1+L2、`evict`→删 L2+失效 L1）+ 共享缓存（`auth:captcha`/`idem`/`auth:loginfail`/`openapi:nonce`）走 `RedisCache` + `dict`/`config` 走 `CaffeineCache`（业务 `CacheSpec` 标 `local-only`、即便 `redis` 模式亦本地）；`none` 态自带 no-op manager（关停 `@Cacheable`、命令式读恒 miss→DB），按 `spring.cache.type` 三态激活。**无 `cherry.cache.type`**。**⚠ 绑定补强**：`CacheProperties`（`spring.cache.*` 绑定）本由 Boot `CacheAutoConfiguration` 经 `@EnableConfigurationProperties` 注册，**排除它后该 bean 不再注册**--framework-cache 须自行 `@EnableConfigurationProperties(CacheProperties.class)`（或 `@Value`/`@ConfigurationProperties("spring.cache")` 直读 `spring.cache.type`），否则三态分支失效（P2 验证）。
- `none` 由 framework-cache 的 no-op manager 承接（关停 `@Cacheable`、命令式读恒 miss→DB）；**会话不关停**（`auth:token` 走 DB 兜底，见 4.2）。**但 `none` 会同时关停 4 个 cache-only 存储**（无 DB 兜底，读恒 miss 即功能失效）：`auth:captcha`（验证码恒校验失败）、`idem`（幂等不去重）、`auth:loginfail`（失败计数归零、验证码升级失效->退化为无摩擦，仅余 per-IP 限流）、`openapi:nonce`（重放防护失效）--故 **`none` 仅限测试/调试**，prod 只允许 `caffeine`/`redis`；**prod 守卫**：`profile=prod` 且 `spring.cache.type=none` 启动即拒（captcha/idem/loginfail/nonce 静默失效为安全退化，与 §12.3 默认密码拒启同口径）；启用 `none` 时须同时关闭验证码/幂等/开放接口防重放或接受其失效（限流不随 `none` 关停，见 §10.4）。`simple`/`jcache` 不提供（framework-cache 独家，仅 none/caffeine/redis）。
- **fail-fast**：(a) `spring.cache.type=redis` 但无 `RedisConnectionFactory` -> framework-cache 的 `RedisCacheManager` bean 启动期即失败（无连接工厂可注入）。(b) **framework-cache 缺席须报错（默认硬化，v1 即做）**：若缺席，Boot 会兜底无配置 `CaffeineCacheManager`（5 框架缓存无 TTL、`auth:token` 永驻）--此为**安全/正确性退化**（角色变更后 stale `LoginUser`、内存无界增长），须显式失败而非静默降级。故令 framework-cache 为 `CacheManager` 唯一提供者（**排除 Boot `CacheAutoConfiguration` 的声明放 `cherry-admin` 的 `application.yml`/共享 base 配置，恒活**--放 framework-cache 内则其缺席时排除失效、Boot 兜底 `CaffeineCacheManager` 静默退化、fail-fast 不触发，安全网自指；见 §3.1），缺席即启动报错（与 §3.3 `DomainEventPublisher` 无默认故缺席即报错同口径）；**framework-cache 在场保证**：P3+ 经 `cherry-system` 传递依赖、**P2（无 `cherry-system`）由 `cherry-admin` 直接依赖**（framework-security/openapi 编译期不依赖它，故须显式带入，§3.1）。
- **自定义 CacheManager + 默认 TTL 兜底（不用 `spring.cache.caffeine.spec`）**：`spring.cache.caffeine.spec` 是单一全局 spec，无法表达各缓存不同 TTL；framework-cache 改用**自定义 CacheManager**（按 `spring.cache.type` 三态条件装配:`CaffeineCacheManager` 缺省 / `RedisCacheManager` / none no-op manager，见上"后端选择"），全权管理 TTL（企业级做法，per-cache TTL 更直接）。**per-cache TTL**：Caffeine `registerCustomCache(name, Caffeine.newBuilder().expireAfterWrite(ttl).build())`、Redis `withInitialCacheConfigurations`（每缓存 `entryTtl(ttl)`）；redis 模式按 cache 名装配（见上"后端选择"）：**5 框架缓存**（`auth:token`[复合 L1 Caffeine(expireAfterWrite 5~10s + maximumSize 10000；或 maximumWeight 按 `LoginUser` 序列化大小精细控内存) + L2 Redis 2h]/`auth:captcha`/`idem`/`auth:loginfail`/`openapi:nonce`[Redis]，见上）+ 业务 `CacheSpec` 贡献的 dict/config[Caffeine `local-only`]。**默认 TTL 兜底**（避 Caffeine 未注册缓存永驻陷阱）：自定义 manager 自带默认--Caffeine `setCaffeine(Caffeine.newBuilder().expireAfterWrite(1h).maximumSize(...))`、Redis `cacheDefaults(defaultCacheConfig().entryTtl(1h))`，未注册缓存走默认而非永驻，**免去"所有缓存名必须登记否则启动失败"的重检查**。业务缓存归业务自管：`cherry-system` **依赖 framework-cache** 贡献 `CacheSpec(name, ttl)` bean（v1 即为 dict/config 定 TTL，变更经 refreshCache 主动驱逐、TTL 仅兜底；`CacheSpec` 类型在 framework-cache），framework-cache 收集业务 `CacheSpec` + 注册自身 5 框架缓存，按 cache 名配到对应后端（复合/Redis/Caffeine）--全程不引用 dict/config，**不感知业务**。框架 5 缓存名常量（`AUTH_TOKEN`/`CAPTCHA`/`IDEMPOTENT`/`LOGIN_FAIL`/`NONCE`）在 `common/CacheConstants`，security/openapi 等直接引用、无需依赖 framework-cache。
- 幂等：`Cache.putIfAbsent(idemKey, marker)` 仅做**去重**，命中即拒绝重复请求（409/业务码"重复提交"），**不返回首次结果**（marker 不存响应体）；无 `IdempotentStore` 端口。如需"返回首次结果"须缓存响应体（v1 不做）；**业务失败 evict marker 允许重试、成功保留**（见 §10.3；cache marker 不与 DB txn 原子，commit-then-response-loss 边界不覆盖，DB-txn-coupled marker 留后）。
- **空缓存防御**：`spring.cache.type=none` 时 framework-cache 的 no-op manager 使 `getCache(name)` 恒返回 no-op cache（读恒 miss、写 no-op），**不返回 `null`**（对任意 name 均返回 no-op cache，无 null 路径）；`TokenStore` 等命令式用法对 miss 回落直查 DB（会话不依赖缓存命中）。原"对 `getCache()` 返回 `null` 做 null-check 兜底"取消（与 no-op 契约冲突且为死代码）；调用方按 no-op 契约直接用，不 null-check。

### 4.2 会话（DB 事实源）
- **access token**：`sys_token` 表（`token_id,user_id,refresh_id,expires_at,revoked,...`，**`token_id` 为高熵随机不透明串即 Bearer 值、防枚举**（见 §5.2），**按租户隔离含 `tenant_id`**（§5）），`auth:token` 复合缓存读透（L1->L2->DB，命中免查库、miss 查库回填，§4.1）。重启不丢、多实例无 Redis 也正确（DB 共享，指**会话有效性**；撤销时效见 §4.4）。**token 解析在 SecurityContext 建立前、经 `TenantContextHolder.runCrossTenant()` 旁路**查 `sys_token` by `token_id`（跨租户、解析期 tenant 未知，§3.3/§6.3）；`auth:token` 缓存 key 用全局唯一 `tokenId`、不带租户前缀。
- **refresh token**：`sys_refresh_token` 表（`refresh_id,user_id,used,expires_at,...`，见 §5.2）。
- **踢人（反向索引枚举，无 `token_version`）**：`auth:user_tokens:{userId}` Redis SET（`redis` 模式）为反向索引：登录 SADD / 登出+refresh 轮换 SREM / 踢人 SMEMBERS 枚举。**Set 大小控制 < 50**：refresh 的 SREM(旧 token) 异步非阻塞（见下）、自然过期死条目由定时清理兜底 SREM（§4.2 过期清理），活跃 token 受并发会话上限（§6.3）约束、Set 自然 < 50、SMEMBERS 廉价。**读路径（99.9%）完全不碰此索引**（命中 `auth:token` 即直返、不校验版本），仅管理操作（0.1%）维护。踢人 = (1) `UPDATE sys_token SET revoked=1 WHERE user_id=?` + `UPDATE sys_refresh_token SET used=1 WHERE user_id=?`（DB 事实源、安全网；stolen refresh 后续 CAS `used=0` 失配即拒）+ (2) `SMEMBERS auth:user_tokens:{userId}` 逐个 `UNLINK auth:token:{tokenId}`（删 L2 Redis、L1 Caffeine 同实例失效/跨实例至 5~10s TTL，§4.1）+ (3) 清空索引 SET + (4)（可选）pub/sub `invalidate user {userId}` 令他实例即时清 L1（不做则靠 5~10s TTL 收敛）。**`caffeine` 模式无反向索引**：踢人 (1) 后 `SELECT token_id FROM sys_token WHERE user_id=? LIMIT 1000` **分页循环**（按 `token_id > last` keyset 翻页、每页 1000 逐个清 Caffeine key、直至无行；防用户 token 海量时单次全量 `SELECT` 打爆 DB 内存/JDBC ResultSet；单实例形态、查询廉价但须防 token 膨胀）。**时效口径**：发起实例下一请求即 401；多实例无 Redis 不成立（须 Redis 共享 L2+索引，见 §4.4）。无需 `token_version`、无每请求版本读。
- **refresh 原子轮换（无需 Lua，CAS 退化为 `used=0`）**：事务内 `UPDATE sys_refresh_token SET used=1 WHERE refresh_id=? AND used=0` 行级 CAS（失配=重放/重用/已被踢，按重放处理）+ 旧 `sys_token.revoked=1` + 插新对 + **回填新 `auth:token` 复合缓存**（与 login 同步回填一致）+ **SADD 新 `tokenId` 入 `auth:user_tokens:{userId}` 同步（发新对前完成、保 kick 可枚举新 token）+ 异步 SREM 旧 `tokenId` 出**（旧 token 已 DB revoked、SREM 不阻塞 refresh 响应；kick 早到 UNLINK 命中已删 key 即 no-op、stale Set 条目随后被异步清；维护反向索引、控制 Set 大小 < 50，见上）；受影响行=1 才发新对（**仅本设备旧 access 失效**--须驱逐旧 `auth:token:{oldTokenId}` 缓存，与登出口径对齐：缓存命中不复查 `sys_token.revoked`、靠驱逐使旧 token 立即失效，见 §6.3），=0 说明重放/重用 -> 触发踢人（经 `UserSessionPort.kickUser(userId)` 全踢，见下）。**踢人后 stolen refresh 无法续命**：`UPDATE sys_refresh_token SET used=1 WHERE user_id=?` 令该用户所有旧 refresh `used=1`，stolen refresh 走 CAS `used=0` 失配、affected=0 即拒，“踢人/改密强制重登”真正成立（修 A1，无需 `token_version` 约束）。**时效口径**：发起实例立即失效；多实例须 Redis 共享 L2+索引（见 §4.4）。
- **登出**：`sys_token.revoked=1` + 驱逐 `auth:token` 复合缓存（删 L2 + 失效 L1）+ refresh 标 `used` + SREM `tokenId` 出 `auth:user_tokens:{userId}`。**时效口径**：发起实例立即失效；多实例须 Redis 共享 L2（删 L2 跨实例生效、L1 至 5~10s TTL，见 §4.4）。
- **过期清理**：定时任务清 `sys_token`/`sys_refresh_token` 过期行（或懒删）+ **SREM 其 `tokenId` 出 `auth:user_tokens:{userId}`**（清反向索引死条目、控制 Set < 50，§4.2 踢人）。**多实例须协调**（§4.4 支持多实例 prod）：N 实例各跑一份定时清理 -> N 倍删除 SQL + 行锁竞争；多实例场景下须走分布式锁/leader 选举（Redis 锁或 `ShedLock`），单实例 docker-compose 无碍。
- `TokenStore`/`TokenService` 在 `framework-security`，经 MyBatis（`framework-core`）+ `CacheManager`（`auth:token` 复合缓存）+ `RedisTemplate`（反向索引 SET，`spring-data-redis` optional dep、`@ConditionalOnProperty(spring.cache.type=redis)`+`@ConditionalOnMissingBean`（测试可注入 Mock 覆盖、避真实 bean 与 Mock 冲突/误加载）；`caffeine` 模式无此 bean、kick 走 DB 分页枚举）操作；`token_version` 已全删、无版本读写端口。**`UserSessionPort`（framework-api，impl framework-security）= 会话生命周期契约**：`login(UserContext)->TokenPair` / `logout(tokenId)` / `refresh(refreshId)` / `kickUser(userId)` / `validateToken(tokenId)->LoginUser|null`（原 `currentTokenVersion`/`bumpTokenVersion` 随 `token_version` 全删移除；用户列举 login/logout/kickUser/validateToken 四法、补 `refresh` 因 `/auth/refresh` 端点须之）。**踢人由 `UserSessionPort.kickUser(userId)` 统一编排（唯一 kick 入口）**：内部做 DB revoke（`sys_token`/`sys_refresh_token`，framework-security 自有表）+ 经反向索引枚举删 `auth:token` L2 key + 清索引 + 可选 pub/sub，**不碰 `sys_user`**（`token_version` 已删、framework-security 不再依赖 cherry-system 的 `sys_user`；唯一回 cherry-system 的桥是 `LoginUserLoadPort`，cache-miss 重建 `UserContext`，§3.3）。**所有触发踢人的场景--改密、角色 `data_scope`/`sys_role_dept` 变更、refresh 重放、admin“刷新用户权限”--一律经此入口**（不再有 `bumpTokenVersion` 可直调，消除“忘驱逐 `auth:version`”的 footgun，见 §5.4/§6.3）。**读路径无版本透传**：`validateToken` 命中 `auth:token` 复合缓存即直返 `LoginUser`、不查版本/不查库（§4.1）。

### 4.3 Redis Key 命名空间
统一前缀 `cherry.cache.key-prefix`（默认 `cherry:`，常量在 `common` 的 `CacheConstants`；`framework-cache` 的 RedisCacheManager 与 `framework-core` 的 Bucket4j 各自 `@Value` 独立绑定同一属性--因 core 不依赖 cache，无法共享 `CacheProperties` bean）：
- 自定义 `RedisCacheManager` bean（framework-cache）：`RedisCacheConfiguration.prefixCacheNameWith("cherry:")` -> `cherry:auth:token::{tokenId}` 等；框架 5 缓存 + 业务 `CacheSpec`（dict/config 等）经 `withInitialCacheConfigurations` 各自 `entryTtl(ttl)`；默认 TTL `cacheDefaults(defaultCacheConfig().entryTtl(1h))` 兜底。**反向索引** `cherry:auth:user_tokens:{userId}`（Redis SET，非 Cache、由 framework-security 的 `RedisTemplate` 直管：SADD/SREM/SMEMBERS/UNLINK，§4.2）。前缀统一 `cherry:`。
- Bucket4j（`bucket4j_jdk17-lettuce`+`bucket4j_jdk17-redis-common`，复用 Spring Lettuce）：`cherry:ratelimit:{bucket}`。
- **Bucket4j 后端随 `spring.cache.type` 切换**（避免 cache=redis 但 bucket=local 的错配）：`caffeine`/`none`->framework-core 本地 `LocalBucket`（`bucket4j_jdk17-core`，**仅单实例有效**，多实例有效上限 ≈ N×实例数，见 §4.4）、`redis`->framework-cache `LettuceBasedProxyManager`（`bucket4j_jdk17-lettuce`，`cherry:ratelimit:{bucket}`，跨实例共享计数，复用 Spring Data Redis 的 Lettuce `StatefulRedisConnection`）；`bucket4j_jdk17-lettuce`+`redis-common` 作 framework-cache **optional dep**（保 Redis 可选，§1/§4.1）；按 `spring.cache.type` 条件装配（`@ConditionalOnProperty`+`@ConditionalOnClass`+`@ConditionalOnMissingBean`，测试可注入 Mock 覆盖），不引入独立 `cherry.ratelimit.type` 开关；**redis 模式缺 bucket4j-lettuce 即 fail-fast**（不静默退本地，避限流=N×实例的静默退化，与 §4.1 RedisCacheManager fail-fast 同口径）。
- **Lettuce 连接池（VT 友好阻塞）**：`redis` 模式配 `spring.data.redis.lettuce.pool.enabled=true`（+ `max-active`/`max-idle`/`max-wait`；Boot 3+ 前缀 `spring.data.redis` 非旧 `spring.redis`），令虚拟线程**阻塞借连接**（`GenericObjectPool` 借用走 `ReentrantLock`、VT 廉价 park、不钉载载体）而非 Lettuce 默认单连接异步复用；`RedisCacheManager`(L2)/`RedisTemplate`(反向索引)/Bucket4j `LettuceBasedProxyManager` 共用同一 `LettuceConnectionFactory`、一份池配置全受益，并缓解 VT 下 Lettuce NIO 事件循环 `synchronized` 段钉载载体线程的已知坑。仅 `redis` 模式相关（`caffeine`/`none` 无 Redis 连接）。
- 会话 token 在 DB 表（`sys_token` 事实源）；`auth:token` 走 `cherry:auth:token::{tokenId}` 复合缓存（L2 Redis，`redis` 模式）、反向索引走 `cherry:auth:user_tokens:{userId}`（Redis SET，§4.2）。

> 多个 cherry 应用共一 Redis 时，各设不同 `cherry.cache.key-prefix` 隔离；共库则靠 `sys_app`/租户前缀或分库。Caffeine 单实例下前缀无害。

### 4.4 多实例撤销时效（部署规范：Caffeine 单节点 / Redis 多节点）

**问题**：登出/踢人/nonce 去重/幂等的"即时生效"依赖缓存驱逐；L1 Caffeine 进程内、实例 A 的驱逐不传到实例 B。`redis` 模式 L2 Redis 共享 -> 删 L2 key 跨实例即时、L1 至 TTL(5~10s) 收敛（§4.1）；`caffeine` 模式无 L2、仅单实例形态。会话*有效性*不受影响（DB 共享，合法 token 任意实例可认证、重启不丢）。

**统一收敛 ≤5~10s（消除旧模型 2h 最弱窗口）**：`redis` 模式下 `auth:token` 在 L2 Redis 共享，踢人/登出/refresh 轮换均**删 L2 key**（跨实例即时）+ 各实例 L1 Caffeine 至 TTL(5~10s) 自然过期（或可选 pub/sub 即时清）-> **撤销收敛 ≤5~10s、踢人与 per-token 撤销同一上界**。旧模型（`token_version`+`auth:version`）踢人 ≤60s、per-token 登出 ≤2h（`auth:token` 不驱逐靠版本校验），新模型删 L2 key 统一 ≤5~10s、**消除 2h 窗口**、且无每请求版本读（`token_version`/`auth:version` 全删，§4.1/§4.2）。**空值缓存**：踢人删 key 后首批 miss 落 DB 写空标记（L2 30s/L1 5s），防穿透（§4.1）。

**取舍**：
- **dev / docker-compose 单实例**（§12.3 默认形态）：Caffeine 即可，所有"立即失效"承诺成立。
- **多实例 prod**：撤销即时性须 `redis` 模式（L2 共享 + 反向索引，删 L2 key 跨实例即时、L1 至 5~10s 收敛）。`caffeine` 模式为**单实例形态**（多实例 + 仅 Caffeine 时各实例独立缓存、撤销靠 DB miss 兜底、滞后至本地 TTL ≤2h，非 prod 形态）。
- nonce 去重（§6.4）/幂等（§10.3）/限流（§10.4）同理：跨实例正确性依赖共享缓存，多实例 prod 须 Redis；**限流**本地 Bucket per-IP/per-user 在多实例下每实例独立计数->有效上限 ≈ N×实例数，分布式须 Redis bucket（`bucket4j_jdk17-lettuce`，§4.3）。

**结论**："Redis 可选" = 单实例/dev 可选；多实例 prod 的*撤销即时性*与 *nonce/幂等跨实例正确性*须 Redis。此条入 README/部署规范（缓存后端属部署选择，非架构取舍，不入 ADR）。

---

## 5. 数据库设计（前缀 sys_）

多租户（Flex 内置 `TenantFactory` 自动 `tenant_id` 过滤，`TenantProvider` SPI 见 §3.3）。共享表（`sys_menu`/`sys_dict_type`/`sys_dict_data`/`sys_config`/`sys_api`/`sys_tenant`）无 `tenant_id`、跨租户共用；其余 `sys_*` 按 `tenant_id` 隔离（清单见 §5.1）。

> **`sys_user` 仅后台管理员**：操作后台的运营人员，RBAC/数据权限/登录日志都围绕它。前端业务用户（学生/老师/客户…）属业务层，归业务模块独立表（如 `edu_student`/`edu_teacher`），当前系统层范围不做。将来其鉴权复用 `framework-security` 不透明 token + `TokenStore`，走独立过滤链与 token realm（`userType` 区分），不与 admin 混表--**禁止给 `sys_user` 加 `user_type` 把业务用户塞进来**。

| 表 | 说明 |
|---|---|
| `sys_tenant` | 租户注册表（**全局**：无 `tenant_id`、跨租户共享；id=租户标识，per-tenant 表 `tenant_id` 引用；`status` 启停，登录校验见 §6.3；onboarding 见 §5.3） |
| `sys_user` `sys_dept` `sys_role` | 用户/部门/角色（**按租户隔离**：含 `tenant_id`） |
| `sys_menu` | 统一资源树（**全局共享**：无 `tenant_id`，各租户共用同一菜单/权限定义） |
| `sys_user_password` | 密码历史（按租户隔离；禁用最近 N 个旧哈希，见 §6.3；继承 **`BaseAuditEntity`**（仅 `create_by`/`create_time`，**不带 `deleted` 软删/`version` 乐观锁**--旧密码过期即物理删，软删无意义且撑大历史表）） |
| `sys_user_role` `sys_role_menu` `sys_role_dept` | 关联（**按租户隔离**：`tenant_id` 冗余自 role/user，便于过滤 JOIN） |
| `sys_dict_type` `sys_dict_data` `sys_config` | 字典/配置（**全局共享**：无 `tenant_id`；`sys_config` 仅存业务可调项；密钥/infra/安全开关走 env，边界见 §10.2） |
| `sys_logininfor` `sys_oper_log` | 登录/操作日志（**按租户隔离**） |
| `sys_token` `sys_refresh_token` | 会话事实源：access/refresh token（**按租户隔离**；DB 存，踢人经反向索引枚举删 `auth:token` 缓存、无 `token_version`，见 §4.2；token 解析跨租户旁路见 §3.3/§6.3） |
| `sys_app` `sys_app_api` | 开放接口：应用/授权矩阵（**按租户隔离**；`app_key` **全局唯一**例外，开放接口解析跨租户旁路见 §3.3/§6.4） |
| `sys_api` | 开放接口定义（**全局共享**：无 `tenant_id`，`@OpenApi` 扫描入库、各租户共用） |

### 5.1 BaseEntity 企业版（一次定义终身受益）

所有 `sys_*` 业务表实体继承 `BaseEntity`（在 `framework-core`，因含 MyBatis-Flex 注解不入 `common`），统一：
- 审计字段：`create_by` / `create_time` / `update_by` / `update_time`（Flex `InsertListener`/`UpdateListener` 自动填充，经 `CurrentUserProvider`（§3.3 端口；listener 在 `framework-core`、不依赖 `framework-security`）取当前用户；**无上下文场景填系统账号 id（`SecurityConstants.SYSTEM_USER_ID`，见下）**（`create_by`/`update_by` NOT NULL，不填 null），不报错）。listener 注册：`MyBatisFlexCustomizer` + `FlexGlobalConfig.registerInsertListener/UpdateListener`（全局注册到 `BaseEntity`）。**`create_time`/`update_time` 可用 `@Column(onInsertValue="now()")`（DB 级，直接拼 SQL 不走参数），但 `create_by`/`update_by` 需当前用户 -> 必须走 listener，不能用 `onInsertValue`**。**时间取值口径**见 §10.6（listener 填 UTC `now()`、不裸用 `LocalDateTime.now()`；`onInsertValue="now()"` 走会话 `time_zone` 须 `connectionInitSql` 保 UTC），P0 验见 §14。**`create_by`/`update_by` 类型钉死 `BIGINT NOT NULL`**（存 `user_id`，**无 FK**--审计历史完整性，用户删除后旧记录 `user_id` 仍可查但 join 落空；加 FK 会级联删/SET NULL 破坏 NOT NULL）；系统场景（批处理/Flyway seed/定时任务）填**系统账号 id**（`SecurityConstants.SYSTEM_USER_ID`；V1__init 种子非登录 `__system__` 账号，保留固定 id、无密码哈希、`TokenService.issue` 拒发 token，见 §5.3），**不填 null（NOT NULL）、不用哨兵 `0`**--**不存字符串 `"system"`**（与 BIGINT 列类型冲突）。
- `tenant_id`：租户隔离（**仅 per-tenant 表**，Flex `@Column(tenantId=true)`；`TenantFactory` 自动过滤 select/update/delete、insert 时覆写，见 §3.3）。**共享表**（`sys_menu`/`sys_dict_type`/`sys_dict_data`/`sys_config`/`sys_api`/`sys_tenant`）**无此列**、不被过滤（跨租户共用）。`BaseEntity` 含 `tenant_id`；会话表 `BaseAuditEntity`（`sys_token`/`sys_refresh_token`）与 `sys_user_password` 亦含 `tenant_id`（按租户隔离，token 解析跨租户旁路见 §3.3）。
- `version`：乐观锁（Flex `@Column(version=true)`，属性名已核对 column.md），并发更新冲突时 **返回 affected=0、不自动抛异常**（已核对 `CommonsDialectImpl.forUpdateEntity`+`SqlUtil.toBool`，仅 version 字段为 null 时抛 `ENTITY_VERSION_NULL`）-> 由 service 层检查 `affected==0` 并抛 `OptimisticLockException` -> 全局处理器转 409/业务码。
- `deleted`：逻辑删除（Flex `@Column(isLogicDelete=true)`），统一策略（`0`未删/`1`已删），查询自动过滤；**禁止物理删除业务数据**，除日志表与会话 token 表（`sys_logininfor`/`sys_oper_log`/`sys_token`/`sys_refresh_token`）按期物理清理外（临时数据，见 §4.2）。**唯一约束须复合 `deleted`（多租户下 per-tenant 表再复合 `tenant_id`）**：软删后旧行仍在，单列唯一索引（如 `sys_user.user_name`）会阻止同名重建；业务唯一列一律建 `(col, tenant_id, deleted)` 复合唯一索引（per-tenant 表内唯一，如 `sys_user.(tenant_id,user_name,deleted)`、`sys_role.(tenant_id,role_key,deleted)`）；**`sys_app.app_key` 例外**：开放接口调用方只带 app_key、不带租户，须**全局唯一** `(app_key, deleted)`（非 per-tenant 复合），跨租户解析见 §6.4；共享表（无 `tenant_id`）唯一约束仍 `(col, deleted)`。DDL 在 Flyway 内带 `COMMENT` 说明，见 §5.3。
- 主键：统一 `BIGINT`，`@Id`（Flex，属性已核对 id.md）：雪花用 `@Id(keyType=KeyType.Generator, value="生成器名")` + 注册 `IKeyGenerator`，DB 自增用 `@Id(keyType=KeyType.Auto)`。（**会话表 `sys_token`/`sys_refresh_token` 例外**：lookup key 为高熵随机串而非顺序 bigint，见 §5.2/§4.2，防枚举）

### 5.2 表结构要点

> **`tenant_id` 约定**：所有 per-tenant 表（§5.1 清单：`sys_user`/`sys_dept`/`sys_role`/`sys_user_password`/`sys_user_role`/`sys_role_menu`/`sys_role_dept`/`sys_logininfor`/`sys_oper_log`/`sys_token`/`sys_refresh_token`/`sys_app`/`sys_app_api`）含 `tenant_id BIGINT NOT NULL`（Flex `@Column(tenantId=true)`，`TenantFactory` 自动过滤/insert 覆写，见 §3.3），下表仅列业务字段、`tenant_id` 不再逐表重复；共享表（`sys_menu`/`sys_dict_type`/`sys_dict_data`/`sys_config`/`sys_api`/`sys_tenant`）**无此列**。

**sys_tenant**：`id(租户标识,被 per-tenant 表 tenant_id 引用),tenant_name,status(0正常/1停用,登录校验见 §6.3),contact,domain(可选,subdomain 路由预留),expire_time(可选),create_by...`（全局共享、继承 `BaseEntity`；onboarding 见 §5.3）
**sys_menu**：`id,parent_id,menu_name,order_num,path,component,menu_type(M/C/F),visible,status,perms,icon,is_cache,create_by...`
**sys_role**：`id,role_name,role_key,role_sort,data_scope(1全部2自定义3本部门4本部门及以下5仅本人),menu_check_strictly,dept_check_strictly,status,...`
**sys_app**：`app_id(appKey),app_secret(AES-GCM 可逆加密存储,非哈希-HMAC 需明文重算,密钥经 §10.2 seam,见 §3.3/§6.4),app_secret_key_version(密钥版本,支持轮换/多版本共存,见 §3.3),app_name,status,rate_qps,rate_day,...`
**sys_api**：`id,api_name,path,method,version,scope,category,status,create_by...`（启动时由 `@OpenApi` 注解自动扫描，经 `OpenApiRegistryPort.upsertApi` 入库，端口实现落 cherry-system 见 §3.3；`version` 标 API 版本，便于 /v1、/v2 并存时的按版本授权与废弃管理）
**sys_app_api**：`app_id,api_id`（UI 勾选授权）
**sys_user** `dept_id`(bigint，部门，受数据范围约束见 §5.4；dept 维度受约束列，与 `create_by` 同)（踢人经 Redis 反向索引 `auth:user_tokens:{userId}`、无需 `token_version` 列，见 §4.2）
**sys_token**：`token_id(高熵随机串,≥128bit,即 Bearer 值与缓存/查询 key,非顺序 bigint-防枚举猜中命中缓存),user_id,refresh_id,expires_at,revoked,create_by...`（access token 事实源）
**sys_refresh_token**：`refresh_id,user_id,used,expires_at,create_by...`（refresh 事实源；~~`token_version`~~ 已删，refresh CAS 退化为 `WHERE refresh_id=? AND used=0`、失配即重放/已被踢，见 §4.2；`used` 行级 CAS 单次使用）
> `sys_token`/`sys_refresh_token` 为临时会话数据：用只含审计字段(`create_by`/`create_time`)的轻量基 **`BaseAuditEntity`**（在 `framework-core`、与 `BaseEntity` 并列，仅 `create_by`/`create_time` + 审计 listener 填充，**不带 `@Column(isLogicDelete)` 软删、不带 `@Column(version)`**）（状态由 `revoked`/`used` 表达、过期物理清理，见 §4.2/§5.1）；`token_id`/`refresh_id` **同为高熵随机串（≥128bit，防枚举，用 `SecureRandom`/CSPRNG 生成如 32 字节 base64url≥256bit，勿顺序/时间基 UUID）**；随机串作聚簇 PK 有写碎片代价，**高写量可改 bigint 自增 id 聚簇 + 随机串唯一索引**（会话表读多写少，通常可接受）；可选 `client_ip`/`user_agent` 列供设备/IP 绑定(§6.3)，`(user_id,revoked,create_time)` 索引供并发会话计数与"踢旧"查最旧 token（`expires_at` 同列供过期判定）。
> **会话表所有权**：`sys_token`/`sys_refresh_token` 的 **entity/mapper 归 `framework-security`**（经 `framework-core` 的 MyBatis-Flex），**DDL 归 `cherry-admin` 的 Flyway `V2__session.sql`**（§5.3），~~`sys_user.token_version`~~ 已删（原归 cherry-system 经 `UserSessionPort` 读写），framework-security 现不碰 `sys_user`、经反向索引+自有会话表编排踢人，唯一回 cherry-system 的桥是 `LoginUserLoadPort`（cache-miss 重建 UserContext，见 §3.1/§3.2）。**协同约定**：会话表 entity（framework-security）与 `V2__session.sql` DDL（cherry-admin）跨模块，须同版本协同--字段/类型漂移即运行期映射错；DDL 改动必同步 entity，ArchUnit 不管此跨模块语义，靠 review + 集成测试（§11 mapper CRUD）兜底。

### 5.3 Flyway 迁移约定
- `baseline` 初始化；版本迁移 `V{n}__{desc}.sql`（正向），不可修改**已应用**的迁移（改 schema 走新 `V{n+1}`）；可重复迁移 `R__{desc}.sql` 用于视图/种子。
- **expand-contract 纪律**：加列先可空/带默认（expand）-> 灰度 -> 删旧（contract），分多次迁移，避免停机锁表。
- 索引策略：高频查询字段（`sys_user.user_name`、`sys_logininfor.login_time`、`sys_oper_log.create_time`、外键关联列）建索引，在迁移脚本内带 `COMMENT` 说明用途。
- 种子：**默认租户（`id=1`，"默认租户"，`status=0`）入 `V1__init`**（平台基础租户，单租户部署 `tenant_id` 恒为 1）；**admin 账号（`admin/admin123` BCrypt，`tenant_id=1`）入 `V1__init` 一次性插入**（不进 R__，避免可重复迁移 upsert 覆盖改密后的密码，与 §12.3 prod 强改密自洽；**登录带 tenant 参数**，`sys_user.user_name` 唯一约束为 `(tenant_id,user_name,deleted)` 见 §5.1）；**`__system__` 非登录账号（`tenant_id=1`）入 `V1__init`**（保留固定 id = `SecurityConstants.SYSTEM_USER_ID`、无密码哈希、`TokenService.issue` 拒发 token，作系统审计 `create_by` 来源，见 §5.1；系统账号经 `runAsSystem` 跨租户、其 `tenant_id` 仅为 NOT NULL 占位见 §3.3；取值 P1 定：建议非 `0` 正整数以避 MySQL `AUTO_INCREMENT` 视显式 `0` 为生成新 id，snowflake 无此限）；**默认菜单树 + 超管角色（`tenant_id=1`、`role_key=admin`）+ 字典入 `R__seed_*.sql` 可重复迁移**（菜单/字典全局共享无 `tenant_id`、超管角色按租户 seed；idempotent `INSERT ... ON DUPLICATE KEY UPDATE`，便于演进 re-sync；约定：勿手工编辑 seed 行，自定义数据用新 id）；DDL（含 `sys_tenant` + per-tenant 表 `tenant_id` 列）入 `V1__init`；密码种子不得明文。**新租户 onboarding**（`/system/tenant` 创建，§8）：事务内建 `sys_tenant` 行 + 该租户初始 admin 用户 + 默认超管角色 + `role_menu`（分配全局菜单树）；超管跨租户建租户时 `TenantFactory` 返回空数组、`tenant_id` 不会被自动填，**onboarding service 须显式置 `tenant_id`**（§3.3）。
- 会话表迁移：`sys_token`/`sys_refresh_token` 随 P2 落 `V2__session.sql`（P1 `V1__init` 不含，避免 P1 阶段空表干扰；`sys_user.token_version` 已删、不迁移）。

### 5.4 数据范围策略（Flex IDialect `forSelectByQuery`，读+查后改，admin 可配）
数据权限走 **MyBatis-Flex 内置数据权限机制**（自定义 `IDialect`），**非**自造 AOP/ThreadLocal/Interceptor、**非** `${}` 字符串拼接。策略值由 admin 经**角色管理页**配置（`sys_role.data_scope` + `sys_role_dept`），登录时载入 `UserContext`、会话内不实时刷新（见 §6.3）。

> **命名说明**（已核实官方 data-permission 文档）：「方式1」＝选定重写 `forSelectByQuery`（SELECT 专用单方法，正好契合读+查后改）；「方式3」＝重写 `prepareAuth` 三重载（select/update/delete + raw SQL 字符串），**降为升级路径**（方式1 漏 select 路径 / 需覆盖 raw SQL 时，往同一 dialect 类加 `prepareAuth` 重载即可，平滑扩展非重做）；方式2 `DataPermissionProcessor` Flex 不存在。「读+查后改」＝select 走 dialect 注入、update/delete **不注入**而由前置 scoped select 把关（越权 null->404），否决原「B 方案读+写注入」（写侧 affected=0 静默跳过 footgun + 依赖 prepareAuth 写侧覆盖，两处承重风险一并消除）。

> **与多租户叠加**：tenant 隔离（Flex `TenantFactory`，全局自动 `tenant_id=?`）与数据范围（`DataScopeDialect` `forSelectByQuery`，`dept_id IN(...)`）**正交叠加**于同一 WHERE：`WHERE tenant_id=? AND deleted=0 AND dept_id IN(...)`；二者各 hook 不互覆盖（P0 实跑确认见 §14、集成测试见 §11）。**fail-closed 双重**：无 `UserContext` -> `DataScopeResolver` 抛 `DataScopeContextRequiredException`；无 tenant 上下文且非解析期 -> `TenantProvider` 返回 fail-closed 哨兵（§3.3）；防越权 + 防跨租户泄露。超管/`runAsSystem` 同时旁路二者（tenant 空数组 + datascope 短路，§6.2）。

- **引擎（方式1 `forSelectByQuery`，SELECT-only）**：`DataScopeDialect extends CommonsDialectImpl`，重写 `forSelectByQuery(QueryWrapper)`（单方法），经 `MyBatisFlexCustomizer` + `DialectFactory.registerDialect(DbType.MYSQL, ...)` 全局注册。**仅对 select 生效**：经 `CPI.getQueryTables(qw)` 取涉及表，剔除 `DataScopeTables.EXCLUDED` 排除常量后对其余表注入 `dept_id IN (...)`，排除表原样放行（`sys_menu`/`sys_dict_data`/`sys_config`/`sys_token` 等系统表在其中显式列出）。update/delete 不经此钩子（见“写侧：查后改”）。
- **null UserContext fail-closed**：`DataScopeResolver` 取 `CurrentUserProvider.current()`，**null 即抛 `DataScopeContextRequiredException`**（不退化为见全量，消除 over-privilege footgun，见 §3.3）；批处理需全量时显式 opt-in 置非 null `UserContext`（`UserContext.systemScope()` 工厂返回 `dataScope=ALL` 的上下文，复用下行”1 全部->无条件”短路；经 `UserContextHolder.runAsSystem(()->...)` ThreadLocal 推送，由 provider 先查 `UserContextHolder` 消费，§3.3 契约）。审计 listener 对 null 填**系统账号 id**（`SecurityConstants.SYSTEM_USER_ID`，NOT NULL 要求值、不填 null，见 §5.1）审计字段（不报错）--fail-closed 仅作用于 datascope，与审计解耦。
- **排除表清单（哪些表排除数据范围 = 代码常量，非配置）**：`framework-datascope` 内 `DataScopeTables` 持 `static final Set<String> EXCLUDED`（dept 无关系统表＝**§5 系统表除 `sys_user`（有 `dept_id` 受约束）外全部**，否则 fail-closed 报"无 dept_id 列"：`sys_dept`/`sys_role`/`sys_menu`/`sys_user_password`/`sys_user_role`/`sys_role_menu`/`sys_role_dept`/`sys_dict_type`/`sys_dict_data`/`sys_config`/`sys_logininfor`/`sys_oper_log`/`sys_token`/`sys_refresh_token`/`sys_app`/`sys_api`/`sys_app_api`）+ `static final String SCOPE_COLUMN="dept_id"`（dept 维度统一列；受约束业务表均含 `dept_id` + `create_by`(BaseEntity)；偏离者后续可扩 `Map<String,String>` 覆盖）。**dept 策略(2/3/4)注 `dept_id IN (...)`；仅本人(5)非 dept 维度,改注 `create_by = userId`**（见下"条件注入"）。**安全考量**：数据范围是安全控制，哪些表有 dept 维度绑定 schema（实体是否含 dept 列），故代码常量声明而非 admin 运行时切换，避免误配泄露。**fail-closed 优于包含式白名单**：新业务表默认受约束（漏配则查询期报“无 dept_id 列”、开发期早暴露、集成测试兜底见 §11），而非漏标注解即静默泄露。
- **策略值（admin 页面配置）**：`sys_role.data_scope`（1全部/2自定义/3本部门/4本部门及以下/5仅本人）+ `sys_role_dept`（自定义部门集，data_scope=2 用），admin 经角色管理页（§8 role `dataScope` 子操作）配置；登录时由 `cherry-system` 的 `loadForLogin` 载入 `UserContext.dataScope`/`deptIdSet`，`DataScopeResolver` 纯逻辑消费、**不查库**（`framework-datascope` 不依赖 `cherry-system`，与原设计同口径）。
- **条件注入（结构化，非 `${}`，SELECT 路径）**：`DataScopeResolver` 依 `UserContext`（经 `CurrentUserProvider` 取）+ 策略算出 deptId 集合（**仅本人 data_scope=5 例外**:无 deptId 集合,改取 `UserContext.userId`、注 `create_by = userId`,见“维度与策略”）；以 `qw.and(...)` 结构化追加 `AND {alias}.dept_id IN (...)`、**deptId 经参数化 `?` 绑定**（首选，与被否决的自造 `${dataScope}` 占位式本质不同）。JOIN 表别名经 QueryWrapper 别名解析；复杂 JOIN/子查询/UNION 自动注入不便时退到“写侧：查后改”的 bulk 业务代码分支。
- **写侧：查后改（不注入）**：update/delete **不经 dialect 注入**，由前置 scoped select 把关。**单实体 CRUD**：service 先 `selectOneByQuery(QueryWrapper)`（经 `forSelectByQuery` 受约束）载入实体，越权/不存在 -> null -> **404**，再 update/delete（WHERE 仅 `id`；并发由 `version` 乐观锁管，`affected=0`->`OptimisticLockException`->409，见 §5.1）。**查后改 load 纪律**：一律 `selectOneByQuery(QueryWrapper)` 形式（不走 `selectById` 捷径），保证经 `forSelectByQuery`（顺带消掉“selectById 是否经 forSelectByQuery”的不确定）。**bulk/特殊数据范围**：批量 update/delete、跨域、非 dept 维度规则走**业务代码**--service 手调 `DataScopeResolver.resolveDeptIds()` 取 deptId 集合传专用 mapper 方法（`#{deptIds}` 参数化）显式控制，**不经 dialect**（“特殊需求写业务代码，不通过 orm”）。insert 无 WHERE 不注入、`dept_id` 由 service 按“当前用户部门”显式置、越权 insert 由 service 校验或超管放行。
- **raw `@Select` 覆盖**：`forSelectByQuery` 只处理 QueryWrapper，**不覆盖 raw `@Select`**（raw SQL 无 QueryWrapper）。受约束表的读必须走 QueryWrapper/mapper 方法经 dialect；**ArchUnit 禁受约束表 mapper 写 raw `@Select`**（强制经 `forSelectByQuery`）。**ArchUnit 规则可执行性**：ArchUnit 不天然具备 mapper->表 映射知识，"受约束表"难精确判定，P4 落地时降级为可执行形态之一：①按 mapper 包名/类名约定禁 `@Select`（受约束表 mapper 集中于约定包）；或②全 mapper 禁 `@Select`（最严，复杂查询走 `DataScopeResolver.resolveDeptIds()` + 参数化 mapper 方法显式控制，见“写侧：查后改”）。P4 验证后回填实际规则。若 P0 验出方式1 漏某 select 路径或确需覆盖 raw SQL，升级方式3 `prepareAuth` 的 SQL-string 重载（见“命名说明”），或补只读 Interceptor 兜底。
- **维度与策略**：部门（内置 `DeptStrategy`，覆盖 5 种 data_scope：1 全部->无条件短路、2/3/4->`dept_id IN (...)`、**5 仅本人->`create_by = userId`**(非 dept 维度,create_by 在 BaseEntity)）；`DataScopeStrategy` 接口可插拔，业务维度（课程、购买等）Phase2 扩展。**短路（不加 dept 条件）有两条来源**：`data_scope=1` 与超管角色（二者层级区别见 §6.2），`DataScopeResolver` 对二者均短路--合法跨域读的唯一默认通道（写侧跨域走“写侧：查后改”的 bulk 业务代码分支）；多角色取最宽。
- **模块归属**：`DataScopeDialect`/`DataScopeResolver`/`DataScopeStrategy`/`DataScopeTables`（排除常量 + `SCOPE_COLUMN`）在 `framework-datascope`（依赖 `framework-api`+`framework-core`[mybatis-flex 类型]）；**无自造 ThreadLocal 改 SQL**（旧占位式三件套移除）；上下文经 `CurrentUserProvider` 取（web 走 `SecurityContextHolder`、批处理走 `UserContextHolder` ThreadLocal 推送，均上下文传递非 SQL 改写）；dialect 不依赖 `framework-security`/`cherry-system`。
- **缓存**：排除常量为 `static final`（编译期固定、无启动扫描）；策略值在 `UserContext`（会话级，登录载入）；`sys_role.data_scope`/`sys_role_dept` 变更经“刷新用户权限”操作**调 `UserSessionPort.kickUser(userId)`**（§4.2 唯一 kick 入口）强制重登生效（与 §6.3 同口径，会话内不实时刷新）。

---

## 6. 权限模型（v1: RBAC + 部门数据范围；ABAC 留待 Phase2）

> 鉴权走原生 Spring Security 7：`@PreAuthorize` + `PermissionService`(`@pms`，RBAC 功能权限) + Flex 内置 `IDialect` 数据权限（framework-datascope 的 `DataScopeDialect`，按 `DataScopeTables.EXCLUDED` 排除常量剔除后对 **select** 逐表加条件、QueryWrapper 结构化注入、非全局盲改；update/delete 经查后改前置 select 把关；策略值 admin 经角色页配置、登录载入，见 §5.4）。不引入 jcasbin，**不实现完整 ABAC**--用户属性/时间/地域/业务属性留待 Phase2(见 §6.5)。

### 6.1 双 SecurityFilterChain（分属两模块，无环，见 §3）
```
链1 /openapi/**    [framework-openapi] AppAuthFilter(API Key+HMAC+nonce，经 AppCredentialPort 取 sys_app 凭证/限流配额) -> OpenApiAuthorizationManager(经 OpenApiAuthPort 查 sys_app_api/scope) -> 限流
链2 /auth/** /system/** /monitor/**  [framework-security] TokenAuthFilter(不透明 token) -> @PreAuthorize(@pms,RBAC)；数据范围由 Flex IDialect 在查询层自动注入(非过滤链环节,见 §5.4)
```
> 链2 内 `/auth/login`、`/auth/captcha`、**`/auth/refresh`** permitAll（公开）；**`/auth/refresh` 经 refresh_id cookie + DB CAS 鉴权、不依赖 access Bearer**（access 过期/失效正是触发 refresh 的前提，若列为 authenticated 则过期 access 被 TokenAuthFilter 401 拦在端点之外、§9 "401->refresh" 恢复链断裂，见 §6.3；与 `/auth/login` 同列--均公开敏感端点、per-IP 限流见 §6.3）；其余 authenticated。**未匹配路径 deny-by-default**：`/actuator/**`、`/v3/api-docs`、`/swagger-ui`、`/error`、静态资源不落入业务链--actuator 走独立 management port 或鉴权+内网、springdoc dev 开/prod 关（§10.1）、`/error` permitAll；默认无匹配即拒。**须显式 catch-all 链**：两条业务链的 `RequestMatcher` 仅覆盖 `/openapi/**` 与 `/auth/**,/system/**,/monitor/**`，对其余路径（含 `/error`、actuator、静态资源）须注册一条 **优先级最低（`@Order` 值最大、最后匹配，如 `@Order(Ordered.LOWEST_PRECEDENCE)`）、匹配 `/**` 的兜底 `SecurityFilterChain`**（**归 `framework-security`**、与内网链同模块装配，deny-by-default，仅 `/error`/actuator/静态资源按上述 permitAll/独立端口放行），否则 Spring Security 对无链匹配请求行为不确定、`/error` 渲染易与 deny 互相打架；P2 验证 catch-all 命中与 `/error` permitAll 不串链（并入 §11 双链共存测试）。

### 6.2 内网鉴权
- **功能级**：`@PreAuthorize("@pms.hasPermission('system:user:delete')")`（RBAC 权限串）；`@pms` 另提供 `hasAnyPermission/hasRole/hasAnyRole`。点操作(按 id 改/删/查)现 v1 = 功能权限 **+** dept 数据范围（scoped select：越权 `selectOneByQuery` 返回 null->404、update/delete 经查后改前置 select 把关,见 §5.4）,**缺资源归属校验**(Phase2,见 §6.5)。
- **数据级**：Flex `IDialect` `forSelectByQuery` 引擎自动按 `DataScopeTables.EXCLUDED` 排除常量（剔除 dept 无关表）+ `UserContext` 策略对其余表 **select 注入 `dept_id` WHERE**（读+查后改，见 §5.4）；QueryWrapper 列表/分页/`selectOneByQuery`（查后改 load）自动覆盖、raw `@Select` 不覆盖（ArchUnit 禁，见 §5.4）；列表查询按部门/本人过滤(含"仅本人"=`create_by = userId`,非 dept 维度,见 §5.4)。
- 多角色取最宽；**超管直通（短路，不参与取宽逻辑）**：超管 = `role_key` 命中超管键（配置项 `cherry.security.super-admin-role-key`，默认 `admin`，对应 `sys_role.role_key`）的角色，功能权限 + 数据范围双直通。**与 `data_scope=1`（全部数据）区分**：`data_scope=1` 是数据范围**策略级**短路（仅数据全可见、功能权限仍受 RBAC `@pms`），任意角色可配；超管短路是**角色级**判定（全功能 + 全数据）。二者"不加 dept 条件"结果相同但层级不同，`DataScopeResolver` 对超管角色与 `data_scope=1` 均短路（见 §5.4）。**超管同时跨租户**：`TenantProvider` 对超管返回空数组、Flex 不加 `tenant_id` 条件（见全量租户数据，§3.3），与数据范围短路同判（超管=全功能+全数据+跨租户）。

### 6.3 认证流程（不透明 Token）+ 安全加固
- 登录由 `cherry-system` 编排（`AuthController` 内聚于此，见 P3）：校验码 -> **取 tenant（登录表单 `tenantId`/`tenantCode`，校验 `sys_tenant.status` 启用、禁用则拒登）+ `TenantContextHolder.runAsTenant(tenantId)` 旁路（解析期，§3.3）** -> `SysUserService.loadForLogin(tenantId, username)` 构造 **`UserContext`**（含 `tenantId`/角色/数据范围/自定义部门集 sys_role_dept）+ BCrypt 校验 -> `framework-security` 的 `TokenService.issue` 生成 access（2h）+ refresh（7d），**组装 `LoginUser`**（`UserContext` + token 元数据，与 §3.3 miss 重建同一路径）后**落库 `sys_token`/`sys_refresh_token`**（无 `token_version`）+ 回填 `auth:token` 复合缓存（L2+L1，§4.1）+ SADD `auth:user_tokens:{userId}`（维护反向索引，§4.2）；写登录日志。scope 登录时一次性载入，`DataScopeResolver` 纯逻辑消费、不查库（`framework-datascope` 不依赖 `cherry-system`）。
- 请求 -> `TokenAuthFilter` 取 Bearer -> 查 `auth:token` 复合缓存（L1->L2->DB，命中即得 `LoginUser`；miss **`TenantContextHolder.runCrossTenant()` 旁路后**查 `sys_token`（by `token_id`、跨租户、解析期 tenant 未知，§3.3）校验 + 经 `LoginUserLoadPort`（§3.3）取 `UserContext` 补 token 元数据重建 `LoginUser` 回填，见 §4.1）-> 未过期 -> 构造 `Authentication` 注入上下文（**不校验版本**、命中即放行）；未命中/过期/`revoked=1`（空值缓存）-> 401。
- 刷新 -> 行级 CAS（事务内 `UPDATE sys_refresh_token SET used=1 WHERE refresh_id=? AND used=0`、失配=重放/已被踢）命中才发新对、未命中触发踢人；轮换原子、防并发重放、无需 Lua；踢人 `UPDATE sys_refresh_token SET used=1 WHERE user_id=?` 令 stolen refresh 后续 CAS 失配、“强制重登”成立（修 A1，机制见 §4.2）。
- 登出 -> `sys_token.revoked=1` + 删 `auth:token` 复合缓存 + SREM 反向索引，发起实例立即失效；**无需黑名单**。踢人经 `UserSessionPort.kickUser(userId)`（§4.2 唯一 kick 入口），发起实例该用户所有旧 token 下一请求 401（经反向索引枚举删 key）；多实例须 Redis 共享 L2+索引（见 §4.4）。
- **refresh_id cookie 生命周期（不入体，见 §9）**：login `Set-Cookie` / refresh 轮换 `Set-Cookie` 覆写 / logout `Clear`（`Max-Age=0`），均 `httpOnly+Secure+SameSite`；refresh_id **仅经 cookie、不入响应体**（防 XSS 窃取），access token 入响应体供前端内存（Pinia）存储。

**安全加固（P2 落地）**：
- **密码策略**：强度校验（长度/复杂度）、密码历史（禁用最近 N 个，存 `sys_user_password` 表，见 §5）、过期提醒、**登录密码失败 N 次升级强制 captcha（渐进摩擦，非硬锁，避 DoS；计数仅计密码失败，验证码失败不计数、仅消费验证码，验证码暴力枚举由 per-IP 限流 + 单次消费有界）**（计数存 `auth:loginfail:{tenantId}:{username}` 命名缓存--username 现按租户唯一（§5.1）须带租户维度，TTL=失败窗口 `cherry.security.login-fail-window`，由 framework-cache 注册见 §4.1）：超阈值 N 后该 username 后续登录**强制带 captcha**（全局 captcha 关时亦然），**不硬锁账号**--受害者解 captcha 即可登录（消除"知用户名即反复失败登录锁定之"的 DoS）；攻击者每步撞 captcha + §10.4 per-IP 限流。**计数对全部 username 一致**（不判存在--"仅对存在用户计数"会经 captcha 触发泄露用户存在性，故否决；缓存膨胀由 TTL+per-IP 限流有界）；登录错误统一泛化（"用户名或密码错误"/"需验证码"，不泄露存在性）；**成功登录即清计数**。改密强制重登经 `UserSessionPort.kickUser(userId)`（§4.2 唯一 kick 入口；硬锁已去，无“解锁”操作，monitor 仅 `reset-fail` 清计数解 captcha 升级，见 §8）。**已知限制（残余）**：受害者被触发后需解 captcha（自愈于窗口 TTL/成功登录，非硬锁可解）；captcha 解析攻击者被减速非阻断（可接受）；**等保"限制非法登录次数"由 captcha 升级满足**（硬锁为非目标--DoS 代价；如审计硬性要求硬锁，作 `cherry.security.login-fail-mode` 升级项，v1 不做）。
- **会话治理**：并发会话上限（超限踢旧/拒新）；**“踢旧”是 per-token**（对最旧那条 `sys_token` 做 `revoked=1` + 删 `auth:token` + SREM 反向索引，仅失效那一条），**全设备踢用 `kickUser(userId)`**（per-token 踢旧 vs 全踢粒度区分）；token 可选绑定设备指纹/IP 段，异地登录告警（登录日志记 IP/UA）。
- **登录/刷新端点限流**：`/auth/login`、`/auth/captcha`、**`/auth/refresh`** 加 Bucket4j **per-IP 限流**（过滤器归 `framework-security`、用 `framework-core` 的 `RateLimiter`；防单 IP 撞库（试多账号），与 §6.3 username 粒度验证码升级互补（per-username 计数聚拢对单账号的分布式尝试），见 §10.4）。**`/auth/refresh` 须限流**：refresh CAS 未命中即经 `UserSessionPort.kickUser(userId)` 全踢（§4.2 唯一 kick 入口），攻击者拿到一个 `refresh_id`（cookie 泄漏/设备失窃）即可**反复重放 refresh 端点强制受害者全设备反复下线**（DoS）--前端单飞只防合法并发、挡不住攻击者独立重放；per-IP 限流削峰，并见下"分级处置"。
- **已知限制（写明）**：scope 登录时一次性载入 -> **会话内角色/数据范围变更不实时生效**，需重登或被踢（管理端"刷新用户权限"操作调 `UserSessionPort.kickUser(userId)`（§4.2 唯一 kick 入口）强制该用户**全部会话失效、须重登**（refresh CAS `used=0` 被 kick 的 `used=1` 失配、无法静默恢复，"强制重登"成立；代价是全设备下线、重于按 token 选择性驱逐，经反向索引枚举删 key，见 §4.2/§5.2））；正常刷新只失效**本设备**的旧 access（同事务 `revoked=1`）；**重放/重用**（refresh CAS 未命中）才经 `UserSessionPort.kickUser(userId)` 全踢（含其它设备，§4.2 唯一 kick 入口），安全优先。**全踢以前端 refresh 单飞为前提**：CAS 未命中即判重放，仅当前端保证不并发发同一 `refresh_id`（单标签单飞 + 多标签经 `storage` 事件/BroadcastChannel 协调，或记为已知限制，见 §9）时成立；否则合法并发误触全踢。**重放->全踢的 DoS 副作用（攻击者反复重放强制受害者全设备下线）分级处置**：`/auth/refresh` per-IP 限流削峰（见上）；v1 仍"首次重放即全踢"（安全优先），后续可演进"首次重放只 per-token revoke 那一条、累积异常才 bump 全踢"以降低单点重放的爆炸半径（v1 不做、留后）。

### 6.4 开放接口
默认 API Key+HMAC 签名+**时间戳 + nonce 防重放**：
- 签名串 = `method\npath\ntimestamp\nnonce\nbodyHash`（`method` 大写；`path` 为不含 query string 的 URL 路径，**GET 等带参请求的 query 须另行纳入签名**：参数按名排序拼 `k1=v1&k2=v2` 追加到签名串末尾，防参数篡改；`bodyHash` = body 的 SHA-256 十六进制小写，空 body 取空串的 SHA-256；HMAC 算法 HMAC-SHA256、输出 hex），HMAC key = app_secret（**明文**，由 `AppCredentialPort` 返回经解密值（瞬时解密、不缓存，见 §3.3）；存储为可逆加密非哈希，见 §3.3）；后端校验签名 + 时间戳窗口（±5min）+ **nonce 去重**（`openapi:nonce:{nonce}` 命名缓存存已用 nonce，TTL=窗口，由 framework-cache 注册见 §4.1，防窗口内重放）。**跨实例正确性依赖共享缓存**：多实例 prod 须 Redis，否则 nonce 去重在非处理实例失效（见 §4.4）。app 凭证/限流配额经 `AppCredentialPort`、授权矩阵经 `OpenApiAuthPort`（实现落 cherry-system，见 §3.3），`framework-openapi` 不直接查 cherry-system 表。**app_key 跨租户解析**：`AppAuthFilter` 取 app_key -> **`TenantContextHolder.runCrossTenant()` 旁路**查 `sys_app` by `app_key`（全局唯一，§5.1）-> 取 app 的 `tenant_id` -> 后续开放接口查询经 `TenantProvider` 按 app 租户过滤（解析期旁路见 §3.3，与 token 解析同范式）。
- OAuth2 client_credentials（Spring Authorization Server）作升级项。接口注册由 `@OpenApi(version="v1", scope="user.read", category=...)` 注解启动扫描入 `sys_api`(含 version)；授权矩阵 `sys_app_api` 可按版本粒度授权（app 授权特定 version 的 api 经 `api_id` 区分：每个 `(path,version)` 在 `sys_api` 是独立行、不同 `api_id`，`sys_app_api(app_id,api_id)` 即授权"特定 version 的 api"，`sys_app_api` 本身无 version 列，见 §5.2）。

### 6.5 权限演进（Phase2，不在当前 P0~P8）
v1 只做 RBAC + 部门数据权限（Flex `IDialect` 引擎），不造 ABAC 引擎，避免脚手架陷在"造权限框架"里。将来确有需要再增量叠加 ABAC 维度，扩展点已留：
- **用户属性/时间/地域/业务属性**：引入 `@abac` 注解 + `AbacPolicy` SPI，组合多维度策略（在 `@PreAuthorize` 之外）。
- **资源归属点操作**：补归属校验（现 v1 点操作 = 功能权限 + dept 数据范围（scoped select + 查后改,见 §5.4）,缺资源归属校验；列表"仅本人"=`create_by = userId`(creator 维度,非 dept),为归属的粗粒度代理,真归属校验留 Phase2）。
- `DataScopeStrategy` 接口加业务维度（课程、购买等，见 §5）。
- 现有 `PermissionService`/数据权限（`IDialect`+`DataScopeTables`排除常量+`DataScopeStrategy`）契约不破坏，Phase2 纯增量叠加。

---

## 7. 业务报文加密（可选，配置开关，**延期至 P8 后**）

> **延期至 P8 后，不进 P0~P8 主线**：HTTPS 已覆盖传输加密与防窃听，应用层报文加密仅金融/政务/强监管等场景需要--99% 后台系统无需。设计保留备用，按需启用。

应用层报文加密，HTTPS 之上的纵深防御 / 无 HTTPS 兜底。默认关闭，配置开启，关闭时零开销透传。

- **开关与范围**：`cherry.crypto.enabled`（master 开关，缺省 `false`）+ `cherry.crypto.paths`（路径匹配，缺省 `/auth/login,/system/**`）；命中路径的请求/响应体加密，未命中与 `/openapi/**`（已走 HMAC）、`/auth/captcha`（图片）不加密。
- **算法**：AES-GCM 加密报文体（带完整性校验）；RSA-OAEP 包裹每次请求的随机 AES 密钥--前端生成 AES key+iv，用后端 RSA 公钥加密 key，body 用 AES 加密；后端 RSA 私钥解出 AES key 再解 body。避免静态共享密钥泄露。
  - `cherry.crypto.mode=rsa`（默认，动态密钥）/ `=shared`（固定配置密钥，开发调试用，勿用于生产）。
- **实现**：`cherry-framework-web/crypto/`，用 `RequestBodyAdvice`/`ResponseBodyAdvice`（与 Jackson 解耦）；`@AutoConfiguration @ConditionalOnProperty(cherry.crypto.enabled)`，关闭即不装配。JDK 内置 `javax.crypto`，无额外依赖。
- **密钥**：RSA 公私钥对 `cherry.crypto.rsa-public-key`/`rsa-private-key`，私钥外部化、不进代码库（§10.2）；前端内嵌公钥。
- **前端**：开启时 axios 请求拦截器随机 AES key/iv -> 加密 body -> `X-Crypto-Key`=RSA 包裹的 AES 密钥、`X-Crypto-Iv`=iv（GCM nonce 非密，明文）；响应拦截器先解密再按 `Result<T>`/ProblemDetail 解析。
- 与错误体一致：解密后仍是 `Result<T>`（成功）/ `ProblemDetail`（业务异常），加密层在序列化之下；**安全过滤链层 401/403 不经 Advice，返回明文 ProblemDetail**，前端在加密路径上解密失败即按鉴权错误处理。

---

## 8. API 清单（RESTful）

**鉴权**：`POST /auth/login|logout|refresh`（**`/auth/login` 带 `tenantId`/`tenantCode` 参数**，校验 `sys_tenant.status`，§6.3）`GET /auth/captcha|userInfo|getRouters`
**system**：user/role/menu/dept/dict/config 各 CRUD + 子操作（resetPwd/changeStatus/dataScope/treeselect/authRole/refreshCache/import/export 等）+ **`/system/tenant` CRUD + onboarding**（建租户+初始 admin+默认角色+分配菜单，§5.3；超管跨租户可见，§6.2）
**monitor**：`/monitor/operlog` `/monitor/logininfor`（list/delete/clean/reset-fail）
**开放接口**：`/openapi/v1/**`（按授权矩阵）

**企业级约定（P2/P5 落地）**：
- **响应形态边界**：错误响应**统一走 `ProblemDetail`（RFC 9457，含 `BusinessException`->4xx/5xx）**，`Result<T>` 仅成功 200 携带 `data`；客户端按二分形态处理（错误不进 `Result` 包装，避免双形态混用）。`ResultCode` 作业务码置 `ProblemDetail.type`（URI）或自定义扩展属性。**`ResultCode -> HTTP status` 映射约定**：`ErrorCode`/`BusinessException` 携带显式 HTTP 状态码（认证 401、鉴权 403、资源不存在 404、参数校验 400、乐观锁冲突 409、业务规则违反 422、其余 5xx 500）；`GlobalExceptionHandler`（framework-web）按码映射，未显式声明的业务码默认 400/422、系统异常默认 500，映射表集中维护、可测（§11）。**void 返回（DELETE/void 操作）-> 200 + `Result<Void>`（`data=null`），不用 204 No Content**（204 空体为第三形态，破坏"成功-Result / 错误-ProblemDetail"二分模型；`Result<Void>` 保统一、可携成功业务码）。
- **校验错误**：Bean Validation（`@Valid`）失败 -> 400 ProblemDetail，字段级违规经 `errors`/自定义扩展属性下发（`field`/`rejectedValue`/`code`），与业务错误同形态（不另起 400 包装）。
- **幂等性**：资源型 POST/PUT 支持 `Idempotency-Key` 头（客户端生成 UUID），服务端 Spring `Cache.putIfAbsent`（`idem:{key}` 命名缓存）**去重**，窗口内重复请求**拒绝**（409/业务码"重复提交"），防重复提交/重复扣减；v1 仅去重、不缓存首次响应（见 §4.1/§10.3）。
- **限流响应规范（429 + Retry-After）**：限流命中（§6.3/§10.4 per-IP/per-user/per-app）统一返回 **`429 Too Many Requests` + `Retry-After` 头**（秒数或 HTTP-date，取 Bucket4j 令牌恢复所需剩余时间）+ **`ProblemDetail`**（`type`/业务码=限流，与 §8 响应形态边界二分一致，错误走 ProblemDetail 不进 `Result<T>`）；前端拦截器识别 429 按 `Retry-After` 退避提示“请求过频，请稍后重试”，**不计入 401 refresh 重试链**（§9）。`ResultCode -> HTTP status` 映射（§8 响应形态边界）增 **429 限流**项（与 401/403/404/409 并列）。
- **版本化**：URL 版本 `/v1/`（开放接口强制、内网可选），配合 `Deprecation`/`Sunset` 响应头标注废弃接口，给客户端迁移窗口。
- **分页/排序**：统一 `PageQuery` 入参、`PageResult` 出参；mapper 层走 Flex `BaseMapper.paginate(Page, QueryWrapper)` / `QueryWrapper.limit().offset()`（`Page` 为 `com.mybatisflex.core.paginate.Page`，非 MP 的 `IPage`+`PaginationInnerInterceptor`）；列表支持 `ETag`/条件查询可选。
- **排序字段注入防护（order by 列名非值，无法参数化）**：`SortQuery` 排序字段来自前端，`order by` 的列名是 SQL 标识符而非值、**不能经 `?` 参数化**，用户可控 `sortField` 拼进 SQL 即注入点（与 WHERE 的 `${dataScope}` 值参数化是两类问题，见 §5.4）。强制白名单：每个可排序资源声明允许排序字段集（**代码常量声明、非 admin 运行时配置，与 §5.4 `DataScopeTables` 排除常量同口径**--排序字段绑定实体列结构、误配致越权/注入），排序方向限 `ASC`/`DESC` 枚举；非法字段/方向经 `QueryWrapper.orderBy` 前拦截**抛错（400 业务码）不降级**（不静默忽略致行为不可预期）。实现经 `@Sortable` 注解或 `SortableFields` 常量 + 校验器（service 层 QueryWrapper 构造前校验）；Flex `QueryWrapper.orderBy(field, ...)` 的 `field` 必须取自白名单、**不接受裸字符串拼接**；排序入参不随 `raw @Select`（§5.4 已禁受约束表）进 SQL 字符串。

---

## 9. 前端结构

```
cherry-web/src/
  api/ store/ router/ layout/ directive/ components/ utils/ styles/ types/ views/ locales/
  views: login(带租户码输入), index(dashboard), system/{user,role,menu,dept,dict,config,tenant(租户管理+onboarding),app(开放接口授权)},
         monitor/{operlog,logininfor}, error/{401,404}
```
关键：
- axios 拦截器（access 401 -> 尝试 refresh（**单飞**：并发 401 共享一个 refresh promise、仅发一次，避免并发同 `refresh_id` 误触全踢，见 §6.3）；**refresh 本身 401 -> 强制登出**（refresh 被重放/重用/版本失配触发全踢，见 §6.3），不再无限重试）；登录响应下发 TTL；不透明 token 前端不可解码过期；错误体统一 ProblemDetail，解析 detail 字段提示；开启加密时请求体加密/响应体解密(P8 后,见 §7)。**token 存储（XSS 防护）**：access token 仅存内存（Pinia，刷新/关页即失，不落 localStorage/JS 可读 cookie）；refresh token 经 **httpOnly + Secure + SameSite cookie** 下发（前端 JS 不可读、自动随请求带、防 XSS 窃取）；**SameSite 策略与部署拓扑绑定**：前后端**同源/同站**用 `SameSite=Lax`（refresh 是 POST，Lax 不在跨站 POST 带 cookie，CSRF 基本挡住），**跨源**须 `SameSite=None; Secure`（CSRF 防护削弱，须补 double-submit token 或自定义头校验）；v1 部署形态为 docker-compose 同源（§12.3），默认 `Lax`；**`Secure` 依赖 HTTPS**：浏览器不在 http 上发 Secure cookie，故 **`Secure` 标志按 profile 注入**（dev http 关、prod https 开，由 `/auth` 端点手动 `Set-Cookie` 构造按环境属性注入--refresh cookie 非 Spring Session cookie、不走 `server.servlet.session.cookie.secure`），或 dev 经 nginx 起 mkcert 本地 https 与 prod 同口径（§12.3）；prod 由 nginx 终止 TLS、`Secure` 恒开。axios 从内存读 access 放 `Authorization: Bearer`，refresh 走 cookie（不发 Bearer）。`js-cookie` 仅用于非敏感偏好，**不存任何 token**。
- 动态路由（getRouters）、`v-permission` 按钮、字典前端缓存。
- **i18n**（vue-i18n）：错误提示以后端 `ProblemDetail.detail`（`Accept-Language` 本地化，见 §10.5）为主、前端 `ResultCode` 字典兜底；成功态文案前端自渲染。

---

## 10. 横切关注点（企业级地基）

### 10.1 可观测性（地基 + 扩展点，与 Redis 可选同思路）
- **结构化日志**：JSON 格式（logback `LogstashEncoder` 或 Boot 4 原生 structured logging），含 `timestamp/level/logger/traceId/spanId/thread/userId`。
- **traceId/MDC 贯穿**：请求入口生成/透传 traceId（支持传入头），MDC 全链路；**虚拟线程下配 `TaskDecorator` 保证 MDC 跨虚拟线程传递**（P0 焙入，后补极痛）。**身份上下文同步传递（P0 一并焙入，与 MDC 同 `TaskDecorator`）**：`SecurityCurrentUserProvider` 读 `SecurityContextHolder`（默认 `ThreadLocal` 策略），`@Async`/虚拟线程/定时任务**不会自动继承**调用方 SecurityContext -> 异步线程 `CurrentUserProvider.current()` 为 null -> 审计 listener 误填系统账号（**审计记错操作者**）、datascope select 触发 **fail-closed 抛 `DataScopeContextRequiredException`**（异步直接挂）；故 `TaskDecorator` 须**同时 copy `SecurityContextHolder` + MDC** 到异步线程（执行完清理，与 `DelegatingSecurityContextAsyncTaskExecutor` 同效），不止传 MDC。`UserContextHolder.runAsSystem()` 是显式 opt-in 置系统上下文（批处理/`@Scheduled` 全量），与本条"透明传递调用方身份"互补、非替代；**依赖 `CurrentUserProvider` 实现先查 `UserContextHolder`（§3.3 契约），否则推送的 systemScope 无消费者、恒 fail-closed**。
- **指标（Micrometer）**：基础指标（JVM/HTTP/HikariCP/缓存命中）经 actuator 暴露；**Prometheus registry 为可选 seam**（`@AutoConfiguration` + `@ConditionalOnClass(PrometheusMeterRegistry)`，引入 `micrometer-registry-prometheus` 即激活，不引则不装配）。
- **OTel Tracing（可选 seam）**：留 autoconfig 扩展点，按需引 OTel agent 即接入，不锁 APM 厂商。
- **日志脱敏**：敏感字段（密码/手机号/身份证/app_secret、**`Authorization` 头/`token_id`/`refresh_id`**）经自定义序列化 + 日志 mask（§6 安全加固）；**Bearer token 不进日志**（日志泄漏=会话劫持，token 作缓存 key 同理不记明文）；`token_id`/`refresh_id` **全量 mask、不截断明文**（截断=部分泄漏，禁），需会话级关联时记 `sha256(token_id)[:8]` 不可逆哈希前缀（traceId/userId 已覆盖请求级/用户级，tokenHash 仅多会话同用户场景用）。
- **慢 SQL 日志**：阈值（如 500ms）记录，便于性能排查。
- **不内建 Grafana/Jaeger 栈**（部署形态为 docker-compose 单机，见 §12.3）。
- **健康检查 / 探针（liveness/readiness，P0 焙入地基）**：区分两类探针--**liveness**（进程存活，崩溃即重启，**不依赖下游**）与 **readiness**（就绪可接流量，依赖 DB/Redis/磁盘连通）。actuator `/actuator/health` 拆 `liveness`/`readiness` 两组（Boot 4 `management.endpoint.health.probes.enabled` 属性名 P0 实跑确认，见 §2），各自聚合 `HealthIndicator`：readiness 含 DB 连接探活、Redis（在场时）、磁盘；liveness 仅进程级（`PingHealthIndicator`），**不把下游放进 liveness**（下游抖动致重启雪崩 footgun）。`HealthIndicator` 地基 P0 焙入（与 §10.1 可观测性同口径）；docker-compose `depends_on`+子容器 `healthcheck`（MySQL/Redis 就绪后启 app、app readiness 转就绪后接流量）P8 部署形态落地（§12.3）。探针端点归 §10.1 末尾 management port/鉴权管控（不裸露公网）。
- **端点暴露管控**：actuator（`/actuator/**`）走独立 management port 或鉴权 + 内网（prod 不裸露公网）；springdoc（`/v3/api-docs`、`/swagger-ui`）prod 关闭（`springdoc.swagger-ui.enabled=false`/`springdoc.api-docs.enabled=false`）或鉴权，dev 开。

### 10.2 配置与密钥管理（12-factor）
- **多 profile**：`dev/test/staging/prod`，`application-{profile}.yml` 分层 + env override（`${ENV}` 占位）。
- **代码库零密钥**：DB 密码、RSA 私钥、app_secret 等不得硬编码；dev 用本地 `.env`（不入库，`.gitignore`），prod 经环境变量/外部配置注入。
- **密钥注入 seam**：定义统一的 `@ConfigurationProperties` 入口（如 `cherry.crypto.rsa-*`、`cherry.security.*`、`cherry.security.app-secret-aes-keys`[map，支持多版本共存，见 §3.3]），来源由 env/外部配置决定；**预留** Vault/云 KMS 接入点（不实现，仅留接口形态，按需启用）。**密钥轮换 runbook**：AES（app_secret at-rest）/RSA（§7 报文加密）密钥轮换时，旧密钥保留过渡、按 `key_version` 解旧密文、新写入用新密钥、渐进 re-encrypt；v1 schema 留版本字段、可不实现轮换但须留机制。
- **`.env.example`** 入库作为模板，列全部可配置项与说明。
- **`sys_config` vs 12-factor 配置边界（须划清，勿混）**：
  - **走 env / 外部配置（部署期不可变）**：密钥（DB 密码/RSA/AES 加密密钥/app_secret 加密密钥）、infra（数据源/Redis/actuator 端口）、**安全敏感开关**（验证码启停、登录失败窗口/阈值（验证码升级阈值）、token TTL、CORS 白名单、限流配额）--变更须走部署/评审，**不入 `sys_config`**（admin 运行时改安全开关 = 绕过部署评审，footgun）。
  - **走 `sys_config`（DB 存、admin 运行时可配、`cherry-system` 拥有、业务缓存 + `refreshConfig` 驱逐，§4.1）**：仅业务可调项（站点标题/Logo、展示类阈值、非安全功能开关），变更经 `refreshConfig` 主动驱逐缓存 + 审计（`sys_oper_log`）。
  - **判定原则**：能否被 admin 运行时安全地改。涉密钥/infra/安全控制 -> env；纯展示/业务可调 -> `sys_config`。存疑默认走 env（更严）。

### 10.3 幂等性
- `@Idempotent` 注解 + Spring `Cache.putIfAbsent`（命名缓存，随 Caffeine/Redis 自动切换）；无自定义存储。**多实例正确性依赖共享缓存**：Caffeine 下重复请求打到不同实例不被去重，多实例 prod 须 Redis（见 §4.4）；单实例/docker-compose 默认形态无碍。
- 客户端 `Idempotency-Key` 头（UUID），服务端 `putIfAbsent` 命中即**拒绝重复请求**（409/业务码"重复提交"），防重复提交/重复扣减；**v1 不缓存首次响应**（marker 去重，非"返回首次结果"，见 §4.1）；**业务失败 evict marker**（`@Idempotent` AOP 外层包 `@Transactional`：putIfAbsent -> [txn 业务 commit] -> 成功保留/抛错 rollback 后 evict），允许同 key 重试、成功才 409 拒重试；**已知边界**：cache marker 不与 DB txn 原子，覆盖客户端重试/并发双提交，**commit-then-response-loss**（已提交、响应序列化失败误触发 evict）极端场景不覆盖（严格防重复执行须 DB txn-coupled marker，v1 不做、留后）。
- 默认应用于资源型 POST/PUT；查询不启用。

### 10.4 弹性与容错
- **出站调用**：`RestClient`/`@HttpExchange` 统一经 Resilience4j 装饰（超时 / 熔断 / 重试 / 隔离），默认超时值 + 可配置；不裸调无超时的客户端。
- **优雅关停**：Boot 4 graceful shutdown + `spring.lifecycle.timeout-per-shutdown-phase` 超时，部署/重启时不中断在途请求。
- **HikariCP 调优**：连接数、超时、泄漏检测按 profile 配置（prod 严，dev 宽）。
- **限流分层**：Bucket4j（请求级 per-IP/per-user、开放接口 per-app rate_qps/rate_day），与 §6.4 一致；**含 `/auth/login`、`/auth/captcha` per-IP 限流防撞库**（见 §6.3）。**Bucket4j 本地/Redis 后端随 `spring.cache.type` 切换**（caffeine=本地、redis=分布式、none=本地仅单实例），见 §4.3。

### 10.5 全局错误码与 i18n
- 统一错误码字典（`ResultCode` + 业务模块扩展码段），与 ProblemDetail 的 `detail`/`type` 对齐（`ResultCode`->`type`/HTTP 映射见 §8）。
- **本地化归属（后端主导）**：`ProblemDetail.detail` 由后端 `MessageSource` 按 `Accept-Language` 国际化下发；前端直接渲染 `detail`，缺 `detail` 时按 `ResultCode` 查自身 i18n 字典兜底。`Result<T>` 成功态不带本地化文案（前端自渲染）。

### 10.6 时区与时间处理策略（贯穿约定，P0 焙入）
审计字段（§5.1）、token 过期（§4.2）、日志时间戳（§10.1）、nonce 时间戳窗口（§6.4）均涉时间，须统一口径避免跨时区错乱：
- **DB 层 UTC**：MySQL 连接 `serverTimezone=UTC`（JDBC URL 显式带，勿依赖容器默认时区）；时间列存 UTC 语义。P0 核对 Connector/J 9.x `serverTimezone` 行为 + Flex/MyBatis-Spring 对 `TIMESTAMP`/`DATETIME`/`LocalDateTime`/`Instant` 映射（`TIMESTAMP` 自动时区转换 vs `DATETIME` 字面值，以实跑为准、勿假设，见 §1/§14）。
- **Java 层**：实体时间字段统一 `LocalDateTime`（UTC 语义，对齐 `DATETIME`）或 `Instant`（绝对时刻）；**不裸用 `java.util.Date`**。审计字段（`create_time`/`update_time`）由 `InsertListener`/`UpdateListener` 填 UTC `now()`（**`Instant.now()`/`LocalDateTime.now(ZoneOffset.UTC)`，不裸用 `LocalDateTime.now()`--JVM 时区**；经 `framework-core` 的 listener、与 `CurrentUserProvider` 取用户同口径）。
- **序列化（Jackson）**：响应时间字段 ISO-8601 带时区偏移（全局 `JavaTimeModule` + `WRITE_DATES_AS_TIMESTAMPS=false` + `TimeZone.UTC`，或 `@JsonFormat(shape=STRING, pattern="yyyy-MM-dd'T'HH:mm:ssXXX")`，`framework-web` 的 `JacksonConfig` 装配，§3）；入参反序列化接受带偏移 ISO-8601 解析为绝对时刻；前端按浏览器本地时区渲染。
- **业务计算**：过期判定（token/nonce 窗口/密码过期）一律基于 `Instant` 绝对时刻比较，不比较裸 `LocalDateTime` 字面值（避时区歧义）；定时任务（§4.2 过期清理）cron 调度显式指定业务时区（`CronExpression` 带 `TimeZone`），避免 UTC 凌晨误触业务峰值。
> 时区属横切约定，P0 焙入（JDBC URL + Jackson 全局配置 + InsertListener UTC `now()`），后补需全局改序列化与已存数据口径、代价高。Connector/J / Flex 时间映射行为 P0 实跑确认（并入 §14 Flex/Connector 验证）。

---

## 11. 测试策略

- **测试金字塔**：单元（service/util，占多数）> 集成（mapper/controller 真起依赖）> 契约 > 端到端（少量）。
- **Testcontainers 集成测试骨架**：MySQL + Redis 真实容器起，测 mapper CRUD、缓存切换、鉴权链、数据范围；不依赖外部常驻环境。
- **ArchUnit 架构测试**（§3.2）：固化模块 DAG，CI 强制；防 `security->openapi` 等反向依赖回归。
- **双过滤链运行期共存测试**（集成）：ArchUnit 只管编译期互不依赖；运行期须测 `/openapi/**` 只走 `AppAuthFilter`、`/system/**`/`/auth/**` 只走 `TokenAuthFilter`、`/auth/login`/`/auth/captcha` `permitAll`、**catch-all `/**` 兜底链 deny-by-default 命中（其余路径拒）且 `/error` permitAll 不串链**，确认 `@Order`+`RequestMatcher` 命中无串链（§6.1）。
- **撤销时效测试**：登出/踢人在单实例即时失效；（多实例）验证 Redis 在场时跨实例即时、Redis 缺席时滞后 ≤ TTL（§4.4）。
- **虚拟线程 pinning 实测**：P0 用 `-Djdk.tracePinnedThreads=full` 跑真实 DB 压测，确认无 JDBC `synchronized` pin（§14）。
- **覆盖率门槛（JaCoCo）**：行/分支覆盖设下限（如 70%），CI 不达则红；关键模块（鉴权/数据范围/缓存）要求更高。
- **属性测试**：鉴权判定、数据范围解析(含 5 种 data_scope,**仅本人=`create_by` 过滤**、EXCLUDED 排除表放行、**null UserContext fail-closed 抛错**、越权 scoped select 返回 null->404、**JOIN+别名/子查询下 dialect 逐表注入不畸变 SQL**）、token 轮换、**多租户隔离**(tenant A 查不到 tenant B 数据、超管跨租户见全量、无上下文 fail-closed 哨兵命中零行、token/app_key 解析跨租户旁路正确、tenant×datascope WHERE 叠加不互覆盖)等关键逻辑用属性测试覆盖边界。
- **契约测试**：开放接口对外契约稳定化（可选，P5）。

---

## 12. 工程实践与质量门

### 12.1 CI/CD（GitHub Actions）
流水线 `build -> test -> 静态分析 -> SCA -> 构建镜像 -> 部署`，每环有门槛：
- **build + unit test**：`./mvnw -B verify`。
- **集成测试**：Testcontainers（GitHub Actions runner 支持 Docker）。
- **静态分析**：Spotless（**代码格式化**，google-java-format/palantir-java-format）+ Checkstyle（**风格规则检查**，与 Spotless 分工：前者重排格式、后者查命名/圈复杂度等规则）+ SpotBugs + ErrorProne + ArchUnit。
- **SCA**：依赖漏洞扫描（如 `org.owasp:dependency-check` 或 Trivy），有高危则红。
- **覆盖率**：JaCoCo 报告 + 门槛检查。
- **构建镜像**：多阶段 Dockerfile（构建层 + 运行层，JDK 25 runtime，非 root）。
- **部署**：触发条件按分支（main -> 发布镜像 tag）；P8 起接 docker-compose 部署示例。

### 12.2 静态分析
- Spotless 统一代码风格；SpotBugs/ErrorProne 查缺陷；ArchUnit 查架构违规；可选 SonarQube 集成。**ErrorProne + Lombok + Flex APT 共存**：均挂 javac，须在 `annotationProcessorPaths`/`maven-compiler-plugin` 配置中正确排序（Lombok + `lombok-mapstruct-binding` + MapStruct + `mybatis-flex-processor`（生成 `TableDef`）+ ErrorProne，ErrorProne 经 `<annotationProcessorPaths>` 或 `-Xplugin:ErrorProne` 接入），P0 验证 Lombok/MapStruct/Flex-APT/ErrorProne 同编译不冲突（与 §1 处理器排序一并验）。
- pre-commit 钩子（可选）本地跑 Spotless + 快速测试。

### 12.3 部署形态（docker-compose 单机）
- `docker-compose.yml`：MySQL + Redis（可选）+ cherry-admin app + **nginx 反代**（统一对外端口、`/`->前端静态、`/api`->admin，使前后端同源--§9 `SameSite=Lax` refresh cookie 依赖同源；不同端口=跨源、Lax 不带跨站 POST cookie、refresh 断；前端构建产物由 nginx 托管静态资源），**nginx 终止 TLS**：prod 终止 HTTPS（§9 `Secure` cookie 依赖），dev 经 mkcert/自签本地证书起 https 与 prod 同口径（或 dev profile 关 `Secure`、走 http），一键起。
- `.env` 注入配置/密钥；`.env.example` 入库。
- 不引入 K8s manifests/Helm（按既定选择）；但镜像按 12-factor 构建，将来可平滑上 K8s。
- 默认账号 `admin/admin123` 仅 dev；**prod 启动检查硬化**：profile=prod 时若 `sys_user` 仍存**种子默认密码哈希**（与 `V1__init` 写入的 BCrypt 哈希逐字节比对；**非弱口令检测**--BCrypt 随机盐，改回 `admin123` 也不会命中同一哈希，仅捕获"从未改过种子"）即**拒启**（非"或文档提示"），强制首次改密后方可运行。

### 12.4 文档与 ADR
- **ADR（架构决策记录）**：`docs/adr/` 下记录*架构级*选型与取舍（不透明 token 鉴权、显式数据范围、DB 事实源会话、加密延后、多租户（Flex 内置 tenant 隔离）等），便于团队溯源与演进；本 PLAN 即 ADR 集的纲领。**非 ADR**：缓存后端（Caffeine/Redis）、多实例撤销时效属*部署规范*，入 README。
- **README + runbook**：起停、配置、迁移回滚、排障、默认账号与安全提示、API 文档入口；**部署规范：Caffeine 单节点/dev、Redis 多实例 prod**（撤销即时性 + nonce/幂等跨实例正确性须共享缓存，见 §4.4）。

---

## 13. 实施阶段（每阶段可检视）

| 阶段 | 内容 | 检查点 |
|---|---|---|
| P0 版本验证+地基 | 父POM+最小admin 启动 Boot4.1/JDK25；连 MySQL；验证 MyBatis-Flex(含回退梯度)/MapStruct/Lombok/springdoc/虚拟线程属性+JDBC pinning/Resilience4j；**结构化日志+traceId/MDC+TaskDecorator 地基**；**actuator health+liveness/readiness 探针骨架（HealthIndicator 地基，§10.1）**；**时区口径（JDBC `serverTimezone=UTC`+Jackson ISO-8601+InsertListener UTC `now()`，§10.6）**；**BaseEntity 企业版定义**；**多 profile+env 配置骨架**；**Flex 内置 tenant 机制验证**（`@Column(tenantId=true)`+`TenantFactory` 自动过滤/insert 覆写 + 与 `DataScopeDialect` 叠加不互覆盖，§14）；**ArchUnit 规则骨架**；**GitHub Actions 基础流水线** | `mvn spring-boot:run` 通 + 日志含 traceId + `/actuator/health` 就绪探针 UP |
| P1 骨架 | 多模块 POM；**common(纯Java)**+**framework-api(SPI 契约层:CurrentUserProvider/UserSessionPort/DomainEventPublisher/TenantProvider+TenantContextHolder;`LoginUserLoadPort` 等余端口随用随加)**；framework-core(BaseEntity+MyBatis-Flex,经 CurrentUserProvider)/framework-cache(自定义 CaffeineCacheManager bean)/framework-web(异常+CORS+安全头+DomainEventPublisher 适配)；Flyway baseline+V1__init(**默认租户+**admin 账号+DDL**含 sys_tenant+per-tenant 表 tenant_id 列**,BCrypt)+R__seed_*(菜单树/字典/超管角色[tenant_id=1])；**ArchUnit 规则就位(含 common JDK-only)** | 建表+种子+架构测试绿 |
| P2 缓存+会话+安全 | **framework-cache/security/core**：自定义 CacheManager(`spring.cache.type` 三态:Caffeine/Redis/none,见 §4.1)+命名缓存(5 框架缓存 auth:token/captcha/idem/loginfail/openapi:nonce，openapi:nonce 至 P5 始消费)；**会话落库(sys_token/sys_refresh_token)+反向索引踢人(无 token_version、Redis SET auth:user_tokens)+DB CAS `used=0` 轮换**；RateLimiter 走 Bucket4j；**LoginUser/SecurityUtils/SecurityCurrentUserProvider 落 framework-security；UserSessionPort 端口在 framework-api、实现落 framework-security（会话生命周期，P2 即可用）；+SecurityTenantProvider(TenantProvider)+FlexTenantFactory(framework-core,注册 Flex TenantFactory+setTenantColumn,§3.3)；UserContext/LoginUser 增 tenantId；token 解析跨租户旁路(TenantContextHolder.runCrossTenant,§3.3/§6.3)**；双过滤链(**/openapi 链归 framework-openapi，与 security 互不依赖**)；RBAC(@PreAuthorize+PermissionService)；不透明 token(签发/校验/刷新/登出/踢人)+验证码；**安全加固(密码策略/失败验证码升级/会话上限/脱敏/安全头/CORS)** | token 机制通(签发->受保护接口 200/无 token 401->刷新->登出->踢人即失效) |
| P3 系统业务 | **cherry-system**：user/role/menu/dept/dict/config **+ tenant** CRUD(onboarding 见 §5.3)；`SysUserService.loadForLogin`->`UserContext`、`TokenService.issue` 组装 `LoginUser`；**AuthController 内聚于 cherry-system** 真实登录(**带 tenant 参数+tenant 状态校验**、组合 loadForLogin+`TokenService.issue`)；角色-菜单；菜单树/getRouters/userInfo；**Resilience4j 出站+优雅关停+慢 SQL 日志** | 各模块可用 + 真实登录拿 token + controller 随 service 内聚产出可跑 endpoint |
| P4 权限+日志 | **framework-datascope/log**：数据权限走 Flex 内置 IDialect 引擎(DataScopeDialect extends CommonsDialectImpl,重写 forSelectByQuery(单方法,SELECT 注入),经 DialectFactory.registerDialect 注册;DataScopeTables.EXCLUDED 排除常量+CPI.getQueryTables 剔除后逐表加条件,QueryWrapper.and 参数化非 ${};null UserContext fail-closed 抛错;写侧查后改:selectOneByQuery 载入越权->404、update/delete WHERE 仅 id;bulk/特殊走业务代码 resolveDeptIds+参数化 mapper;ArchUnit 禁受约束表 raw @Select;DeptStrategy 覆盖 5 种 data_scope(5 仅本人注 `create_by`,非 dept,见 §5.4);策略值 sys_role.data_scope/sys_role_dept admin 经角色页配置、登录载入 UserContext,不查库)+@Log+OperLogAspect(发 OperLogEvent，cherry-system listener 落库)；操作/登录日志查询；**鉴权/数据范围属性测试+覆盖率门槛** | 不同角色看不同数据 + 越权改/删经查后改前置 select 返回 404（见 §5.4）+ 仅本人(`create_by`)过滤生效 + null UserContext 抛错 + **多租户隔离生效**（tenant 间不可见、超管跨租户见全量、fail-closed 哨兵、tenant×datascope WHERE 叠加）+ 架构测试绿 |
| P5 开放接口 | **cherry-system/framework-openapi**(+core 限流)：sys_app/api/app_api；AppAuthFilter(HMAC+nonce 防重放,openapi:nonce 缓存)；OpenApiAuthorizationManager；Bucket4j 限流；@OpenApi(version) 注解扫描；**幂等键+版本化/Deprecation** | 外部带 Key 调通+限流+防重放 |
| P6 前端骨架 | Vite+Vue3+TS+EP+Pinia+Router；axios(401 refresh/ProblemDetail 解析)；动态路由；layout；登录页；v-permission；401/404；**i18n**；**前端版本核对** | 登录进首页+动态菜单 |
| P7 前端系统页 | system/monitor 各页面；dashboard(echarts) | 全功能可用 |
| P8 收尾 | docker-compose(MySQL+Redis+app)+.env/.env.example；README+runbook；默认账号(仅 dev+prod 启动检查拒启,见 §12.3)；API 文档；**ADR 集整理**；**GitHub Actions 全流水线(含 SCA/镜像)** | 一键起+文档+CI 绿 |

> Redis 为可选性能/一致性增量：会话以 DB 为事实源（会话**有效性**含 Redis 也正确、无 Redis 多实例也正确；**撤销时效/nonce/幂等**的跨实例即时性多实例需 Redis，见 §4.4）；缓存统一 `spring.cache.type`，引入 starter 即接管，无 `cherry.cache.type`。ES/Mongo 不纳入。业务报文加密(§7)**延期至 P8 后**。可观测性仅焙地基，OTel/Prometheus 为可选 seam。部署为 docker-compose 单机，不做 K8s。
>
> **P2 阶段说明**：P2 内容密集（缓存管理器 + 会话/Token 全生命周期 + 双过滤链 + RBAC + 安全加固），可按 P2a（缓存 + 会话/Token 生命周期 + 反向索引踢人 + 内网单链 + 验证码）/P2b（RBAC `@pms` + 安全加固 + 限流 + `/openapi` 链）切分检视（阶段编号不变）。**序列澄清**：(1) `/openapi` 链及其三端口（`AppCredentialPort`/`OpenApiAuthPort`/`OpenApiRegistryPort`，实现落 P5 `cherry-system`）**P2 可整链延至 P5、无须 stub**（P2 检查点不含 openapi）；若 P2 欲提前注册链骨架，三端口须与 `LoginUserLoadPort` 同样提供 stub、不在 P2 端到端调通。(2) P2 缺 `cherry-system`：`TokenService.issue` 经测试桩或最小 login 直调；`auth:token` miss 重建经 `LoginUserLoadPort`（§3.3、实现落 P3），故 P2 须**为 `LoginUserLoadPort` 提供 stub**（`UserSessionPort` impl 在 framework-security、P2 即可用、无需 stub；用 stub 验 `TokenService` 编排）；miss 路径 P2 测试走**命中缓存**回避或经 stub 兜底免 NPE。
>
> **P3/P4 序列澄清**：P3 CRUD 查后改代码模式（`selectOneByQuery` 载入 -> `update/delete WHERE id`）P3 落地，但数据范围强制在 P4 `DataScopeDialect` 注册前为惰性--P3 未注册 dialect、`selectOneByQuery` 不注入 dept 条件、越权返回实体（非 null/404）；P4 注册 `forSelectByQuery` 后同一 `selectOneByQuery` 自动经 dialect 注入、越权->null->404 生效（查后改代码不改、dialect 透明接管）。故 P3 检查点只验“查后改代码模式 + 功能权限”，越权->404 留 P4（与 P4 检查点自洽）。
>
> **多实例验证边界**：§4.4 多实例撤销时效（kick/登出/refresh ≤5~10s 跨实例、删 L2 key 即时+L1 TTL 收敛）**P0~P8 不验证**--P8 docker-compose 单实例（单 app 容器）无跨实例场景；多实例 Redis 跨实例正确性**延后至部署期/多实例环境**（或可选 P8+ 多实例冒烟）。P0~P8 覆盖单实例全功能 + Redis 模式单实例下共享缓存路径，不覆盖多实例驱逐传播。

---

## 14. 风险与验证（P0 首要）

| 风险 | 应对 |
|---|---|
| MyBatis-Flex Boot 4/JDK 25 starter | `com.mybatis-flex`；Boot 4 starter `mybatis-flex-spring-boot4-starter` 已发布；**P0 实跑验证最新版在 Boot 4.1.0/JDK 25 下运行正常 + mybatis-spring 兼容 Spring 7**（文档已发≠运行兼容）；starter 不默认含 jdbc autoconfigure，须显式 `spring-boot-starter-jdbc`（§1）。**回退梯度**（starter 缺失/有 bug 时启用）：①保留 `mybatis-flex-core` + 自写轻量 `@AutoConfiguration`（保 BaseMapper/QueryWrapper/TableDef APT/审计 Listener/`@Column(isLogicDelete)`/`@Column(version)`）；②核心库不兼容 Spring 7/MyBatis-Spring 才退 `mybatis-spring-boot-starter`+自封装 BaseMapper（末选重写，须本身 Boot 4 兼容，见下文硬约束段） |
| MyBatis-Flex 乐观锁冲突行为 | 冲突时**返回 affected=0、不自动抛异常**（仅 version 为 null 抛 `ENTITY_VERSION_NULL`，service 手查 `affected==0` 抛 `OptimisticLockException`->409，§5.1）。**P0 实跑确认文档行为** |
| 时区映射（Connector/J 9.x + Flex/MyBatis-Spring，§10.6） | MySQL 连接 `serverTimezone=UTC` 行为 + Flex/MyBatis-Spring 对 `TIMESTAMP`（自动时区转换）vs `DATETIME`（字面值）映射、`LocalDateTime`/`Instant` `TypeHandler` 行为以实跑为准（勿假设，与 §1 Flex 验证同批）；P0 确认实体时间字段（审计 `create_time`/`update_time`、token `expires_at`、nonce 窗口）读写无时区漂移、Jackson 序列化为 ISO-8601 带偏移；**`serverTimezone` ≠ 会话 `time_zone`**：`onInsertValue="now()"` 与 MySQL `now()` 走会话 `time_zone`，须 `connectionInitSql=SET time_zone='+00:00'` 或 MySQL `default-time-zone='+00:00'` 保 UTC（`serverTimezone` 仅告知驱动服务器时区、不设会话），P0 实测；listener 取时用 `Instant.now()`/`LocalDateTime.now(ZoneOffset.UTC)` 非 `LocalDateTime.now()`（§10.6） |
| springdoc Boot 4 | P0 验证 3.x；不过则文档暂缓 |
| 虚拟线程属性名(Boot 4) + MDC 跨虚拟线程传递 + JDBC pinning | P0 确认属性名 + 配 `TaskDecorator`，验证 traceId 贯穿 `@Async`/虚拟线程；**实测 MySQL Connector/J 9.x 不 pin 虚拟线程**（驱动内 `synchronized` 会钉死 carrier、退化成串行，`-Djdk.tracePinnedThreads=full` 实测；必要时 DB 密集任务走独立平台线程池） |
| Resilience4j Boot 4 | P0 验证 2.x |
| MapStruct JDK 25 | P0 验证 1.6+ |
| Apache Fesod(孵化中) JDK 25/Boot 4 | P0 核对 `org.apache.fesod:fesod-sheet` 在 JDK 25/Boot 4 显式兼容 + 底层 Apache POI 5.5.1 与其它 POI 依赖版本冲突排查 + 传递 Ehcache 3.9.11 不被 Boot `CacheAutoConfiguration` 误拾（framework-cache 已排除 `CacheAutoConfiguration`，见 §4.1，此处 P0 实测确认隔离）；孵化中（`-incubating`）治理风险，见 §1 |
| Lombok↔MapStruct↔Flex APT 处理器顺序 | `annotationProcessorPaths` 中 Lombok + `lombok-mapstruct-binding` + MapStruct + **`mybatis-flex-processor`（APT 生成 `TableDef`）**，P0 验证 mapper/`TableDef` 编译期生成不冲突（与 §1/§12.2 一并验） |
| 自定义 CacheManager 后端选择(Caffeine/Redis) | P2 验证 `spring.cache.type` 缺省=caffeine、`=redis` 切 Redis、`=none` no-op 关停（自定义 bean 三态，见 §4.1）；`=redis` 无 Redis 时 fail-fast |
| Caffeine 无 TTL 默认陷阱 + 缓存属主 | `framework-cache` 定义自定义 CacheManager(`caffeine` 全 Caffeine/`redis` L1+L2 复合/`none` no-op 三态,按 `spring.cache.type`)，只注册 5 框架缓存（含 login-fail/nonce）+ 自定义默认 TTL 兜底（不用 `spring.cache.caffeine.spec`，不做重启动检查）；业务缓存自贡献 `CacheSpec`；framework-cache 不感知业务（§4.1） |
| Bucket4j Redis 依赖形态 | 本地 `bucket4j_jdk17-core` 在 framework-core、Redis `bucket4j_jdk17-lettuce`+`redis-common` 在 framework-cache（core 不碰 Redis，§3.1）；lettuce 作 framework-cache **optional dep** 保 Redis 可选（§1/§4.1）；**`bucket4j_jdk17-redis` 聚合包官方明令勿直接用**（用 redis-common+lettuce）；redis 模式缺 lettuce 即 **fail-fast**（避静默退本地致限流=N×实例的退化，与 §4.1 RedisCacheManager 同口径）；复用 Spring Lettuce 连接不引独立 Redis 客户端；P2 验证 |
| 多实例撤销时效 | `redis` 模式 L2 共享+反向索引、删 L2 key 跨实例即时、L1 至 5~10s 收敛；`caffeine` 模式单实例、多实例非 prod 形态。多实例 prod 须 `redis`（§4.4） |
| tianai-captcha Boot 4 starter | P2 接入时验证 starter 兼容；不兼容则用核心库 + 自接 Spring Cache（captcha 命名缓存） |
| 前端版本(Pinia/Router/Vite) | P6 接入时核对实际可用版本 |
| HMAC 窗口内重放 | nonce 去重（Spring Cache 命名缓存），P5 验证 |
| 会话撤销竞态（refresh CAS / 踢人） | DB 行级 CAS（refresh `used=0`、踢人 `UPDATE sys_token SET revoked=1`+`UPDATE sys_refresh_token SET used=1 WHERE user_id=?`）保证原子；P2 验证并发 refresh 不重放、踢人后 access+refresh 双双失效（stolen refresh 走 CAS `used=0` 失配、无法续命，见 §4.2/§5.2） |
| 数据权限 forSelectByQuery 覆盖范围 | 方式1 覆盖 QueryWrapper select（列表/分页/查后改 load）、**不覆盖 raw `@Select`**（ArchUnit 禁，§5.4）；P0 验 `selectById` 是否经 `forSelectByQuery`（已用 selectOneByQuery 纪律规避）；漏路径升级方式3 `prepareAuth` 或补只读 Interceptor；**P4 显式验 JOIN+别名/子查询/UNION 下 `CPI.getQueryTables` 逐表注入不畸变 SQL**（最易翻车处），不便注入退 bulk 业务代码（§5.4） |
| **Flex 内置 tenant × `DataScopeDialect` 叠加**（§3.3/§5.4） | **P0 实跑**确认 `TenantFactory`（`tenant_id=?`）与 `forSelectByQuery`（`dept_id IN(...)`）在同一 WHERE 正确叠加、不互相覆盖/短路；insert 时 `tenant_id` 被 `TenantFactory` 覆写、空数组保留实体值（onboarding 显式置，§5.3）；update/delete 亦带 `tenant_id`（查后改 `WHERE id`+tenant，越权跨租户 affected=0）；逻辑删除/乐观锁与 tenant 条件共存无冲突 |

> 不透明 token 方案免除了 JJWT 依赖与密钥/黑名单管理，P0 无需再验证 JWT 库兼容性。
>
> **Boot 4.1.0 + JDK 25 为硬约束，绝对不降级**（用户拍板）：不允许退到 Boot 3.x / JDK 21 LTS 或更低版本。原"全局回退梯度（≥3 项不兼容即整体退 Boot 3.4 + JDK 21）"**作废**--不存在平台降级逃生口。P0 验证项密度高（Flex/mybatis-spring 兼容 Spring 7、springdoc、Resilience4j、MapStruct、Lombok、Fesod、虚拟线程属性、JDBC pinning）不构成降级理由，而是**逐库 go/no-go**：任一关键库在 Boot 4.1.0/JDK 25 下不兼容时，处置严格限于**单库层面**--fork/patch、或换用 Boot 4 兼容的等价库（Flex 不兼容走本节回退梯度、springdoc 不行换备选或暂缓 API 文档），**平台版本不动**--P0 结束据实跑结果决定的是“换哪库/打哪补丁”而非“退哪个版本”。**本节回退梯度②末选节点（`mybatis-spring-boot-starter`）本身须 Boot 4 兼容方为有效 fallback**--若 vanilla MyBatis 亦无 Boot 4 starter，则 Flex 须工作、无 ORM 退路，P0 一并核验。

---

## 15. 范围与节奏

工程量大。按 P0->P8 顺序推进，**每阶段结束暂停供检视**。默认先做后端 P0~P5，确认后再做前端 P6~P8。

> 批准后即从 P0 开始。如对企业级地基的范围、技术选型或阶段顺序有调整，请在批准前指出。
>
> **显式未覆盖（企业级，当前范围不做，列明边界以免误判已做）**：以下为企业级常见项但**当前脚手架明确不做**，按需后续扩展：
> - **合规审计不可篡改性**：`sys_oper_log` 为可查可删日志（`/monitor/operlog` 支持 clean，§8），**非** append-only/WORM 审计链。SOX/GDPR/等保合规须独立 append-only 审计存储，当前不做。
> - **PII / 数据留存 / 被遗忘权**：未涉数据留存策略与 right-to-erasure（GDPR），涉欧盟/监管行业须补。
> - **DB 连接 TLS / TDE**：MySQL 连接 TLS（`ssl-mode`）与静态数据加密（TDE）未提，prod 由 infra 侧配。
> - **反代后限流 IP 提取**：Bucket4j per-IP 限流在反代/LB 后须正确配 `X-Forwarded-For` 信任（`server.forward-headers-strategy`），否则被绕过/误计--部署期配置，README 须提示。
> - **安全响应头枚举**：framework-web 装"安全响应头"（§3），但 CSP/HSTS/`X-Frame-Options`/`X-Content-Type-Options`/`Referrer-Policy` 具体策略与 prod 值须落地枚举（当前未逐项定）。
> - **CORS prod 收紧**：`allowed-origins` prod 须显式白名单（非 `*`），部署期核对。
> - **SBOM / 供应链**：CI 有 SCA（§12.1），无 SBOM 产物（CycloneDX）。
> - **HA / DR / 备份**：部署为 docker-compose 单机（SPOF，§12.3），多实例/灾备/备份策略为部署侧扩展，当前不做。