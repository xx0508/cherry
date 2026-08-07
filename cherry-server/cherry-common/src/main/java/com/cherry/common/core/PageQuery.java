package com.cherry.common.core;

import java.util.Locale;
import java.util.Set;

/**
 * 分页查询传输对象（§8）。纯 JDK 传输 DTO（common 不引 Flex，§3.1/§3.2）；service 层转 Flex {@code Page}。
 *
 * <p>经 query-param 绑定（无参构造 + setter）；缺省 {@code pageNum=1}、{@code pageSize=10}、{@code isAsc=asc}。
 *
 * <p>排序字段白名单（§8：{@code ORDER BY} 列名不可参数化，防 SQL 注入）：调用方经
 * {@link #validateOrderBy(Set)} 校验 {@code orderByColumn} ∈ 白名单，失配弃用排序（不抛、降级默认排序）。
 * {@code isAsc} 仅取 asc/desc 语义（非任意 SQL 片段），白名单校验通过后 service 拼装 {@code ORDER BY col ASC/DESC}。
 *
 * <p>页大小上限 500（防超大页 DoS，§6.3/§10.2）。
 */
public class PageQuery {

    private static final int DEFAULT_PAGE_NUM = 1;
    private static final int DEFAULT_PAGE_SIZE = 10;
    private static final int MAX_PAGE_SIZE = 500;

    private Integer pageNum = DEFAULT_PAGE_NUM;
    private Integer pageSize = DEFAULT_PAGE_SIZE;
    /** 排序字段（列名，须白名单校验；空=不排序） */
    private String orderByColumn;
    /** 排序方向 asc/desc */
    private String isAsc = "asc";

    public Integer getPageNum() {
        return pageNum;
    }

    public void setPageNum(Integer pageNum) {
        this.pageNum = pageNum;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }

    public String getOrderByColumn() {
        return orderByColumn;
    }

    public void setOrderByColumn(String orderByColumn) {
        this.orderByColumn = orderByColumn;
    }

    public String getIsAsc() {
        return isAsc;
    }

    public void setIsAsc(String isAsc) {
        this.isAsc = isAsc;
    }

    /** 规范化页码（>=1，缺省 1） */
    public int pageNum() {
        return pageNum == null || pageNum < 1 ? DEFAULT_PAGE_NUM : pageNum;
    }

    /** 规范化页大小（1..MAX，缺省 10；上限防超大页 DoS） */
    public int pageSize() {
        return pageSize == null || pageSize < 1 ? DEFAULT_PAGE_SIZE : Math.min(pageSize, MAX_PAGE_SIZE);
    }

    /** 是否有排序 */
    public boolean hasOrderBy() {
        return orderByColumn != null && !orderByColumn.isBlank();
    }

    /** 排序方向是否 desc（仅 asc/desc 二值，默认 asc） */
    public boolean isDesc() {
        return "desc".equalsIgnoreCase(isAsc);
    }

    /**
     * 校验排序字段白名单（§8）。失配返 false（调用方弃用排序、降级默认）。
     * 白名单为列名小写集合；{@code orderByColumn} 大小写不敏感比对。
     */
    public boolean validateOrderBy(Set<String> allowedColumns) {
        if (!hasOrderBy()) {
            return false;
        }
        if (allowedColumns == null || allowedColumns.isEmpty()) {
            return false;
        }
        return allowedColumns.contains(orderByColumn.trim().toLowerCase(Locale.ROOT));
    }
}
