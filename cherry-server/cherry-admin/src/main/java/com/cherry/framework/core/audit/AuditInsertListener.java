package com.cherry.framework.core.audit;

import com.cherry.common.constant.SecurityConstants;
import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.core.entity.BaseAuditEntity;
import com.cherry.framework.core.entity.BaseEntity;
import com.mybatisflex.annotation.InsertListener;

import java.time.Instant;

/**
 * 审计插入监听器（P0 -> core，§5.1）。注册到 BaseEntity + BaseAuditEntity（双注册；后者非前者子类）。
 *
 * <p>填值策略（保留显式值，不覆 Flyway 种子/业务显式赋值）：
 * <ul>
 *   <li>BaseEntity：createTime/updateTime=now(UTC)、createBy/updateBy=当前用户(null->SYSTEM_USER_ID)</li>
 *   <li>BaseAuditEntity（写一次，无 update 字段）：createTime=now、createBy=当前用户</li>
 * </ul>
 * UTC 口径：Instant.now() 时间线 UTC，落库 BIGINSTANT/UTC DATETIME（§7 时区）。
 */
public class AuditInsertListener implements InsertListener {

    private final CurrentUserProvider currentUserProvider;

    public AuditInsertListener(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    @Override
    public void onInsert(Object entity) {
        if (entity instanceof BaseEntity be) {
            Instant now = Instant.now();
            if (be.getCreateTime() == null) be.setCreateTime(now);
            if (be.getUpdateTime() == null) be.setUpdateTime(now);
            Long uid = resolveUserId();
            if (be.getCreateBy() == null) be.setCreateBy(uid);
            if (be.getUpdateBy() == null) be.setUpdateBy(uid);
        } else if (entity instanceof BaseAuditEntity bae) {
            if (bae.getCreateTime() == null) bae.setCreateTime(Instant.now());
            if (bae.getCreateBy() == null) bae.setCreateBy(resolveUserId());
        }
    }

    private Long resolveUserId() {
        UserContext uc = currentUserProvider.current();
        return (uc != null && uc.userId() != null) ? uc.userId() : SecurityConstants.SYSTEM_USER_ID;
    }
}
