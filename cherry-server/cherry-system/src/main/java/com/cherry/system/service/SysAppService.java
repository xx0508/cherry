package com.cherry.system.service;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.system.domain.SysApi;
import com.cherry.system.domain.SysApp;
import com.cherry.system.domain.SysAppApi;
import com.cherry.system.domain.vo.AppCreatedVo;
import com.cherry.system.mapper.SysApiMapper;
import com.cherry.system.mapper.SysAppApiMapper;
import com.cherry.system.mapper.SysAppMapper;
import com.cherry.system.openapi.AppSecretCryptoService;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.cherry.system.domain.table.SysApiTableDef.SYS_API;
import static com.cherry.system.domain.table.SysAppApiTableDef.SYS_APP_API;
import static com.cherry.system.domain.table.SysAppTableDef.SYS_APP;

/**
 * 开放接口应用管理服务（§5.2/§6.4/§8 {@code system:app:*}）。{@code sys_app} 按租户隔离（BaseTenantEntity），
 * {@code app_key} 全局唯一例外（跨租户解析）；{@code sys_app_api} 授权矩阵按租户隔离。
 *
 * <p>**app_secret 安全口径（§3.3/§6.4/§10.2）**：HMAC 签名需明文重算，故 at-rest 用 AES-GCM 可逆加密（非哈希）；
 * 明文仅创建/重置时一次性回显、不缓存不入日志；列表/详情永不返回密文/明文。密钥经
 * {@code cherry.security.app-secret-aes-keys}（env 注入、零硬编码）按版本选解密。
 *
 * <p>**授权矩阵租户口径**：{@code sys_app_api} 属 app 归属租户；assign/load 经 {@code runAsTenant(app.tenantId)}
 * 确保 matrix 行 tenant_id 正确（超管跨租户操作目标 app 的租户、非请求方租户）。
 *
 * <p>P3「查后改」（§5.4）：点操作 update/delete/resetSecret 经 {@code loadById} 前置载入（不存在->404）。
 */
@Service
public class SysAppService {

    /** sys_app 可排序字段白名单（§8） */
    public static final Set<String> SORTABLE_COLUMNS = Set.of("app_key", "create_time");

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SysAppMapper appMapper;
    private final SysApiMapper apiMapper;
    private final SysAppApiMapper appApiMapper;
    private final AppSecretCryptoService crypto;

    public SysAppService(SysAppMapper appMapper, SysApiMapper apiMapper, SysAppApiMapper appApiMapper,
                         AppSecretCryptoService crypto) {
        this.appMapper = appMapper;
        this.apiMapper = apiMapper;
        this.appApiMapper = appApiMapper;
        this.crypto = crypto;
    }

