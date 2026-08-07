package com.cherry.system.service;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.system.domain.SysConfig;
import com.cherry.system.mapper.SysConfigMapper;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.Locale;

import static com.cherry.system.domain.table.SysConfigTableDef.SYS_CONFIG;

/**
 * 参数配置服务（§5.2/§8 {@code system:config:*}）。{@code sys_config} 全局共享（无 tenant_id，extends BaseEntity），
 * 仅业务可调项；密钥/infra/安全开关走 env（§10.2 边界）。CRUD 不涉租户/数据范围隔离（在 {@code DataScopeTables.EXCLUDED}，§5.4）。
 *
 * <p>**缓存（§4.1/§10.2）**：按 {@code config_key} 经 {@code @Cacheable("config")} 缓存值（local-only Caffeine）；
 * 任一变更 {@code @CacheEvict(allEntries=true)} 即时驱逐本实例，{@code refreshCache} 供手动强制驱逐（跨实例至 TTL 收敛）。
 *
 * <p>P3「查后改」（§13）：点操作 update/delete 经 {@code loadById} 前置载入（不存在->null->404）再 update/delete。
 */
@Service
public class SysConfigService {

    /** sys_config 可排序字段白名单（§8） */
    public static final java.util.Set<String> SORTABLE_COLUMNS =
            java.util.Set.of("config_key", "create_time");

    private final SysConfigMapper configMapper;

    public SysConfigService(SysConfigMapper configMapper) {
        this.configMapper = configMapper;
    }

    /** 分页列表（§8；排序白名单、非法抛 400 不降级） */
    public Page<SysConfig> selectPage(PageQuery pq, String configName, String configKey, Integer configType) {
        QueryWrapper qw = QueryWrapper.create();
        if (configName != null && !configName.isBlank()) {
            qw.and(SYS_CONFIG.CONFIG_NAME.like(configName));
        }
        if (configKey != null && !configKey.isBlank()) {
            qw.and(SYS_CONFIG.CONFIG_KEY.like(configKey));
        }
        if (configType != null) {
            qw.and(SYS_CONFIG.CONFIG_TYPE.eq(configType));
        }
        QueryColumn sortCol = resolveSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_CONFIG.CREATE_TIME.desc());
        }
        return configMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；不存在->null->404） */
    public SysConfig loadById(Long id) {
        if (id == null) {
            return null;
        }
        return configMapper.selectOneByQuery(QueryWrapper.create().where(SYS_CONFIG.ID.eq(id)));
    }

    /**
     * 按 {@code config_key} 取参数值（运行时业务可调项查询，§8/§10.2）。
     * **缓存**（§4.1）：{@code @Cacheable("config", key=#configKey)} 索引值；未找到返 {@code null}（不缓存 null，
     * 避免穿透占位；调用方按 null 处理缺失项）。变更经 {@code @CacheEvict} 即时驱逐本实例。
     */
    @Cacheable(value = "config", key = "#configKey", unless = "#result == null")
    public String selectValueByKey(String configKey) {
        if (configKey == null || configKey.isBlank()) {
            return null;
        }
        SysConfig config = configMapper.selectOneByQuery(
                QueryWrapper.create().where(SYS_CONFIG.CONFIG_KEY.eq(configKey)));
        return config == null ? null : config.getConfigValue();
    }

    /** 新增（全局表；create_by 由 AuditListener 填，§5.1） */
    @CacheEvict(value = "config", allEntries = true)
    public Long insert(SysConfig config) {
        if (config.getConfigType() == null) config.setConfigType(0);
        configMapper.insert(config);
        return config.getId();
    }

    /** 更新（查后改，§5.4）：载入（404 if null）-> 应用可变字段 -> update WHERE id + version（409 if 0） */
    @CacheEvict(value = "config", allEntries = true)
    public void update(Long id, String configName, String configKey, String configValue, Integer configType) {
        SysConfig config = loadById(id);
        if (config == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.config");
        }
        if (configName != null) config.setConfigName(configName);
        if (configKey != null) config.setConfigKey(configKey);
        if (configValue != null) config.setConfigValue(configValue);
        if (configType != null) config.setConfigType(configType);
        if (configMapper.update(config) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /** 删除（查后改，§5.4）：载入（404 if null）-> 软删 */
    @CacheEvict(value = "config", allEntries = true)
    public void delete(Long id) {
        SysConfig config = loadById(id);
        if (config == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.config");
        }
        configMapper.deleteById(id);
    }

    // ---------------- 缓存刷新（§8 refreshCache） ----------------

    /** 手动强制驱逐参数缓存（跨实例至 TTL 收敛，§10.2）。变更已即时驱逐，此为兜底/批量场景入口。 */
    @CacheEvict(value = "config", allEntries = true)
    public void refreshCache() {
        // 纯驱逐：@CacheEvict(allEntries=true) 清空 "config" 命名缓存（§4.1/§10.2）
    }

    // ---------------- internals ----------------

    private QueryColumn resolveSortColumn(PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "config_key" -> SYS_CONFIG.CONFIG_KEY;
            case "create_time" -> SYS_CONFIG.CREATE_TIME;
            default -> null;
        };
    }
}
