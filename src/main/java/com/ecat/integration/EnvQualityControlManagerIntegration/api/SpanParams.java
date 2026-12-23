package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;
import lombok.experimental.SuperBuilder;

/**
 * 跨度检查类执行参数（SPAN_CHECK / SPAN_CHECK_ONLY）：标气浓度必填（&gt;0）；设备零点漂移
 * 可选（有值时跨度漂移按「跨度 − 此值」判定且不再自动配对零点记录，来源记 MANUAL）；
 * 校准策略仅跨度检查及校准可设（只检查形态提供即被保存校验拒绝）。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
public final class SpanParams extends SdkQcParams {

    /** 标气浓度（必填 &gt;0；单位=受检气种原生浓度单位，CO→ppm、其余→ppb） */
    SdkQuantity concentration;

    /** 设备零点漂移（可空；null=按系统配对规则自动配对）；单位口径同浓度 */
    SdkQuantity manualZeroDrift;

    /** 校准策略（null=STANDARD 列缺省语义；仅 SPAN_CHECK 可设） */
    SdkCalibrationPolicy calibrationPolicy;
}
