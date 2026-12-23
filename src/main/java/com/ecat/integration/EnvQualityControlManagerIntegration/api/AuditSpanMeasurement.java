package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Value;

import java.util.List;

/**
 * 人工核查质控结果（设计稿 §1.3 字段清单）：核查员人工录入读数的跨度核查
 * （零点漂移 + 标气示值 + 跨度漂移 + 通过限）。人工核查可多次录读数，
 * 逐次核查项（时刻+读数）全量在 {@code checks}——单条录入与多条核查同一形态。
 *
 * @author coffee
 */
@Value
@Builder
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@EqualsAndHashCode
public final class AuditSpanMeasurement extends SdkMeasurement {

    /** 人工录入的零点漂移（未录入为 null） */
    SdkQuantity zeroDrift;

    /** 任务设定浓度（核查仪 genGasConc，ppm 设定值经工厂按气种换算修约；无任务参数为 null） */
    SdkQuantity settingConcentration;

    /** 标气浓度（核查用标气，列/任务参数口径；两处皆无为 null） */
    SdkQuantity standardConcentration;

    /** 跨度漂移（百分比量；核查员人工判的场景 composer 链不产，为 null） */
    SdkQuantity spanDrift;

    /** 核查通过限（单边上界，形状 UPPER_ONLY；人工录入填写时有值） */
    SdkLimit passLimit;

    /**
     * 逐次核查项（按核查时刻序全量给出）：composer 核查链=result 列表全条目
     * （checkData/checkTime）；REST 直写列的人工录入行=单条目（时刻未知为 null）。
     * 无任何读数（存量空行）为 null——「没有读数」与「单条」两种形态不混。
     */
    List<Check> checks;

    /**
     * 单次核查项：该次读数（时标即核查时刻——同一事实只有一个槽）。
     */
    @Value
    @Builder
    public static final class Check {

        /** 该次读数（minute=核查时刻：composer 核查链为 UTC 墙钟串解析的 UTC 时刻，读数缺验
         *  NO_DATA 哨兵时=流程当时时刻；人工录入行时刻未知为 null；哨兵读数 value 为 null） */
        SdkTimedQuantity reading;
    }
}
