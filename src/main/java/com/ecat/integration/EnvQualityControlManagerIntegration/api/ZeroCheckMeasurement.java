package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Value;

import java.util.List;

/**
 * 零点检查类质控结果（设计稿 §1.3 字段清单）：覆盖零点族四类型（ZERO_CHECK /
 * ZERO_CHECK_ONLY / MULTI_ZERO_CHECK / MULTI_ZERO_CHECK_ONLY）——多仪器零点每气一行，
 * 行形态与单气零点同构（multi 身份经 flowType 溯源）。
 *
 * <p>构造器包内（非 public）：形态闭集只能经 builder 使用，classpath 扫描锁测试守卫
 * 「子类 final + 构造器非 public」。</p>
 *
 * @author coffee
 */
@Value
@Builder
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@EqualsAndHashCode
public final class ZeroCheckMeasurement extends SdkMeasurement {

    /** 标气浓度（零点为 0 浓度点，口径与报告一致） */
    SdkQuantity standardConcentration;

    /** 判定读数（扣零点后的示值，带取值分钟；存量无分钟时 minute 为 null） */
    SdkTimedQuantity reading;

    /** 所用零点漂移 */
    SdkQuantity zeroDrift;

    /** 核查通过限（对称区间，形状 SYMMETRIC） */
    SdkLimit passLimit;

    /** 校准通过限（对称区间，形状 SYMMETRIC） */
    SdkLimit calibLimit;

    /**
     * 校准后复测（只检查类型无校准段为 null）。适用门：仅本记录「自动校准」相位实际执行
     * 并完成（时间线 calibration 行带结束时间且非 SKIPPED）才出值——与报告复测列同一门；
     * 未校准/按需跳过/存量记录为 null（不适用，不是没有读数）。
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
