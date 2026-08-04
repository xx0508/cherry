package com.cherry.framework.core.audit;

import com.cherry.common.constant.SecurityConstants;
import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.core.entity.BaseEntity;
import com.mybatisflex.annotation.UpdateListener;

import java.time.Instant;

/**
 * 审计更新监听器（P0 -> core，§5.1）。注册到 BaseEntity + BaseAuditEntity。
 *
 * <p>每次更新刷新 updateTime=now(UTC)、updateBy=当前用户（BaseEntity）。
 * BaseAuditEntity 写一次（无 update_by/update_time 字段，如 sys_token.revoked 更新），onUpdate 无操作。
 */
public class AuditUpdateListener implements UpdateListener {

    private final CurrentUserProvider currentUserProvider;

    public AuditUpdateListener(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    @Override
    public void onUpdate(Object entity) {
        if (entity instanceof BaseEntity be) {
            be.setUpdateTime(Instant.now());
            be.setUpdateBy(resolveUserId());
        }
        // BaseAuditEntity：无 update 字段，写一次语义，忽略
    }

    private Long resolveUserId() {
        UserContext uc = currentUserProvider.current();
        return (uc != null && uc.userId() != null) ? uc.userId() : SecurityConstants.SYSTEM_USER_ID;
    }
}
