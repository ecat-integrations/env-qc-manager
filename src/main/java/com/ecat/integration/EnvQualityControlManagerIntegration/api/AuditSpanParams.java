package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;
import lombok.experimental.SuperBuilder;

/**
 * 人工核查执行参数（AUDIT_SPAN_CHECK）：对标气做人工跨度核查，标气浓度必填（&gt;0）。
 * 无设备零点漂移参数（人工核查不做「减零点」，零点漂移由系统按配对规则给出）；
 * 不接校准策略（不执行校准动作，提供即被保存校验拒绝）。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
public final class AuditSpanParams extends SdkQcParams {

    /** 标气浓度（必填 &gt;0；单位=受检气种原生浓度单位，CO→ppm、其余→ppb） */
    SdkQuantity concentration;
}
