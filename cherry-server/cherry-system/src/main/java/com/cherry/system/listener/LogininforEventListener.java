package com.cherry.system.listener;

import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.log.LogininforEvent;
import com.cherry.system.domain.SysLogininfor;
import com.cherry.system.mapper.SysLogininforMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 登录日志监听器（§3 framework-log / §16，P4）。接收 {@link LogininforEvent} 异步落库 {@code sys_logininfor}。
 *
 * <p>{@code create_by} 取值依上下文（§5.2）：login/refresh permitAll -> event.userId()=null ->
 * {@code AuditInsertListener.resolveUserId} 落 {@code SYSTEM_USER_ID}（不泄露用户存在性）；logout authenticated ->
 * event.userId()=真实 user_id -> create_by=真实操作者。从事件重建 {@code UserContextHolder}（§16 不依赖隐式传播）。
 *
 * <p>{@code tenant_id}：{@code runAsTenant(event.tenantId)} 让 TenantFactory 填（per-tenant、§5.2），finally 清理。
 * 「操作者」由 {@code userName} 列承载（含失败/不存在尝试）。best-effort：异常吞掉记日志。
 */
@Component
public class LogininforEventListener {

    private static final Logger log = LoggerFactory.getLogger(LogininforEventListener.class);

    private final SysLogininforMapper logininforMapper;

    public LogininforEventListener(SysLogininforMapper logininforMapper) {
        this.logininforMapper = logininforMapper;
    }

    @Async
    @EventListener
    public void onLogininfor(LogininforEvent event) {
        if (event.tenantId() == null) {
            // logininfor 为 per-tenant 表、须 tenant_id；login 流程 tenant 解析后恒非 null
            log.warn("LogininforEvent tenantId null, skip persist: userName={}", event.userName());
            return;
        }
        // userId=null(login/refresh) -> resolveUserId 落 SYSTEM_USER_ID；非 null(logout) -> 真实操作者（§5.2）
        UserContext uc = new UserContext(event.userId(), event.tenantId(), event.userName(), null,
                Set.of(), UserContext.DATA_SCOPE_ALL, Set.of(), Set.of(), false);
        UserContext prev = UserContextHolder.get();
        UserContextHolder.set(uc);
        try {
            TenantContextHolder.runAsTenant(event.tenantId(), () -> logininforMapper.insert(map(event)));
        } catch (Exception e) {
            // best-effort：登录日志失败不影响登录主流程（§3 framework-log）
            log.warn("sys_logininfor persist failed (best-effort): {}", e.getMessage());
        } finally {
            if (prev != null) {
                UserContextHolder.set(prev);
            } else {
                UserContextHolder.clear();
            }
        }
    }

    private SysLogininfor map(LogininforEvent e) {
        SysLogininfor l = new SysLogininfor();
        l.setUserName(e.userName());
        l.setIpaddr(e.ipaddr());
        l.setLoginLocation(e.loginLocation());
        l.setBrowser(e.browser());
        l.setOs(e.os());
        l.setStatus(e.status());
        l.setMsg(e.msg());
        l.setLoginTime(e.loginTime());
        return l;
    }
}
