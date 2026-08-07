package com.cherry.framework.security.web;

import com.cherry.framework.api.LoginUser;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;
import java.util.Collections;

/**
 * 登录用户认证令牌（§6.3）。{@link TokenAuthFilter} 校验 token 有效后构造本令牌注入 {@code SecurityContextHolder}，
 * 供下游（SecurityCurrentUserProvider 取 UserContext、P2b @pms 读 perms/roles）消费。
 *
 * <p>不透明 token 方案：principal={@link LoginUser}（完整主体，含 roles/perms/dataScope，会话内不实时刷新、§6.3），
 * credentials=tokenId（Bearer 值）。authorities v1 空（{@code @pms} 经 PermissionService 直读 LoginUser、不走
 * Spring Security authorities，§6.2）；P2b 视需要从 perms 填充。
 *
 * <p>不校验版本（token_version 已全删，§4.2）；命中 auth:token 缓存 + expiresAt 复检通过方构造本令牌。
 */
public class LoginUserAuthentication extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;

    // transient：LoginUser（record）非 Serializable；本令牌为无状态 SecurityFilterChain 请求级构造、
    // 不经 Java 序列化持久（opaque token，DB 为准），故 principal 不参与序列化（SpotBugs SE_BAD_FIELD）。
    private final transient LoginUser loginUser;

    public LoginUserAuthentication(LoginUser loginUser) {
        this(loginUser, Collections.emptyList());
    }

    public LoginUserAuthentication(LoginUser loginUser, Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.loginUser = loginUser;
        setAuthenticated(true);
    }

    /** 登录用户主体（principal） */
    public LoginUser getLoginUser() {
        return loginUser;
    }

    @Override
    public Object getPrincipal() {
        return loginUser;
    }

    /** credentials = access token 串（Bearer 值） */
    @Override
    public Object getCredentials() {
        return loginUser != null ? loginUser.tokenId() : null;
    }
}
