package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

/**
 * 一侧校准曲线系数（斜率+截距成组）：{@link SdkCoefficient} 校准前/后各持一份，
 * 前后两组不再平铺四个字段。某侧不可读时组内对应量为 null、原因在
 * {@link SdkCoefficient#getUnreadableReason()}。
 *
 * @author coffee
 */
@Value
@Builder
public class SdkCurveCoefficient {

    /** 斜率（unitless，不可读为 null） */
    SdkQuantity slope;

    /** 截距（浓度量按通道气种原生单位只修约：CO 通道 ppm、其余 ppb；不可读为 null） */
    SdkQuantity intercept;
}
