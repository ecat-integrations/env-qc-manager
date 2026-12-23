package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Value;

import java.util.List;

/**
 * 跨度检查类质控结果（设计稿 §1.3 字段清单）：覆盖 SPAN_CHECK / SPAN_CHECK_ONLY 两类型。
 *
 * <p>「配对零点」的一组事实统一 {@code pairedZero*} 前缀（所用漂移值/配对零点记录 id/
 * 配对零点记录的判定结论/来源），不再散落多处；未减零点的情形（未配到零点、存量历史口径）
 * 该组各字段如实 null。</p>
 *
 * @author coffee
 */
@Value
@Builder
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@EqualsAndHashCode
public final class SpanCheckMeasurement extends SdkMeasurement {

    /** 标气浓度 */
    SdkQuantity standardConcentration;

    /** 判定读数（扣零点后的示值，带取值分钟；存量无分钟时 minute 为 null） */
    SdkTimedQuantity reading;

    /** 所用零点漂移（配对零点漂移快照，完成时冻结；未减零点为 null） */
    SdkQuantity pairedZeroDrift;

    /** 配对零点记录 id（人工录入或存量记录为 null；配对零点记录此后被删也不影响本快照） */
    Long pairedZeroRecordId;

    /**
     * 配对零点记录自身的判定结论（{@code pass} 列）：报告「零点检查不合格」注记的数据源；
     * 未配对/配对记录已删/调用方未提供配对记录查询面时为 null——判定事实只在零点记录行上，
     * 跨度快照不复制。
     */
    Boolean pairedZeroPass;

    /** 零点漂移来源（人工录入=MANUAL、系统配对=PAIRED；未减零点/存量为 null） */
    SdkZeroDriftSource pairedZeroSource;

    /** 跨度漂移（百分比量） */
    SdkQuantity spanDrift;

    /** 跨度漂移公式（SPAN_MINUS_ZERO=已减零点漂移 / SPAN_ONLY=未减；存量历史口径为 null） */
    SdkDriftFormula driftFormula;

    /** 核查通过限（单边上界，形状 UPPER_ONLY） */
    SdkLimit passLimit;

    /** 校准通过限（单边上界，形状 UPPER_ONLY） */
    SdkLimit calibLimit;

    /**
     * 校准后复测（只检查类型无校准段为 null）。适用门：仅本记录「自动校准」相位实际执行
     * 并完成才出值——与报告复测列同一门；未校准/按需跳过/存量记录为 null（不适用）。
     */
    SdkTimedQuantity verification;

    /**
     * 复测读数的稳定度轨迹（日志 verificationStability 键）：与复测值同一适用门——校准相位未完成
     * （无复测）为 null，轨迹键缺失（存量/未产生评估）同为 null。
     */
    SdkStability verificationStability;

    /** 稳定度评估 */
    SdkStability stability;

    /** 设备校准系数快照（无快照的存量记录为 null） */
    List<SdkCoefficient> coefficients;
}
