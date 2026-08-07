package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysApi;
import java.time.Instant;

/**
 * sys_api 响应 VO（§8 开放接口目录，全局共享、由 {@code @OpenApi} 扫描入库）。供应用授权矩阵 UI 勾选。
 */
public record SysApiVo(Long id, String apiName, String path, String method, String apiVersion,
                       String scope, String category, Integer status, Integer deprecated,
                       String sunset, Instant createTime) {

    public static SysApiVo from(SysApi a) {
        return new SysApiVo(a.getId(), a.getApiName(), a.getPath(), a.getMethod(), a.getApiVersion(),
                a.getScope(), a.getCategory(), a.getStatus(), a.getDeprecated(), a.getSunset(),
                a.getCreateTime());
    }
}
