package com.cherry.system.openapi;

import com.cherry.framework.api.AppCredential;
import com.cherry.framework.api.AppCredentialPort;
import com.cherry.framework.api.TenantContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 开放接口凭证端口实现（P5 -> cherry-system，§3.3/§6.4）。
 *
 * <p>{@link #lookup} 跨租户（app_key 全局唯一、{@code runCrossTenant}）经 {@link AppCredentialLoader} 取
 * <b>含密文</b>的缓存记录 -> 瞬时 AES-GCM 解密 app_secret 为明文（{@link AppCredential#withDecryptedSecret}）
 * 返回。明文不入缓存（密钥轮换即时性，§3.3）。
 *
 * <p>{@code framework-openapi} 编译期只依赖 {@link AppCredentialPort} 端口、不依赖本类（§3.2 ArchUnit）；
 * 运行期经 @ConditionalOnMissingBean 取本实现注入。
 */
@Component
public class AppCredentialPortImpl implements AppCredentialPort {

    private final AppCredentialLoader loader;
    private final AppSecretCryptoService crypto;

    public AppCredentialPortImpl(AppCredentialLoader loader, AppSecretCryptoService crypto) {
        this.loader = loader;
        this.crypto = crypto;
    }

    @Override
    public Optional<AppCredential> lookup(String appKey) {
        // 跨租户查（app_key 全局唯一，§6.4 runCrossTenant）
        AppCredential cached = TenantContextHolder.runCrossTenant(() -> loader.load(appKey));
        if (cached == null) {
            return Optional.empty();
        }
        // 瞬时解密 app_secret（明文不入缓存，§3.3）
        int keyVersion = cached.appSecretKeyVersion() == null ? 1 : cached.appSecretKeyVersion();
        String plainSecret = crypto.decrypt(cached.appSecret(), keyVersion);
        return Optional.of(cached.withDecryptedSecret(plainSecret));
    }
}
