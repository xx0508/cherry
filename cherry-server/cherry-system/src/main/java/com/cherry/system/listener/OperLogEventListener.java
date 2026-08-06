package com.cherry.system.listener;

import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.log.OperLogEvent;
import com.cherry.system.domain.SysOperLog;
import com.cherry.system.mapper.SysOperLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 操作日志监听器（§3 framework-log / §16，P4）。接收 {@link OperLogEvent} 异步落库 {@code sys_oper_log}。
 *
 * <p>§16 不变量：落库前从事件自携带上下文重建 {@code TenantContextHolder}（{@code runAsTenant}）+
 * {@code UserContextHolder}（真实操作者 userId -> {@code create_by}）、finally 清理；否则 {@code create_by} 落系统、
 * {@code tenant_id} 落哨兵被拒。不依赖 {@code @Async} 隐式传播（脆弱，§3）。
 *
 * <p>best-effort：异常吞掉记日志、不影响业务（§3 framework-log）；{@code oper_id/create_by/create_time/tenant_id}
 * 由 Flex 雪花/审计 listener/TenantFactory 填，{@code oper_time} 由 producer 填。
 */
@Component
public class OperLogEventListener {

    private static final Logger log = LoggerFactory.getLogger(OperLogEventListener.class);

    private final SysOperLogMapper operLogMapper;

    public OperLogEventListener(SysOperLogMapper operLogMapper) {
        this.operLogMapper = operLogMapper;
    }

    @Async
    @EventListener
    public void onOperLog(OperLogEvent event) {
        if (event.tenantId() == null) {
            // oper_log 为 per-tenant 表、须 tenant_id；authenticated @Log 端点操作者恒有租户，null 为异常路径
            log.warn("OperLogEvent tenantId null, skip persist: method={}", event.method());
            return;
        }
        UserContext uc = new UserContext(event.userId(), event.tenantId(), event.username(), event.deptId(),
                Set.of(), UserContext.DATA_SCOPE_ALL, Set.of(), Set.of(), false);
        UserContext prev = UserContextHolder.get();
        UserContextHolder.set(uc);   // create_by=真实操作者（§16）
        try {
            TenantContextHolder.runAsTenant(event.tenantId(), () -> operLogMapper.insert(map(event)));
        } catch (Exception e) {
            // best-effort：审计日志失败不影响业务（§3 framework-log）
            log.warn("sys_oper_log persist failed (best-effort): {}", e.getMessage());
        } finally {
            if (prev != null) {
                UserContextHolder.set(prev);
            } else {
                UserContextHolder.clear();
            }
        }
    }

    private SysOperLog map(OperLogEvent e) {
        SysOperLog l = new SysOperLog();
        l.setTitle(e.title());
        l.setBusinessType(e.businessType());
        l.setBusinessId(e.businessId());
        l.setMethod(e.method());
        l.setRequestMethod(e.requestMethod());
        l.setOperUrl(e.operUrl());
        l.setOperIp(e.operIp());
        l.setOperLocation(e.operLocation());
        l.setOperParam(e.operParam());
        l.setJsonResult(e.jsonResult());
        l.setStatus(e.status());
        l.setErrorMsg(e.errorMsg());
        l.setCostTime(e.costTime());
        l.setOperTime(e.operTime());
        l.setOperName(e.operName());
        return l;
    }
}
