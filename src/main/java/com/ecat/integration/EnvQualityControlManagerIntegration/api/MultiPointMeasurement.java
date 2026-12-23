package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Value;

import java.util.List;

/**
 * 多点检查质控结果（设计稿 §1.3 字段清单）：量程百分比构线核查，逐点序列 + 拟合曲线三参。
 *
 * @author coffee
 */
@Value
@Builder
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@EqualsAndHashCode
public final class MultiPointMeasurement extends SdkMeasurement {

    /** 构线点序列（seq 升序，与点表一致） */
    List<Point> points;

    /** 拟合斜率 */
    SdkQuantity slope;

    /** 拟合截距 */
    SdkQuantity intercept;

    /** 相关系数 */
    SdkQuantity correlation;

    /**
     * 单个构线点：点位百分比 + 标气浓度 + 该点读数（带分钟时标）。
     */
    @Value
    @Builder
    public static final class Point {

        /** 计划设定的梯度点（量程百分比量；受理快照 0~1 小数口径 ×100 成百分比，参数回显不经指标修约；存量计划路径缺快照为 null） */
        SdkQuantity percent;

        /** 该点标气浓度 */
        SdkQuantity standardConcentration;

        /** 该点读数（带分钟时标；哨兵读数 value 为 null、minute 照给） */
        SdkTimedQuantity reading;

        /**
         * 相位状态（派生自头 {@code phaseTimelines} 中 {@code phaseCode=point_N} 行的
         * phaseStatus，一致性由锁测试保证；存量无该键为 null）。
         */
        SdkPhaseStatus phaseStatus;

        /** 该点取数稳定度评估 */
        SdkStability stability;
    }
}
