package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 计划创建/编辑请求体（计划 DTO 类型化设计稿 §2）：三段拼装——固定段 + 调度段
 * {@code schedule}（五选一，只存在选中的那个对象）+ 执行参数段 {@code params}
 * （按质控类型只存在对应那个对象）。{@code planId=null}=创建、非空=编辑，语义与 REST
 * 保存同一套（校验单一事实源在计划保存校验器，非法字段逐条以
 * {@link IllegalArgumentException} 报回）；「{@code qcType} ↔ {@code params} 子类匹配」
 * 的形态把关在 SDK 保存入口。
 *
 * <p>闭域词汇全部 api 枚举，时刻字段 Instant（UTC）；量字段一律 {@link SdkQuantity}
 * （值+单位串+符号+位数四合一，浓度单位=受检气种原生单位：CO→ppm、其余→ppb，流量
 * L/min）——不再使用带单位后缀的裸数字段。</p>
 *
 * @author coffee
 */
@Value
@Builder(toBuilder = true)
public class SdkPlanRequest {

    /** 计划 ID：null=创建；非空=编辑（限 ACTIVE/PAUSED，FINISHED 拒绝编辑） */
    Long planId;

    /** 计划名称（必填，≤100 字符） */
    String planName;

    /** 质控类型（决定 {@code params} 的合法子类：11 种质控类型 ↔ 8 个参数子类全函数） */
    SdkQcType qcType;

    /** 受检仪器列表（单仪器类型恒 1 台；多仪器零点类型 1~4 台；转换率锁定 NOx） */
    List<SdkInstrument> instruments;

    /** 有效期起（null=立即生效；按天间隔/隔周调度的锚点由其派生，INTERVAL 必填） */
    Instant planStartTime;

    /** 有效期止（null=长期有效；两者齐供时 start &lt; end） */
    Instant planEndTime;

    /**
     * 阶段时长覆盖（稀疏：只放要改的键，键值集见 {@link SdkDurationKey}；秒/次数类正整数、
     * 稳定度阈值类大于 0 的有限数）。序列型键（multiPointPercents/accuracyPointPercents）
     * 不在本段——梯度点经 {@code params} 的 pointPercents。
     */
    Map<SdkDurationKey, Number> durationOverrides;

    /**
     * 初始状态（仅创建语义）：null=ACTIVE；PAUSED=创建后即暂停（不触发）；FINISHED 非法
     * （入口拒绝——计划初始即终结无意义）。编辑时必须为 null（编辑不改状态，启停走
     * {@link QualityControlSdk#enablePlan}/{@link QualityControlSdk#pausePlan}）。
     */
    SdkPlanStatus initialStatus;

    /** 调度段（五选一：Once/Daily/Weekly/Monthly/Interval Schedule） */
    SdkSchedule schedule;

    /** 执行参数段（按质控类型，须为 {@code qcType} 对应的参数子类） */
    SdkQcParams params;
}
