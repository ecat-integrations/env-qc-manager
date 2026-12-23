package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;
import lombok.experimental.SuperBuilder;

/**
 * 多仪器零点检查类执行参数（MULTI_ZERO_CHECK / MULTI_ZERO_CHECK_ONLY）：一次触发对
 * 1~4 台分析仪同时做零点核查（仪器列表在请求固定段）；零点任务固定为零气，无标气浓度参数；
 * 校准策略仅多仪器零点检查及校准可设（只检查形态提供即被保存校验拒绝）。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
public final class MultiZeroParams extends SdkQcParams {

    /** 校准策略（null=STANDARD 列缺省语义；仅 MULTI_ZERO_CHECK 可设） */
    SdkCalibrationPolicy calibrationPolicy;
}
