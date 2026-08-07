# ADR-0008: 全局错误码与 i18n（ResultCode + ProblemDetail + MessageSource 后端主导）

- Status: Accepted
- Date: 2026-08-04
- 相关：PLAN §8（API/错误映射）、§10.5（全局错误码与 i18n）、§6.1（收敏）

## Context
PLAN §8 规定错误响应**统一走 ProblemDetail（RFC 9457）**、`Result<T>` 仅成功 200；业务码 -> HTTP 状态映射（认证 401、鉴权 403、资源不存在 404、参数校验 400、乐观锁冲突 409、业务规则违反 422、限流 429、5xx 500）。§10.5 规定 i18n **后端主导**：`ProblemDetail.detail` 由后端 `MessageSource` 按 `Accept-Language` 本地化下发、前端直渲染，缺失时前端按错误码字典兜底；字段级校验错误携 `code`（前端查自身 i18n）。

P11 前状态：
- `BusinessException(int status, String message)` 仅携原文消息，**92 处 throw 点硬编码中文**（service/controller 散布），无错误码字典、无 MessageSource、无 i18n。
- `GlobalExceptionHandler` 已产 ProblemDetail 但 detail 用原文、无 `code` 扩展属性、无本地化 title。
- 字段级校验错误未结构化（无 `errors` 数组）。
- 前端 `toApiError` 仅读 `data.detail`，对 filter 级 `{code,msg}` 响应丢消息；UI 文案与后端 detail locale 未对齐。

## Decision

### 1. ResultCode 错误码字典（common 零依赖）
`com.cherry.common.core.ResultCode`（纯 JDK，§3.1/§3.2 ArchUnit 强制）：枚举 5 字段 `code`/`httpStatus`/`type`(URI)/`messageKey`/`titleKey`。**`code == httpStatus`**（HTTP 码即业务码，§8）；同 HTTP 码的细分（409 乐观锁 vs 重复提交、400 通用 vs 校验失败）由 `type` URI + 本地化 `detail` 承担。`fromHttpStatus(int)` 跳过细粒度码、未匹配降级 `BAD_REQUEST`、5xx -> `INTERNAL_ERROR`（供 legacy 构造按状态解析）。

### 2. BusinessException 两态构造
- **i18n 态**（推荐）：`(ResultCode, String messageKey, Object... args)` -- 携码 + 消息键 + 参数，detail 由 handler 经 MessageSource 本地化。
- **legacy 态**（兼容）：`(int, String)` / `(String)` -- 原文消息，detail 原样回传、不本地化；仍携按状态解析的 ResultCode 供 type/code。P11 后无调用点（92 处全迁），保留仅为兼容。

### 3. MessageSource + LocaleResolver（framework-web）
`CherryI18nConfig`：`ResourceBundleMessageSource`（basename `messages`，`messages.properties`=中文默认、`messages_en.properties`=英文，`fallbackToSystemLocale=false` -> 不支持 locale 回退默认中文包、确定性）；`AcceptHeaderLocaleResolver`（支持 en/zh-CN、默认 zh-CN）。`MessageResolver`：`resolve(key, args, locale)` 经 MessageSource 解析；**参数解析** -- 每个 `String` 参数先作消息键解析（`entity.app` -> 应用/App）、非键字符串原样透传（排序字段名 `create_time`），实现实体名等可复用参数的本地化；键缺失回退键名本身。

### 4. handler 映射 ProblemDetail（framework-web/security）
`GlobalExceptionHandler`（@RestControllerAdvice）：BusinessException -> ResultCode 映射 `type`(URI)/`title`(本地化)/`code`(扩展属性)/`detail`（i18n 态走 MessageResolver、legacy 态原文）；`MethodArgumentNotValidException` -> 400 + `errors` 数组（`field`/`code`/`rejectedValue`，§8 字段级携 code）；`Exception` 兜底 -> 500 收敏（仅回本地化可读消息、不回栈、栈入日志 §6.1）。`SecurityExceptionHandler`（framework-security，@Order(HIGHEST_PRECEDENCE)）接管 `AccessDeniedException` -> 403 本地化（注 MessageSource，framework-security 不依赖 framework-web、MessageSource 取自 spring-context 经 framework-core）。

### 5. 92 处 throw 点全迁 ResultCode + messageKey + args
service/controller/IdempotentAspect 全量迁：not-found -> `NOT_FOUND`/`error.not-found.entity`/`entity.X`；not-found-with-id -> `error.not-found.entity.id`/`entity.X`/id；id-required -> `BAD_REQUEST`/`error.id-required`/`entity.X`；optimistic-lock -> `OPTIMISTIC_LOCK_CONFLICT`/`error.optimistic-lock`（14 处）；illegal-sort -> `BAD_REQUEST`/`error.illegal-sort-field`/字段（9 处）；duplicate-submission -> `DUPLICATE_SUBMISSION`/`error.duplicate-submission`；service-specific -> 各自键（dept-has-children/users、menu-parent-self/has-children、super-admin-* guard、tenant-code-exists 等）。

### 6. 前端：直渲染 detail + 错误码兜底 + Accept-Language 同步
- `toApiError`：`detail = data.detail ?? data.msg`（ProblemDetail / filter 级 `{code,msg}` 双形态兼容）。
- `resolveApiErrorDetail(err)`：detail 优先 -> 按业务码/HTTP 码查 `apiError` 字典（zh/en，键对齐 ResultCode.code）兜底 -> 网络错误文案。
- 请求拦截器置 `Accept-Language` 同步前端 i18n locale -> 后端 detail 本地化与 UI 语言一致。

## Consequences
- + 错误码字典集中可测（ResultCodeTest）、92 处 throw 全去硬编码、detail/title 按 Accept-Language 本地化、字段级校验携 code 供前端 i18n。
- + 前端 detail 直渲染（后端主导）+ 错误码兜底字典（detail 缺失时）+ locale 同步，§10.5 端到端闭环。
- + `code` 恒为 int（=HTTP 码），前端 `ApiError.code` 兼容不破（§9）。
- - **filter 级错误响应（RateLimitFilter/AppAuthFilter/OpenApiRateLimitFilter/SecurityConfig entry+denied）仍为 `{code,msg}` 非 ProblemDetail**（pre-existing §8 不一致、非 §10.5 回归）：@ControllerAdvice 路径（BusinessException/校验/AccessDenied/兜底）已全本地化 ProblemDetail；filter 级 401/403/429 对齐 ProblemDetail + i18n 列为后续（filter 无 LocaleContextHolder、须 `request.getLocale()` + MessageSource 逐站点注入，模块边界致无共享 helper）。前端 `toApiError` 已 `detail ?? msg` 兼容此形态、不丢消息。
- - i18n 仅 zh/en 两包；新增语言须扩 messages_<lang>.properties + LocaleResolver 支持集（可接受：PLAN 主线 zh/en）。
- - `code == httpStatus` 牺牲独立业务码空间（细分靠 type/detail 而非码段）；与前端约定一致、可接受（§8 明示）。
