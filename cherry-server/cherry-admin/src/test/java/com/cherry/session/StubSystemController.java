package com.cherry.session;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * P2a 检查点 stub 受保护接口（test sources，§13 P2 检查点）。
 * GET /system/me 经 TokenAuthFilter 鉴权后返当前用户，验「有 token 200 / 无 token 401 / 失效 token 401」。
 * P3 真实 SystemController 落 cherry-system 后本类删。
 */
@RestController
@RequestMapping("/system")
public class StubSystemController {

    private final CurrentUserProvider currentUserProvider;

    public StubSystemController(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/me")
    public Map<String, Object> me() {
        // 经 SPI 取 UserContext（SecurityCurrentUserProvider 先 UserContextHolder 再 SecurityContext，§3.3）
        UserContext uc = currentUserProvider.current();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userId", uc.userId());
        body.put("username", uc.username());
        body.put("tenantId", uc.tenantId());
        body.put("roles", uc.roles());
        return body;
    }
}
