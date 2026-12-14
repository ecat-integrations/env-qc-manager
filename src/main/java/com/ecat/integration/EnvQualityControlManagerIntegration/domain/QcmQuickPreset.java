package com.ecat.integration.EnvQualityControlManagerIntegration.domain;

import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 快捷一次性质控预设（qcm_quick_preset）：按（监测参数, 质控类型）唯一一行，维护默认执行参数。
 *
 * <p>发起时把参数冻结进记录快照（execution_log.params），预设后续修改/删除不影响已发起记录——
 * 与计划删除不级联同一契约。单参数类型 instruments 为空；多仪器类型 parameter 固定 {@code MULTI}、
 * instruments 存仪器代码数组。
 *
 * @author coffee
 */
@Data
public class QcmQuickPreset {
    public static final String MULTI_PARAMETER = "MULTI";

    private Long id;
    /** 监测参数代码（ParameterEnum.code）；多仪器类型固定 MULTI */
    private String parameter;
    /** 质控类型（QualityControlTypeEnum.name） */
    private String qcType;
    private String presetName;
    /** 1 启用 / 0 停用 */
    private Integer enabled;
    /** 标气浓度 ppb（跨度类必填；零点类 NULL） */
    private BigDecimal concentrationPpb;
    private BigDecimal flowRateLpm;
    /** 量程百分比序列 JSON（多点/准确度） */
    private String pointPercents;
    /** 时长覆盖 JSON（稀疏，只存改过项） */
    private String durationOverrides;
    /** STANDARD / CALIBRATE_LOW_DRIFT（仅零点/跨度/多仪器零点可设） */
    private String calibrationPolicy;
    private BigDecimal zeroResponseManualPpb;
    /** 多仪器类型的仪器代码数组 JSON；单参数类型 NULL */
    private String instruments;
    private Integer sortOrder;
    private String remark;
    private String createBy;
    private Instant createTime;
    private String updateBy;
    private Instant updateTime;
}
