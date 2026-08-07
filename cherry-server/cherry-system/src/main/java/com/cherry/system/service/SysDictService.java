package com.cherry.system.service;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.system.domain.SysDictData;
import com.cherry.system.domain.SysDictType;
import com.cherry.system.mapper.SysDictDataMapper;
import com.cherry.system.mapper.SysDictTypeMapper;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

import static com.cherry.system.domain.table.SysDictDataTableDef.SYS_DICT_DATA;
import static com.cherry.system.domain.table.SysDictTypeTableDef.SYS_DICT_TYPE;

/**
 * 字典服务（§5.2/§8 {@code system:dict:*}）。{@code sys_dict_type/sys_dict_data} 全局共享（无 tenant_id，
 * extends BaseEntity），CRUD 不涉租户/数据范围隔离（在 {@code DataScopeTables.EXCLUDED}，§5.4）。
 *
 * <p>**缓存（§4.1/§10.2）**：字典数据按 {@code dict_type} 经 {@code @Cacheable("dict")} 缓存（local-only Caffeine）；
 * 任一 type/data 变更 {@code @CacheEvict(allEntries=true)} 即时驱逐本实例，{@code refreshCache} 供手动强制驱逐
 * （跨实例至 TTL 收敛）。dict/config 为 UX 级最终一致（展示类参考数据，§10.2）。
 *
 * <p>P3「查后改」（§13）：点操作 update/delete 经 {@code loadXxxById} 前置 {@code selectOneByQuery(WHERE id)}
 * 载入（不存在->null->404）再 {@code update/delete WHERE id}。全局表无 tenant 过滤、亦无 dept 范围。
 */
@Service
public class SysDictService {

    /** sys_dict_type 可排序字段白名单（§8） */
    public static final java.util.Set<String> TYPE_SORTABLE_COLUMNS =
            java.util.Set.of("dict_type", "create_time");

    /** sys_dict_data 可排序字段白名单（§8） */
    public static final java.util.Set<String> DATA_SORTABLE_COLUMNS =
            java.util.Set.of("dict_sort", "create_time");

    private final SysDictTypeMapper typeMapper;
    private final SysDictDataMapper dataMapper;

    public SysDictService(SysDictTypeMapper typeMapper, SysDictDataMapper dataMapper) {
        this.typeMapper = typeMapper;
        this.dataMapper = dataMapper;
    }

    // ---------------- 字典类型（§8 system:dict:*） ----------------