    /** 分页列表（§8；排序白名单、非法抛 400 不降级） */
    public Page<SysApp> selectPage(PageQuery pq, String appName, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (appName != null && !appName.isBlank()) {
            qw.and(SYS_APP.APP_NAME.like(appName));
        }
        if (status != null) {
            qw.and(SYS_APP.STATUS.eq(status));
        }
        QueryColumn sortCol = resolveSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_APP.CREATE_TIME.desc());
        }
        return appMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；按请求租户上下文过滤、不存在/越权->null） */
    public SysApp loadById(Long id) {
        if (id == null) {
            return null;
        }
        return appMapper.selectOneByQuery(QueryWrapper.create().where(SYS_APP.ID.eq(id)));
    }

    /**
     * 新增应用：生成 app_key（全局唯一）+ app_secret 明文 -> AES-GCM 加密落库。tenant_id 由 Flex 覆写
     * （正常 admin）/超管显式置（body tenantId，§5.1）。**明文仅此回显一次**（§6.4）。
     */
    public AppCreatedVo insert(Long tenantId, String appName, Integer rateQps, Long rateDay) {
        if (appName == null || appName.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.app-name-required");
        }
        Integer keyVersion = crypto.latestKeyVersion();
        if (keyVersion == null) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "error.app-secret-key-missing");
        }
        String appKey = generateAppKey();
        String plainSecret = generateSecret();
        SysApp app = new SysApp();
        app.setTenantId(tenantId);
        app.setAppName(appName);
        app.setAppKey(appKey);
        app.setAppSecret(crypto.encrypt(plainSecret, keyVersion));
        app.setAppSecretKeyVersion(keyVersion);
        app.setStatus(0);
        app.setRateQps(rateQps);
        app.setRateDay(rateDay);
        appMapper.insert(app);
        return new AppCreatedVo(app.getId(), appKey, plainSecret);
    }

    /** 更新（查后改，§5.4）：仅可变业务字段（appKey/appSecret 不经此改、各走子操作）。404 if null、409 if 0。 */
    public void update(Long id, String appName, Integer status, Integer rateQps, Long rateDay) {
        SysApp app = loadById(id);
        if (app == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app");
        }
        if (appName != null) app.setAppName(appName);
        if (status != null) app.setStatus(status);
        app.setRateQps(rateQps);
        app.setRateDay(rateDay);
        if (appMapper.update(app) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /** 删除（查后改，§5.4）：载入（404）-> 清授权矩阵 -> 软删。 */
    @Transactional
    public void delete(Long id) {
        SysApp app = loadById(id);
        if (app == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app");
        }
        TenantContextHolder.<Void>runAsTenant(app.getTenantId(), () -> {
            appApiMapper.deleteByQuery(QueryWrapper.create().where(SYS_APP_API.APP_ID.eq(id)));
            return null;
        });
        appMapper.deleteById(id);
    }

    /**
     * 重置 app_secret：生成新明文 -> AES-GCM 加密覆写。**明文仅此回显一次**（§6.4）。
     * 旧密文随之失效（HMAC 校验用新明文、旧密钥不可逆取，§3.3）。
     */
    public AppCreatedVo resetSecret(Long id) {
        SysApp app = loadById(id);
        if (app == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app");
        }
        Integer keyVersion = crypto.latestKeyVersion();
        if (keyVersion == null) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "error.app-secret-key-missing");
        }
        String plainSecret = generateSecret();
        app.setAppSecret(crypto.encrypt(plainSecret, keyVersion));
        app.setAppSecretKeyVersion(keyVersion);
        if (appMapper.update(app) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
        return new AppCreatedVo(app.getId(), app.getAppKey(), plainSecret);
    }

    // ---------------- 授权矩阵（sys_app_api） ----------------

    /** 开放接口目录（全局共享 sys_api，供授权矩阵勾选；§8）。 */
    public List<SysApi> listApis() {
        return apiMapper.selectListByQuery(
                QueryWrapper.create()
                        .orderBy(SYS_API.API_VERSION.asc())
                        .orderBy(SYS_API.PATH.asc()));
    }

    /** 应用已授权 api_id 集（runAsTenant(app.tenantId)，确保跨租户口径正确）。 */
    public List<Long> loadAuthApiIds(Long appId) {
        SysApp app = loadById(appId);
        if (app == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app");
        }
        return TenantContextHolder.runAsTenant(app.getTenantId(), () ->
                appApiMapper.selectListByQuery(
                                QueryWrapper.create()
                                        .select(SYS_APP_API.API_ID)
                                        .where(SYS_APP_API.APP_ID.eq(appId)))
                        .stream()
                        .map(SysAppApi::getApiId)
                        .toList());
    }

    /** 全量替换应用授权矩阵（runAsTenant(app.tenantId) 删旧插新；§8）。 */
    @Transactional
    public void assignAuth(Long appId, List<Long> apiIds) {
        SysApp app = loadById(appId);
        if (app == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app");
        }
        TenantContextHolder.<Void>runAsTenant(app.getTenantId(), () -> {
            appApiMapper.deleteByQuery(QueryWrapper.create().where(SYS_APP_API.APP_ID.eq(appId)));
            if (apiIds != null) {
                for (Long apiId : apiIds) {
                    SysAppApi rel = new SysAppApi();
                    rel.setAppId(appId);
                    rel.setApiId(apiId);
                    appApiMapper.insert(rel);
                }
            }
            return null;
        });
    }

    // ---------------- internals ----------------

    /** app_key：{@code ak_} + base64url(16B)（全局唯一、caller 侧凭证，§6.4） */
    private static String generateAppKey() {
        byte[] buf = new byte[16];
        RANDOM.nextBytes(buf);
        return "ak_" + Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    /** app_secret：base64url(32B) 明文（HMAC 签名密钥、≥256bit，§6.4） */
    private static String generateSecret() {
        byte[] buf = new byte[32];
        RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private QueryColumn resolveSortColumn(PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "app_key" -> SYS_APP.APP_KEY;
            case "create_time" -> SYS_APP.CREATE_TIME;
            default -> null;
        };
    }
}
