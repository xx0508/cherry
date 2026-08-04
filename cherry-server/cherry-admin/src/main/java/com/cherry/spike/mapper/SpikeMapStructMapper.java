package com.cherry.spike.mapper;

import com.cherry.spike.domain.SpikeEntity;
import com.cherry.spike.dto.SpikeDto;
import org.mapstruct.Mapper;

/**
 * P0 验证用 MapStruct mapper（验证 APT 生成 impl + 与 Lombok/Flex-processor 共存，§1/§14）。
 * {@code defaultComponentModel=spring}（父 POM compilerArgs）-> 生成 Spring bean。
 */
@Mapper
public interface SpikeMapStructMapper {

    SpikeDto toDto(SpikeEntity entity);

    SpikeEntity toEntity(SpikeDto dto);
}