    /** 分页列表（§8；排序白名单、非法抛 400 不降级） */
    public Page<SysDictType> selectTypePage(PageQuery pq, String dictName, String dictType, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (dictName != null && !dictName.isBlank()) {
            qw.and(SYS_DICT_TYPE.DICT_NAME.like(dictName));
        }
        if (dictType != null && !dictType.isBlank()) {
            qw.and(SYS_DICT_TYPE.DICT_TYPE.like(dictType));
        }
        if (status != null) {
            qw.and(SYS_DICT_TYPE.STATUS.eq(status));
        }
        QueryColumn sortCol = resolveTypeSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_DICT_TYPE.CREATE_TIME.desc());
        }
        return typeMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；不存在->null->404） */
    public SysDictType loadTypeById(Long id) {
        if (id == null) {
            return null;
        }
        return typeMapper.selectOneByQuery(QueryWrapper.create().where(SYS_DICT_TYPE.ID.eq(id)));
    }

    /** 新增字典类型（全局表；create_by 由 AuditListener 填，§5.1） */
    @CacheEvict(value = "dict", allEntries = true)
    public Long insertType(SysDictType type) {
        if (type.getStatus() == null) type.setStatus(0);
        typeMapper.insert(type);
        return type.getId();
    }

    /** 更新（查后改，§5.4）：载入（404 if null）-> 应用可变字段 -> update WHERE id + version（409 if 0） */
    @CacheEvict(value = "dict", allEntries = true)
    public void updateType(Long id, String dictName, String dictType, Integer status) {
        SysDictType type = loadTypeById(id);
        if (type == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dict-type");
        }
        if (dictName != null) type.setDictName(dictName);
        if (dictType != null) type.setDictType(dictType);
        if (status != null) type.setStatus(status);
        if (typeMapper.update(type) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /**
     * 删除字典类型（查后改，§5.4）：载入（404 if null）-> 级联软删其 dict_data -> 软删类型。
     * dict_data 软删后引用失效（{@code selectDataByType} 缓存已驱逐，§5.4）。
     */
    @CacheEvict(value = "dict", allEntries = true)
    public void deleteType(Long id) {
        SysDictType type = loadTypeById(id);
        if (type == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dict-type");
        }
        dataMapper.deleteByQuery(QueryWrapper.create().where(SYS_DICT_DATA.DICT_TYPE.eq(type.getDictType())));
        typeMapper.deleteById(id);
    }

    // ---------------- 字典数据（§8 system:dict:*） ----------------

    /** 分页列表（§8；排序白名单、非法抛 400 不降级；默认按 dict_sort 升序） */
    public Page<SysDictData> selectDataPage(PageQuery pq, String dictType, String dictLabel, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (dictType != null && !dictType.isBlank()) {
            qw.and(SYS_DICT_DATA.DICT_TYPE.eq(dictType));
        }
        if (dictLabel != null && !dictLabel.isBlank()) {
            qw.and(SYS_DICT_DATA.DICT_LABEL.like(dictLabel));
        }
        if (status != null) {
            qw.and(SYS_DICT_DATA.STATUS.eq(status));
        }
        QueryColumn sortCol = resolveDataSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_DICT_DATA.DICT_SORT.asc());
        }
        return dataMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；不存在->null->404） */
    public SysDictData loadDataById(Long id) {
        if (id == null) {
            return null;
        }
        return dataMapper.selectOneByQuery(QueryWrapper.create().where(SYS_DICT_DATA.ID.eq(id)));
    }

    /**
     * 按 {@code dict_type} 取启用字典数据（参考数据查询，前端下拉用，§8）。
     * **缓存**（§4.1/§10.2）：{@code @Cacheable("dict", key=#dictType)}，按 dict_type 索引；
     * 仅取 status=0（启用），按 dict_sort 升序。变更经 {@code @CacheEvict} 即时驱逐本实例。
     */
    @Cacheable(value = "dict", key = "#dictType")
    public List<SysDictData> selectDataByType(String dictType) {
        if (dictType == null || dictType.isBlank()) {
            return List.of();
        }
        return dataMapper.selectListByQuery(QueryWrapper.create()
                .where(SYS_DICT_DATA.DICT_TYPE.eq(dictType))
                .and(SYS_DICT_DATA.STATUS.eq(0))
                .orderBy(SYS_DICT_DATA.DICT_SORT.asc()));
    }

    /** 新增字典数据（全局表；create_by 由 AuditListener 填，§5.1） */
    @CacheEvict(value = "dict", allEntries = true)
    public Long insertData(SysDictData data) {
        if (data.getDictSort() == null) data.setDictSort(0);
        if (data.getIsDefault() == null) data.setIsDefault(0);
        if (data.getStatus() == null) data.setStatus(0);
        dataMapper.insert(data);
        return data.getId();
    }

    /** 更新（查后改，§5.4）：载入（404 if null）-> 应用可变字段 -> update WHERE id + version（409 if 0） */
    @CacheEvict(value = "dict", allEntries = true)
    public void updateData(Long id, Integer dictSort, String dictLabel, String dictValue, String dictType,
                           String cssClass, String listClass, Integer isDefault, Integer status) {
        SysDictData data = loadDataById(id);
        if (data == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dict-data");
        }
        if (dictSort != null) data.setDictSort(dictSort);
        if (dictLabel != null) data.setDictLabel(dictLabel);
        if (dictValue != null) data.setDictValue(dictValue);
        if (dictType != null) data.setDictType(dictType);
        if (cssClass != null) data.setCssClass(cssClass);
        if (listClass != null) data.setListClass(listClass);
        if (isDefault != null) data.setIsDefault(isDefault);
        if (status != null) data.setStatus(status);
        if (dataMapper.update(data) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /** 删除（查后改，§5.4）：载入（404 if null）-> 软删 */
    @CacheEvict(value = "dict", allEntries = true)
    public void deleteData(Long id) {
        SysDictData data = loadDataById(id);
        if (data == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dict-data");
        }
        dataMapper.deleteById(id);
    }

    // ---------------- 缓存刷新（§8 refreshCache） ----------------

    /** 手动强制驱逐字典缓存（跨实例至 TTL 收敛，§10.2）。变更已即时驱逐，此为兜底/批量场景入口。 */
    @CacheEvict(value = "dict", allEntries = true)
    public void refreshCache() {
        // 纯驱逐：@CacheEvict(allEntries=true) 清空 "dict" 命名缓存（§4.1/§10.2）
    }

    // ---------------- internals ----------------

    private QueryColumn resolveTypeSortColumn(PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "dict_type" -> SYS_DICT_TYPE.DICT_TYPE;
            case "create_time" -> SYS_DICT_TYPE.CREATE_TIME;
            default -> null;
        };
    }

    private QueryColumn resolveDataSortColumn(PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "dict_sort" -> SYS_DICT_DATA.DICT_SORT;
            case "create_time" -> SYS_DICT_DATA.CREATE_TIME;
            default -> null;
        };
    }
}
