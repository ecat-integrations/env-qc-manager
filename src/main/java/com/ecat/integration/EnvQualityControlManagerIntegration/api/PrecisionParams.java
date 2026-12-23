package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;
import lombok.experimental.SuperBuilder;

/**
 * 精密度检查执行参数（PRECISION_CHECK）：类型专属参数只有轮次（时长覆盖键
 * {@link SdkDurationKey#PRECISION_ROUNDS}），无浓度/百分比等检测项参数。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
public final class PrecisionParams extends SdkQcParams {
}
