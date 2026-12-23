package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Value;

import java.util.List;

/**
 * 准确度检查质控结果（设计稿 §1.3 字段清单）：构线点 + 逐点相对误差 + 拟合三参，
 * 与多点检查的差异在误差通道（逐点误差与总相对误差）。
 *
 * @author coffee
 */
@Value
@Builder
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@EqualsAndHashCode
public final class AccuracyMeasurement extends SdkMeasurement {

    /** 构线点序列（seq 升序，与点表一致） */
    List<Point> points;

    /** 总相对误差（百分比量） */
    SdkQuantity relativeError;

    /** 拟合斜率 */
    SdkQuantity slope;

    /** 拟合截距 */
    SdkQuantity intercept;

    /** 相关系数 */
    SdkQuantity correlation;

    /** 是否包含零点（true=零点参与构线；快照缺失为 null 如实呈现） */
    Boolean zeroPointIncluded;

    /**
     * 单个构线点：点位 + 标气浓度 + 读数（带分钟）+ 该点误差。
     */
    @Value
    @Builder
    public static final class Point {

        /** 计划设定的梯度点（量程百分比量，同多点口径；存量计划路径缺快照为 null） */
        SdkQuantity percent;

        /** 该点标气浓度 */
        SdkQuantity standardConcentration;

        /** 该点读数（带分钟时标） */
        SdkTimedQuantity reading;

        /** 该点误差（浓度量，读数−标气口径） */
        SdkQuantity error;

        /**
         * 相位状态（派生自头 {@code phaseTimelines} 中 {@code phaseCode=point_N} 行的
         * phaseStatus，一致性由锁测试保证；存量无该键为 null）。
         */
        SdkPhaseStatus phaseStatus;

        /** 该点取数稳定度评估 */
        SdkStability stability;
    }
}
