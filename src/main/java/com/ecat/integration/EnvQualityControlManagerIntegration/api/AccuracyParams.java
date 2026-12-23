package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 准确度检查执行参数（ACCURACY_CHECK）：量程百分比序列可选（null=走系统默认序列；提供则
 * 0~100 严格升序 ≥2 项）。无标气浓度参数（各点浓度由 composer 按量程百分比与档案量程推算）。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode(callSuper = true)
@SuperBuilder
public final class AccuracyParams extends SdkQcParams {

    /** 量程梯度点（可空=null 默认序列；百分比量 0~100，严格升序至少 2 项） */
    List<SdkQuantity> pointPercents;
}
