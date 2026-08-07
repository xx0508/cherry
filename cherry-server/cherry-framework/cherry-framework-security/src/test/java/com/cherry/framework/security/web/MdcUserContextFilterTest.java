package com.cherry.framework.security.web;

import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link MdcUserContextFilter} 单元测试（§10.1 结构化日志 userId/tenantId，P10）。
 * 纯 JDK + spring-test mock，无 Spring context / 无 infra。
 */
class MdcUserContextFilterTest {

    private final MdcUserContextFilter filter = new MdcUserContextFilter();

    @AfterEach
    void cleanup() {
        UserContextHolder.clear();
        org.slf4j.MDC.clear();
    }

    /** 捕获 doFilter 执行期 MDC userId/tenantId 的桩链 */
    private static final class CapturingChain implements FilterChain {
        final List<String> userIds = new ArrayList<>();
        final List<String> tenantIds = new ArrayList<>();
        final RuntimeException throwInChain;

        CapturingChain() { this(null); }
        CapturingChain(RuntimeException throwInChain) { this.throwInChain = throwInChain; }

        @Override
        public void doFilter(ServletRequest req, ServletResponse res) {
            userIds.add(org.slf4j.MDC.get(MdcUserContextFilter.MDC_USER_ID));
            tenantIds.add(org.slf4j.MDC.get(MdcUserContextFilter.MDC_TENANT_ID));
            if (throwInChain != null) {
                throw throwInChain;
            }
        }
    }

    private static UserContext userContext(Long userId, Long tenantId) {
        return new UserContext(userId, tenantId, "tester", null, java.util.Set.of(),
                UserContext.DATA_SCOPE_ALL, java.util.Set.of(), java.util.Set.of(), false);
    }

    @Test
    void mdcPopulated_whenUserContextPresent() throws Exception {
        UserContextHolder.set(userContext(42L, 7L));
        CapturingChain chain = new CapturingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        // doFilter 执行期 MDC 已写入 userId/tenantId
        assertThat(chain.userIds).containsExactly("42");
        assertThat(chain.tenantIds).containsExactly("7");
        // finally 已清理（防虚拟线程 ThreadLocal/MDC 跨载体泄漏，§10.1）
        assertThat(org.slf4j.MDC.get(MdcUserContextFilter.MDC_USER_ID)).isNull();
        assertThat(org.slf4j.MDC.get(MdcUserContextFilter.MDC_TENANT_ID)).isNull();
    }

    @Test
    void mdcNotPopulated_whenUserContextAbsent() throws Exception {
        // 未认证（无 token / Invalid）-> UserContextHolder.get() 为 null -> 不写 MDC
        UserContextHolder.clear();
        CapturingChain chain = new CapturingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(chain.userIds).containsExactly((String) null);
        assertThat(chain.tenantIds).containsExactly((String) null);
        assertThat(org.slf4j.MDC.get(MdcUserContextFilter.MDC_USER_ID)).isNull();
    }

    @Test
    void mdcCleared_evenWhenChainThrows() {
        UserContextHolder.set(userContext(99L, 3L));
        CapturingChain chain = new CapturingChain(new IllegalStateException("boom"));

        assertThatThrownBy(() ->
                filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain))
                .isInstanceOf(IllegalStateException.class);

        // 异常上行仍经 finally 清理 MDC（防泄漏）
        assertThat(chain.userIds).containsExactly("99");
        assertThat(org.slf4j.MDC.get(MdcUserContextFilter.MDC_USER_ID)).isNull();
        assertThat(org.slf4j.MDC.get(MdcUserContextFilter.MDC_TENANT_ID)).isNull();
    }

    @Test
    void partialContext_onlyUserIdWhenTenantNull() throws Exception {
        // tenantId 为 null（理论场景）-> 仅写 userId、不写 tenantId
        UserContextHolder.set(userContext(5L, null));
        CapturingChain chain = new CapturingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(chain.userIds).containsExactly("5");
        assertThat(chain.tenantIds).containsExactly((String) null);
        assertThat(org.slf4j.MDC.get(MdcUserContextFilter.MDC_USER_ID)).isNull();
    }
}
