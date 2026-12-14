package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmQuickPreset;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;

import java.util.List;

/**
 * 快捷一次性质控：预设维护 + 一键发起。
 *
 * @author coffee
 */
public interface IQcmQuickPresetService {
    List<QcmQuickPreset> selectAll(boolean enabledOnly);
    QcmQuickPreset selectById(Long id);
    Long create(QcmQuickPreset preset, String operator);
    void update(QcmQuickPreset preset, String operator);
    void deleteById(Long id);
    /** 按预设一键发起（预设参数经与计划/SDK 同源校验后组装执行请求；发起后流程与「执行一次」完全一致） */
    BatchResult execute(Long presetId, List<String> instruments, String operator);
}
