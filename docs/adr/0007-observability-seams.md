# ADR-0007: 可观测性 seam（Prometheus + OTel 地基 + 结构化日志）

- Status: Accepted
- Date: 2026-08-04
- 相关：PLAN §10.1、§13（"可观测性仅焙地基，OTel/Prometheus 为可选 seam"）

## Context
PLAN §13 明确：可观测性在主线**仅焙地基**，OTel/Prometheus 作为**可选 seam**（"按需引 OTel agent 即接入"）。即脚手架不内置完整 APM/可观测栈，但须留好接入点，使后续按需启用时**零改码、仅运维配置**。

三条线索：
1. **指标（Metrics）**：Boot 4.1 actuator 已带 micrometer；Prometheus 抓取须暴露 `/actuator/prometheus`。
2. **链路追踪（Tracing）**：已有 micrometer-tracing-bridge-otel + spring-boot-micrometer-tracing-opentelemetry（bridge/自动配置），但**未引 OTLP SDK 导出器**。
3. **日志（Logging）**：traceId/spanId 已入 MDC（日志 pattern 段）；缺 userId/tenantId 关联；prod 缺结构化格式。

### 关键约束（Boot 4.1 autoconfig 迁移）
Boot 4.1 瘦身 `spring-boot-actuator-autoconfigure`（仅 106 类，**移除** Prometheus/MetricsExport 自动配置）。Micrometer 自动配置迁至独立模块：`spring-boot-micrometer-metrics`（经 `spring-boot-starter-actuator` 传递引入，含 `PrometheusMetricsExportAutoConfiguration`）、`spring-boot-micrometer-tracing-opentelemetry`（已为依赖，含 `OtlpTracingAutoConfiguration`）。

**OTel OTLP gating 难题**：`OtlpTracingAutoConfiguration` 仅 `@ConditionalOnClass`，**无 `enabled` 开关**；`OtlpTracingProperties` 字段为 endpoint/timeout/transport/...（无 enabled）。依赖在场即默认导出至 `localhost:4318`，**无法经 env 干净关闭**。故不引 SDK OTLP 依赖（避免无开关的隐式导出 + 版本管理负担），改为 agent 接入。

## Decision
**可观测性 = 三条 seam，均经依赖/配置开关、不内建重栈：**

### 1. Prometheus 指标 seam（开箱即用）
- 引 `micrometer-registry-prometheus`（版本随 Boot 4.1 BOM = 1.17.0）。
- `management.endpoints.web.exposure.include` 增 `metrics,prometheus`（dev/prod）。
- `CherryMetricsConfiguration`：`MeterRegistryCustomizer` 注 `application=<spring.application.name>` common-tag（多服务区分）。
- 抓取就绪：`GET /actuator/prometheus` 返回 `jvm_*`/`process_*`/`http_*` 指标 + `application="cherry-admin"` 标签。仅依赖在场 + 端点暴露即生效（dep-conditional，无强制开关）。

### 2. OTel 链路 = 地基 + agent 接入（不引 SDK 导出器）
- 保留已有 bridge（micrometer-tracing-bridge-otel + spring-boot-micrometer-tracing-opentelemetry）：W3C traceparent 注入/抽取、traceId/spanId 入 MDC、自动配置就绪。
- **不引** OTLP/Zipkin SDK 导出器依赖（`OtlpTracingAutoConfiguration` 无 enabled 开关，依赖在场即隐式导出 localhost:4318，无法 env-gate）。
- 接入方式：部署期挂 OTel Java agent（`-javaagent:opentelemetry-javaagent.jar` + `OTEL_EXPORTER_OTLP_ENDPOINT`/`OTEL_SERVICE_NAME`），PLAN "按需引 OTel agent 即接入"。bridge 已就位，agent 接管导出，**无需改码**。

### 3. 结构化日志 + MDC userId（prod 默认）
- Boot 4.1 原生结构化格式：`logging.structured.format.console: ecs`（prod，无额外 encoder 依赖；ecs 含 traceId/spanId/userId 字段）。
- `MdcUserContextFilter`（framework-security，置 `TokenAuthFilter` 之后）：请求级将 `UserContextHolder` 的 userId/tenantId 写入 MDC，`finally` 清理（防虚拟线程 ThreadLocal/MDC 跨载体泄漏）。日志 pattern level 段增 `,%X{userId:-}`；ecs 格式自动携带。
- 未认证请求（ctx=null）不写 MDC（无 userId）。

### 端点安全
`/actuator/prometheus`、`/actuator/metrics` 落 catch-all 链（`permitAll` + 网络隔离，同 health/info）：仅内网/监控网可达，不公网暴露。

## Consequences
- + Prometheus 抓取**开箱即用**（dep + 端点暴露即生效），Prometheus/Grafana 直连即可。
- + 链路 bridge 已就位，OTel agent 挂载即接入完整导出（traceId 贯穿日志/指标/链路）。
- + 结构化日志（ecs）+ MDC userId/tenantId：日志可按用户/租户/链路关联检索，无需改业务码。
- + 三 seam 均配置/依赖开关、无重栈、无强制外部服务（agent/collector 按需）。
- - OTel 导出须运维挂 agent（非零配置）；未挂 agent 时 traceId 仅本地日志可见、不跨进程汇聚（可接受：PLAN 定位为可选 seam）。
- - `/actuator/prometheus` permitAll + 须网络隔离（同 health，运维责任；非新风险）。
- - 未引 SDK OTLP = 不支持应用内直连 collector（经 agent 替代，PLAN 认可）。
