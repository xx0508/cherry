package com.cherry.system.controller;

import com.cherry.common.core.Result;
import com.cherry.framework.openapi.annotation.OpenApi;
import com.cherry.framework.openapi.idempotent.Idempotent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 开放接口示例控制器（P5 -> cherry-system，§6.4/§8）。
 *
 * <p>映射 {@code /openapi/v1/**}，经 {@code framework-openapi} 的 {@code /openapi} SecurityFilterChain
 * （AppAuthFilter[HMAC+nonce] -> OpenApiAuthorizationManager[sys_app_api] -> per-app 限流）鉴权授权。
 *
 * <p><b>禁 {@code @PreAuthorize}</b>（§6.4）：app 鉴权无 SecurityContext，授权经 {@code OpenApiAuthorizationManager}
 * + {@code sys_app_api} 矩阵（非 {@code @pms}）。方法标 {@link OpenApi} 供启动扫描入 {@code sys_api}。
 *
 * <p>两个示例端点：GET {@code /ping}（GET 签名，query 纳入签名串）、POST {@code /echo}（POST 签名 bodyHash +
 * {@link Idempotent} 幂等键去重）。
 */
@RestController
@RequestMapping("/openapi/v1")
public class OpenApiController {

    /** 健康探测（@OpenApi 注册入 sys_api；GET 签名串含 query 参数，§6.4） */
    @OpenApi(version = "v1", scope = "ping.read", category = "demo")
    @org.springframework.web.bind.annotation.GetMapping("/ping")
    public Result<Map<String, Object>> ping() {
        return Result.ok("pong", Map.of("status", "ok", "service", "cherry-openapi"));
    }

    /** 废弃示例（@OpenApi(deprecated=true,sunset=...) -> 响应附 Deprecation/Sunset 头，§6.4/§8）。 */
    @OpenApi(version = "v1", scope = "ping.read", category = "demo",
            deprecated = true, sunset = "Sat, 31 Dec 2026 23:59:59 GMT")
    @org.springframework.web.bind.annotation.GetMapping("/deprecated-ping")
    public Result<Map<String, Object>> deprecatedPing() {
        return Result.ok("pong-deprecated", Map.of("status", "ok", "deprecated", true));
    }

    /**
     * 回显（@OpenApi 注册 + {@link Idempotent} 幂等键去重，§10.3）。
     * 同 {@code Idempotency-Key} 的 POST 重复请求第二次被拒（409 重复提交）。
     */
    @OpenApi(version = "v1", scope = "echo.write", category = "demo")
    @Idempotent
    @PostMapping("/echo")
    public Result<Map<String, Object>> echo(@RequestBody Map<String, Object> body) {
        return Result.ok("ok", Map.of("echoed", body));
    }
}
