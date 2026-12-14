package com.ecat.integration.EnvQualityControlManagerIntegration.service.impl;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmPlan;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmQuickPreset;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmQuickPresetMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto.PlanSaveDto;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmQuickPresetService;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.PlanParamValidator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.PlanRequestAssembler;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.QcmExecutionOrchestrator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.QcExecutionRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 快捷一次性质控实现：预设 CRUD + 一键发起。发起经 {@link PlanParamValidator#validateExecutionParams}
 * 与计划/SDK 同源校验，再由 {@link PlanRequestAssembler} 同一组装链产执行请求——流程、日志、记录
 * 与原「执行一次」完全一致，仅 task_type 落 QUICK 以便区分。
 *
 * @author coffee
 */
@Service
@RequiredArgsConstructor
public class QcmQuickPresetServiceImpl implements IQcmQuickPresetService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<List<String>>() { };
    private static final TypeReference<List<Float>> FLOAT_LIST = new TypeReference<List<Float>>() { };
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<Map<String, Object>>() { };

    private final QcmQuickPresetMapper presetMapper;
    private final PlanParamValidator validator;
    private final QcmExecutionOrchestrator orchestrator;

    @Override
    public List<QcmQuickPreset> selectAll(boolean enabledOnly) {
        List<QcmQuickPreset> all = presetMapper.selectAll();
        if (!enabledOnly) {
            return all;
        }
        List<QcmQuickPreset> enabled = new ArrayList<>();
        for (QcmQuickPreset p : all) {
            if (p.getEnabled() != null && p.getEnabled() == 1) {
                enabled.add(p);
            }
        }
        return enabled;
    }

    @Override
    public QcmQuickPreset selectById(Long id) {
        return presetMapper.selectById(id);
    }

    @Override
    @Transactional
    public Long create(QcmQuickPreset preset, String operator) {
        normalizeAndValidateUniqueness(preset, null);
        validateParams(preset, settleInstruments(preset,
                parse(preset.getInstruments(), STRING_LIST, "instruments"), null));
        preset.setCreateBy(operator);
        preset.setUpdateBy(operator);
        presetMapper.insert(preset);
        return preset.getId();
    }

    @Override
    @Transactional
    public void update(QcmQuickPreset preset, String operator) {
        QcmQuickPreset current = presetMapper.selectById(preset.getId());
        if (current == null) {
            throw new IllegalArgumentException("预设不存在: id=" + preset.getId());
        }
        normalizeAndValidateUniqueness(preset, preset.getId());
        validateParams(preset, settleInstruments(preset,
                parse(preset.getInstruments(), STRING_LIST, "instruments"), current.getInstruments()));
        preset.setUpdateBy(operator);
        presetMapper.updateById(preset);
    }

    @Override
    @Transactional
    public void deleteById(Long id) {
        presetMapper.deleteById(id);
    }

    @Override
    public BatchResult execute(Long presetId, List<String> instruments, String operator) {
        QcmQuickPreset preset = presetMapper.selectById(presetId);
        if (preset == null) {
            throw new IllegalArgumentException("预设不存在: id=" + presetId);
        }
        if (preset.getEnabled() == null || preset.getEnabled() != 1) {
            throw new IllegalArgumentException("预设已停用: " + preset.getPresetName());
        }
        List<String> effective = resolveInstruments(preset, instruments);
        validateParams(preset, toJson(effective));
        QcmPlan plan = new QcmPlan();
        plan.setId(null);
        plan.setPlanName(preset.getPresetName());
        plan.setQcType(preset.getQcType());
        plan.setInstruments(toJson(effective));
        plan.setConcentrationPpb(preset.getConcentrationPpb());
        plan.setFlowRateLpm(preset.getFlowRateLpm());
        plan.setPointPercents(preset.getPointPercents());
        plan.setDurationOverrides(preset.getDurationOverrides());
        plan.setCalibrationPolicy(preset.getCalibrationPolicy());
        plan.setZeroResponseManualPpb(preset.getZeroResponseManualPpb());
        QcExecutionRequest request = PlanRequestAssembler.assemble(plan);
        return orchestrator.triggerExecution(request, TriggerSource.QUICK, operator);
    }

    /** 多仪器类型：发起时必选 1~4 台；单参数类型：仪器固定为预设参数。 */
    private List<String> resolveInstruments(QcmQuickPreset preset, List<String> instruments) {
        QualityControlTypeEnum qcEnum = QualityControlTypeEnum.fromName(preset.getQcType());
        if (isMultiInstrument(qcEnum)) {
            if (instruments == null || instruments.isEmpty()) {
                throw new IllegalArgumentException("多仪器类型须在发起时选择 1~4 台仪器");
            }
            return new ArrayList<>(instruments);
        }
        String name = ParameterEnum.getNameByCode(preset.getParameter());
        if (name == null) {
            throw new IllegalArgumentException("预设参数代码非法: " + preset.getParameter());
        }
        return Collections.singletonList(name);
    }

    /**
     * 定型预设的仪器列并返回校验用仪器 JSON（须在 qcType 已规范化为小写 name 之后调用）：
     * 多仪器类型取弹窗所选，缺席则沿用库内值，两处都没有即拒；单参数类型的仪器恒为预设参数
     * （校验器要求恰 1 台），列保持为空——弹窗不必也不该带 instruments。
     */
    private String settleInstruments(QcmQuickPreset preset, List<String> chosen, String storedJson) {
        QualityControlTypeEnum qcEnum = QualityControlTypeEnum.fromName(preset.getQcType());
        if (isMultiInstrument(qcEnum)) {
            List<String> effective = chosen != null && !chosen.isEmpty()
                    ? chosen : parse(storedJson, STRING_LIST, "instruments");
            if (effective == null || effective.isEmpty()) {
                throw new IllegalArgumentException("多仪器类型预设须配置 1~4 台仪器");
            }
            preset.setInstruments(toJson(effective));
            return preset.getInstruments();
        }
        preset.setInstruments(null);
        return toJson(resolveInstruments(preset, null));
    }

    /** 与计划/SDK 同源校验：经 PlanSaveDto 走 validateExecutionParams（类型/仪器矩阵/浓度/百分比/流量/时长/零点漂移）。 */
    private void validateParams(QcmQuickPreset preset, String instrumentsJson) {
        PlanSaveDto dto = new PlanSaveDto();
        dto.setQcType(preset.getQcType());
        dto.setInstruments(parse(instrumentsJson, STRING_LIST, "instruments"));
        dto.setConcentrationPpb(preset.getConcentrationPpb());
        dto.setFlowRateLpm(preset.getFlowRateLpm());
        dto.setPointPercents(preset.getPointPercents() == null ? null : parse(preset.getPointPercents(), FLOAT_LIST, "point_percents"));
        dto.setDurationOverrides(preset.getDurationOverrides() == null ? null : parse(preset.getDurationOverrides(), MAP, "duration_overrides"));
        dto.setZeroResponseManualPpb(preset.getZeroResponseManualPpb());
        List<String> errors = validator.validateExecutionParams(dto);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("预设参数不合法: " + String.join("; ", errors));
        }
    }

    private void normalizeAndValidateUniqueness(QcmQuickPreset preset, Long selfId) {
        if (preset.getParameter() == null || preset.getParameter().trim().isEmpty()) {
            throw new IllegalArgumentException("监测参数不能为空");
        }
        if (preset.getQcType() == null || preset.getQcType().trim().isEmpty()) {
            throw new IllegalArgumentException("质控类型不能为空");
        }
        QualityControlTypeEnum qcEnum;
        try {
            qcEnum = QualityControlTypeEnum.fromName(preset.getQcType().trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("质控类型非法: " + preset.getQcType() + "（词表=小写 name，如 zero_check_only）");
        }
        preset.setParameter(preset.getParameter().trim());
        preset.setQcType(qcEnum.getName());
        if (isMultiInstrument(qcEnum)) {
            preset.setParameter(QcmQuickPreset.MULTI_PARAMETER);
        } else if (QcmQuickPreset.MULTI_PARAMETER.equals(preset.getParameter())) {
            throw new IllegalArgumentException("单仪器类型不得使用 MULTI 作监测参数");
        }
        if (preset.getPresetName() == null || preset.getPresetName().trim().isEmpty()) {
            throw new IllegalArgumentException("预设名称不能为空");
        }
        preset.setPresetName(preset.getPresetName().trim());
        if (preset.getEnabled() == null) {
            preset.setEnabled(1);
        }
        QcmQuickPreset dup = presetMapper.selectByParameterAndQcType(preset.getParameter(), preset.getQcType());
        if (dup != null && (selfId == null || !dup.getId().equals(selfId))) {
            throw new IllegalStateException("该参数与质控类型已有预设: " + dup.getPresetName() + "（id=" + dup.getId() + "）");
        }
    }

    /** 多仪器类型闭集：多仪器零点检查及校准 / 多仪器零点只检查（FR-01-27 矩阵，1~4 台）。 */
    private static boolean isMultiInstrument(QualityControlTypeEnum qcEnum) {
        return qcEnum == QualityControlTypeEnum.MULTI_ZERO_CHECK || qcEnum == QualityControlTypeEnum.MULTI_ZERO_CHECK_ONLY;
    }

    private static <T> T parse(String json, TypeReference<T> type, String field) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalArgumentException(field + " JSON 非法: " + json, e);
        }
    }

    private static String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JSON 序列化失败", e);
        }
    }
}
