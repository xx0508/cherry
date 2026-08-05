package com.cherry.session;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * P2b 检查点 stub 受保护接口（test sources，§13 P2 检查点）。
 * <ul>
 *   <li>GET /system/me：经 TokenAuthFilter 鉴权后返当前用户（验有 token 200 / 无 token 401 / 失效 token 401）。</li>
 *   <li>GET /system/perm-test：@pms.hasPermission('test:perm') -> user 放行 200 / 无权限 403 / 超管短路 200（§6.1）。</li>
 *   <li>GET /system/forbidden：@pms.hasPermission('system:forbidden') -> user 403 / 超管短路 200（§6.1）。</li>
 * </ul>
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

    /** @pms 放行验：user(perms={test:perm}) 200、admin(无该 perm 但超管短路) 200（§6.1） */
    @GetMapping("/perm-test")
    @PreAuthorize("@pms.hasPermission('test:perm')")
    public Map<String, Object> permTest() {
        return Map.of("granted", true);
    }

    /** @pms 拒绝验：user 403、admin(超管短路) 200（§6.1） */
    @GetMapping("/forbidden")
    @PreAuthorize("@pms.hasPermission('system:forbidden')")
    public Map<String, Object> forbidden() {
        return Map.of("granted", true);
    }
}

