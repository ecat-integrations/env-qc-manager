package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

import java.time.Instant;

/**
 * 带时标的 SDK 量（设计稿 §1.3 公共积木）：逐分钟/逐点读数的统一形态，
 * {@code minute} 是该读数所在 ADM 分钟均值时标。
 *
 * <p>哨兵契约：读数缺失/NaN 时 {@code value} 为 null 而 {@code minute} 照给、条目不丢
 * （序列等长是消费方对齐点表的前提）。</p>
 *
 * @author coffee
 */
@Value
@Builder
public class SdkTimedQuantity {

    /** 读数所在分钟时标（旧记录无分钟为 null） */
    Instant minute;

    /** 读数值（缺失/NaN 读数为 null，见哨兵契约） */
    SdkQuantity value;
}
