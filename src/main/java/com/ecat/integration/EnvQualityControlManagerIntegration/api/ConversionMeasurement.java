package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Value;

import java.util.List;

/**
 * 转换率检查质控结果（设计稿 §1.3 字段清单）：NO→NO₂ 转换效率，原始段/去除段各一轮
 * NO 与 NOx 逐分钟读数与均值，效率为百分比量。
 *
 * <p>哨兵契约：监测仪缺失时对应读数条目 {@code value} 为 null、{@code minute}
 * 照给、序列等长不丢条——消费方按位对齐 NO/NOx 两条序列。</p>
 *
 * @author coffee
 */
@Value
@Builder
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@EqualsAndHashCode
public final class ConversionMeasurement extends SdkMeasurement {

    /** 标气浓度 */
    SdkQuantity standardConcentration;

    /** 原始段（通标气测 NO/NOx） */
    Phase orig;

    /** 去除段（经转换器后测 NO/NOx） */
    Phase rem;

    /** 转换效率（百分比量；原始段均值无效时如实 null） */
    SdkQuantity efficiency;

    /**
     * 单段 NO/NOx 双通道读数与均值。
     */
    @Value
    @Builder
    public static final class Phase {

        /** 该段 NO 逐分钟读数（时间升序；哨兵条目 value 为 null、minute 照给） */
        List<SdkTimedQuantity> noReadings;

        /** 该段 NOx 逐分钟读数（与 noReadings 等长对齐） */
        List<SdkTimedQuantity> noxReadings;

        /** 该段 NO 均值 */
        SdkQuantity noAverage;

        /** 该段 NOx 均值 */
        SdkQuantity noxAverage;

        /** 该段取数稳定度评估 */
        SdkStability stability;
    }
}
