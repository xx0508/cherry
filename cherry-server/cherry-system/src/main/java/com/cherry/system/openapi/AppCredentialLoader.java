package com.cherry.system.openapi;

import com.cherry.common.constant.CacheConstants;
import com.cherry.framework.api.AppCredential;
import com.cherry.system.domain.SysApp;
import com.cherry.system.mapper.SysAppMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import static com.cherry.system.domain.table.SysAppTableDef.SYS_APP;

/**
 * app 凭证缓存加载器（P5 -> cherry-system，§3.3/§6.4）。
 *
 * <p>独立 bean 使 {@code @Cacheable} 代理生效（避 AppCredentialPortImpl 自调用绕过缓存）。{@code @Cacheable}
 * 缓存含<b>密文</b> {@code app_secret} 的 {@link AppCredential} 记录（TTL 10min、非 local-only，§3.3）；
 * 明文仅 {@link AppCredentialPortImpl#lookup} 瞬时解密、不入缓存（密钥轮换即时性）。
 *
 * <p>调用方（{@link AppCredentialPortImpl}）须在 {@code TenantContextHolder.runCrossTenant()} 下调用
 * （app_key 全局唯一、跨租户查 sys_app，§6.4）。
 */
@Component
public class AppCredentialLoader {

    private final SysAppMapper sysAppMapper;

    public AppCredentialLoader(SysAppMapper sysAppMapper) {
        this.sysAppMapper = sysAppMapper;
    }

    /**
     * 按 app_key 取 app 凭证（密文记录、缓存）。
     *
     * @return 含密文 app_secret 的 AppCredential；停用/不存在返 null（不缓存 null 防穿透）
     */
    @Cacheable(value = CacheConstants.OPENAPI_CREDENTIAL, key = "#appKey", unless = "#result == null")
    public AppCredential load(String appKey) {
        SysApp app = sysAppMapper.selectOneByQuery(
                QueryWrapper.create().where(SYS_APP.APP_KEY.eq(appKey)));
        if (app == null) {
            return null;
        }
        return new AppCredential(
                app.getId(),
                app.getTenantId(),
                app.getAppSecret(),            // 密文（at-rest AES-GCM）
                app.getAppSecretKeyVersion(),
                app.getStatus(),
                app.getRateQps(),
                app.getRateDay());
    }

    /** 驱逐 app 凭证缓存（app_secret 轮换/app 更新须即停用旧 secret，§3.3 非 local-only 跨实例即时） */
    @CacheEvict(value = CacheConstants.OPENAPI_CREDENTIAL, key = "#appKey")
    public void evict(String appKey) {
        // 纯驱逐：@CacheEvict 清 openapi:credential::{appKey}
    }
}
