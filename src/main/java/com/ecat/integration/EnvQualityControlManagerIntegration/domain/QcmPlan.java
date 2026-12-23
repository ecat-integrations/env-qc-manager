package com.ecat.integration.EnvQualityControlManagerIntegration.domain;

import lombok.Data;

import java.math.BigDecimal;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Instant;

/**
 * 质控任务计划对象 qcm_plan（FR-04-05，调度模型换代：不存 cron 表达式，schedule_config 承载调度语义）。
 *
 * <p>jsonb 字段（instruments/schedule_config/duration_overrides/point_percents）用 String 直传，
 * JSON 序列化/解析归 service 层；时间字段一律 {@link Instant}（timestamptz，FR-04-03）。</p>
 *
 * @author coffee
 */
@Data
public class QcmPlan {

    /** 计划 ID */
    private Long id;

    /** 计划名称 */
    private String planName;

    /** 质控类型 code（QualityControlTypeEnum.name，snake_case） */
    private String qcType;

    /** 仪器代码数组 JSON（如 ["SO2","NO2","CO","O3"]）；单仪器类型长度恒 1 */
    private String instruments;

    /** 调度类型：DAILY / WEEKLY / MONTHLY / ONCE */
    private String scheduleType;

    /** 调度配置 JSON {hour, minute, weekdays[], monthDays[], onceMode, onceAt}；按 schedule_type 取相关字段 */
    private String scheduleConfig;

    /** 标气浓度 ppb；仅需要绝对浓度的类型（跨度/人工核查），零点类 NULL */
    private BigDecimal concentrationPpb;

    /** 标气流量 L/min；零点类 NULL */
    private BigDecimal flowRateLpm;

    /** 用户覆盖的时长参数 JSON（稀疏，仅存改过项） */
    private String durationOverrides;

    /** 线性/准确度的量程百分比序列 JSON（0~1 小数）；NULL=走默认序列 */
    private String pointPercents;

    /** 设备零点漂移（内部 ppb；界面 CO 为 ppm、其余 ppb，提交时换算）。空 = 按系统配对规则；非空 = 触发时不做配对，来源记 MANUAL */
    private BigDecimal zeroResponseManualPpb;

    /** 校准策略：STANDARD / CALIBRATE_LOW_DRIFT；NULL=STANDARD。适用 zero_check/span_check/multi_zero_check */
    private String calibrationPolicy;

    /** 同日优先级：NONE / LOW / HIGH；NULL=NONE。行级三态，同日同类让位判定用 */
    private String sameDayPriority;

    /** 计划有效期起（沿用原表 plan_start_time 设计，D18 尊重原表不无故减列）；NULL=立即生效 */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+8")
    private Instant planStartTime;

    /** 计划有效期止（沿用原表 plan_end_time 设计）；NULL=长期有效。窗口外调度不触发 */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+8")
    private Instant planEndTime;

    /** 计划状态：ACTIVE / PAUSED / FINISHED */
    private String status;

    /** 下次触发时刻（调度器维护；PAUSED 置 NULL） */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+8")
    private Instant nextFireTime;

    /** 上次触发时刻 */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+8")
    private Instant lastFireTime;

    /** 创建人（ruoyi 用户名） */
    private String createdBy;

    /** 更新人（ruoyi 用户名） */
    private String updatedBy;

    /** 创建时间 */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+8")
    private Instant createTime;

    /** 更新时间 */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+8")
    private Instant updateTime;

    /**
     * 调度摘要文案（FR-01-21 四格式，禁 cron）：非表列——resultMap 不含该列，
     * 由 service 在列表/详情出参时解析 schedule_config 填充，仅用于展示。
     */
    private String scheduleSummary;

    /**
     * 查询条件：是否启用（非表列，仅 selectList where 用）。true=ACTIVE / false=非 ACTIVE
     * （含 PAUSED/FINISHED），与 {@code SdkPlanFilter.enabled} 同语义；REST 列表同名参数透传
     * （绑定走 Spring data binder，不受 @JsonIgnore 影响）。仅查询面字段，不进响应 JSON。
     */
    @JsonIgnore
    private Boolean enabled;

    /**
     * 查询条件：仪器名（非表列，仅 selectList where 用）。词汇 = qcm_plan.instruments JSON
     * 数组存的 ParameterEnum 名（SO2/NO2/CO/O3），数组成员包含匹配。仅查询面字段，不进响应 JSON。
     */
    @JsonIgnore
    private String instrument;
}
