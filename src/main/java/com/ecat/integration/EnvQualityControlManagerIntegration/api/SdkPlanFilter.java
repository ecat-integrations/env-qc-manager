package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

/**
 * 计划目录过滤条件（设计稿 §1.3）：经 {@link QualityControlSdk#queryPlans(SdkPlanFilter)}
 * 查询计划设置目录。全部可选，且<b>空条件=全部计划</b>（计划表是配置小表，与结果查询的
 * 防全表扫纪律不同——目录语义就是全量拉取，不分页）。
 *
 * @author coffee
 */
@Value
@Builder
public class SdkPlanFilter {

    /** 计划 ID（精确；null 不过滤） */
    Long planId;

    /** 质控类型（精确；null 不过滤） */
    SdkQcType qcType;

    /** 受检仪器（精确；计划仪器列表含该仪器即命中；null 不过滤） */
    SdkInstrument instrument;

    /** 是否启用（true=ACTIVE；false=非 ACTIVE（含 PAUSED/FINISHED）；null 不过滤） */
    Boolean enabled;
}
