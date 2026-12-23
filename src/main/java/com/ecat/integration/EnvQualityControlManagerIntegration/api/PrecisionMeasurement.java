package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Value;

import java.util.List;

/**
 * 精密度检查质控结果（设计稿 §1.3 字段清单）：逐轮重复测定，轮内读数序列 + 轮均值，
 * 全量统计（总均值/标准差/RSD）。composer 每轮落逐次读数与其取值分钟
 * （{@code deviceValues}/{@code deviceValueMinutes} 按轮对齐），逐次读数带时标。
 *
 * @author coffee
 */
@Value
@Builder
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@EqualsAndHashCode
public final class PrecisionMeasurement extends SdkMeasurement {

    /** 测定轮序列（seq 升序；轮数可定时数据只在此处，readings 为 null） */
    List<Round> rounds;

    /**
     * 全量逐次读数平铺（轮数不可定时兜底：快照与轨迹皆缺、或轮数与读数条数不符——
     * 不猜轮数也不丢读数）。与 {@code rounds} 互斥：{@code rounds != null} 时本字段为 null，
     * {@code rounds == null} 时本字段非 null（可能为空列表=无任何读数）。
     */
    List<SdkTimedQuantity> readings;

    /** 全量总均值 */
    SdkQuantity mean;

    /** 标准偏差 */
    SdkQuantity standardDeviation;

    /** 相对标准偏差 RSD（百分比量） */
    SdkQuantity rsd;

    /** 通过限（RSD 相对限，单边上界形状 UPPER_ONLY；统计量与限无列，唯一事实源=execution_log） */
    SdkLimit passLimit;

    /**
     * 单轮测定：气种角色 + 标气浓度 + 该轮逐次读数（带分钟）+ 轮均值 + 轮稳定度。
     */
    @Value
    @Builder
    public static final class Round {

        /** 轮内读数的气种角色（零气轮/标气轮；现行 composer 每轮落标气读数） */
        SdkGasKind gasKind;

        /** 该轮标气浓度（判定键 deviceStdGas，本轮各次读数同一标气） */
        SdkQuantity standardConcentration;

        /** 该轮逐次读数（seq 升序，带取值分钟；哨兵轮 value 为 null、minute 照给） */
        List<SdkTimedQuantity> readings;

        /** 该轮均值 */
        SdkQuantity mean;

        /** 该轮取数稳定度评估 */
        SdkStability stability;
    }
}
