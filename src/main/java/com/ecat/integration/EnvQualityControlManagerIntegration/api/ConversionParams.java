package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;
import lombok.experimental.SuperBuilder;

/**
 * 转换率检查执行参数（CONVERSION_CHECK）：受检仪器锁定 NOx（转换炉内在 NO₂→NO 转换效率），
 * 类型专属参数只有轮次与 GPT 时间（时长覆盖键 {@link SdkDurationKey#CONVERSION_ROUNDS} /
 * {@link SdkDurationKey#GPT_TIME_SECONDS}），无浓度/百分比等检测项参数。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
public final class ConversionParams extends SdkQcParams {
}
