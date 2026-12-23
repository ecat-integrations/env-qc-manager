package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;
import lombok.experimental.SuperBuilder;

/**
 * 零点检查类执行参数（ZERO_CHECK / ZERO_CHECK_ONLY）：零点任务固定为零气（0 浓度），
 * 无标气浓度参数；校准策略仅零点检查及校准可设（只检查形态提供即被保存校验拒绝）。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
public final class ZeroParams extends SdkQcParams {

    /** 校准策略（null=STANDARD 列缺省语义；仅 ZERO_CHECK 可设） */
    SdkCalibrationPolicy calibrationPolicy;
}
