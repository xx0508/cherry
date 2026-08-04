package com.cherry.spike.dto;

/**
 * P0 验证用 DTO（MapStruct 映射目标，record）。
 */
public record SpikeDto(Long id, String name, String value, Long tenantId) {
}
