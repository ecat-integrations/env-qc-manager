package com.ecat.integration.EnvQualityControlManagerIntegration.mapper;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmQuickPreset;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 快捷质控预设 Mapper（qcm_quick_preset）。
 *
 * @author coffee
 */
public interface QcmQuickPresetMapper {
    List<QcmQuickPreset> selectAll();
    QcmQuickPreset selectById(@Param("id") Long id);
    /** 唯一键命中行（parameter, qc_type）；无则 null */
    QcmQuickPreset selectByParameterAndQcType(@Param("parameter") String parameter, @Param("qcType") String qcType);
    int insert(QcmQuickPreset preset);
    int updateById(QcmQuickPreset preset);
    int deleteById(@Param("id") Long id);
}
