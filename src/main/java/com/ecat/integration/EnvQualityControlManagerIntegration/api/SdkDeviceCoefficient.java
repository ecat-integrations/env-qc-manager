package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

/**
 * 设备校准系数快照（分析仪自身的斜率/截距，非拟合结果）：qcm_record.device_coeffs
 * jsonb 数组元素的读面形态。SDK 是原值面——数值不做修约；快照未携带的键如实为 null
 * （未做校准就没有「校准后」值，不冒充 0）。
 *
 * @author coffee
 */
@Value
@Builder
public class SdkDeviceCoefficient {

    /** 通道（仪器字母名，如 SO2） */
    String channel;

    /** 校准前斜率（快照未携带时为 null） */
    Float slopeBefore;

    /** 校准前截距（快照未携带时为 null） */
    Float interceptBefore;

    /** 校准后斜率（该次快照未做校准时为 null） */
    Float slopeAfter;

    /** 校准后截距（该次快照未做校准时为 null） */
    Float interceptAfter;

    /** 系数来源说明（快照未携带时为 null） */
    String reason;
}
