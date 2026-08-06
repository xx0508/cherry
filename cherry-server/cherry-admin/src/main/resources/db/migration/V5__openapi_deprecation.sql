-- ============================================================================
-- V5__openapi_deprecation：开放接口废弃标注（§6.4 Deprecation/Sunset 响应头，P5）。
--   sys_api 增 deprecated（是否废弃）/ sunset（废弃日落日 HTTP-date）列，由 @OpenApi(deprecated,sunset)
--   启动扫描入库；OpenApiDeprecationAspect 据注解为废弃接口响应附 Deprecation/Sunset 头，给客户端迁移窗口。
--   独立 V5（非改 V4）：dev/测试库已应用 V4，改 V4 触发 Flyway 校验和不符；V5 增量列不改 V4 校验和。
-- 时区口径（§10.6）：本迁移仅加列、无时间列。
-- ============================================================================
ALTER TABLE sys_api
    ADD COLUMN deprecated TINYINT    NOT NULL DEFAULT 0 COMMENT '是否废弃 0 否 1 是（Deprecation/Sunset 头，§6.4）',
    ADD COLUMN sunset     VARCHAR(64) NULL COMMENT '废弃日落日（HTTP-date，随 Sunset 头，§6.4）';
