package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 质控计划的当前设置（对外 SDK 出参）：三段结构化读出（固定段 + {@code schedule} +
 * {@code params}，与 {@link SdkPlanRequest} 同一组对象，保存什么读回什么）+ 计划运行时字段；
 * 5.2.0 既有扁平字段全部保留并标 {@code @Deprecated} 指向结构化对应读取点（A 方案：已发版
 * 契约不删不改义，派生一致性由锁测试保证，下个 major 统一删除）。外部集成仅凭本对象即可
 * 获知一条质控计划的调度语义与检测项，协议字段名映射（如某省协议「质控任务当前设置」的
 * Time/Days/Pollutant/TaskType）由调用方自行转换，SDK 不掺协议语义。
 *
 * <p>调度的服务端派生项在结构化对象上带出：INTERVAL 锚点日在 {@code schedule}
 * （IntervalSchedule）上、一次性立刻执行回读 {@code OnceSchedule} 立即形态（at=null）。</p>
 *
 * @author coffee
 */
@Value
@Builder
public class SdkPlanSetting {

    /** 计划 ID */
    long planId;

    /** 计划名称 */
    String planName;

    /** 质控类型（决定 {@code params} 的实际子类：11 种质控类型 ↔ 8 个参数子类全函数） */
    SdkQcType qcType;

    /** 检测项（仪器列表） */
    List<SdkInstrument> instruments;

    /** 有效期起（null=立即生效；按天间隔/隔周调度的相位锚由其派生） */
    Instant planStartTime;

    /** 有效期止（null=长期有效） */
    Instant planEndTime;

    /** 阶段时长覆盖（稀疏，仅存改过项；null=全默认） */
    Map<SdkDurationKey, Number> durationOverrides;

    /** 调度段（与保存请求同一 SdkSchedule 对象；扁平调度字段的唯一结构化真相） */
    SdkSchedule schedule;

    /** 执行参数段（与保存请求同一 SdkQcParams 对象；扁平参数字段的唯一结构化真相） */
    SdkQcParams params;

    /** 计划状态（是否启用即 status==ACTIVE，见 {@link #isEnabled()}） */
    SdkPlanStatus status;

    /** 下次触发时刻（调度器维护；PAUSED 为 null，一次性立刻执行模式为 null） */
    Instant nextFireTime;

    /** 上次触发时刻 */
    Instant lastFireTime;

    /** 创建人 */
    String createBy;

    /** 更新人 */
    String updateBy;

    /** 创建时间 */
    Instant createTime;

    /** 更新时间 */
    Instant updateTime;

    // ===== 5.2.0 既有扁平字段（A 方案保留：@Deprecated 指向结构化对应读取点，锁测试保证一致） =====

    /** 调度类型。
     * @deprecated 走 {@link #getSchedule()} 的 {@code type()}（子类 ↔ 类型一一对应） */
    @Deprecated
    SdkScheduleType scheduleType;

    /** 调度小时（0-23）；ONCE 以 {@link #getOnceAt()} 为准，本值为配置残留可忽略。
     * @deprecated 走 {@link #getSchedule()} 各调度子类的 {@code getTime()}（LocalTime） */
    @Deprecated
    int hour;

    /** 调度分钟（0-59）。
     * @deprecated 走 {@link #getSchedule()} 各调度子类的 {@code getTime()}（LocalTime） */
    @Deprecated
    int minute;

    /** 每周触发的星期（1=周一..7=周日）；仅 WEEKLY 非空。
     * @deprecated 走 {@code WeeklySchedule#getWeekdays()}（Set&lt;DayOfWeek&gt;，类型即值域） */
    @Deprecated
    Set<Integer> weekdays;

    /** 每月触发的日（1..31）；仅 MONTHLY 非空。
     * @deprecated 走 {@code MonthlySchedule#getMonthDays()}（同一形态） */
    @Deprecated
    Set<Integer> monthDays;

    /** 一次性触发时刻；仅 ONCE 非空（立刻执行形态为 null）。
     * @deprecated 走 {@code OnceSchedule#getAt()}（at=null 即立刻执行，语义等价） */
    @Deprecated
    Instant onceAt;

    /** 间隔天数（1..1000，上界真相源=SdkScheduleType.MAX_INTERVAL_DAYS）；仅 INTERVAL 非空。
     * @deprecated 走 {@code IntervalSchedule#getIntervalDays()}（int 原始值） */
    @Deprecated
    Integer intervalDays;

    /** 间隔起算锚点日（服务端在创建/编辑调度时写入=当日）；仅 INTERVAL 非空，消费方据此推算 fire 日序列。
     * @deprecated 走 {@code IntervalSchedule#getAnchorDate()}（同一形态） */
    @Deprecated
    Instant anchorDate;

    /** 是否启用（status==ACTIVE） */
    boolean enabled;

    /** 校准策略：STANDARD / CALIBRATE_LOW_DRIFT；null=STANDARD（列缺省语义）。
     * @deprecated 走 {@code params} 的 {@code getCalibrationPolicy()}（SdkCalibrationPolicy 枚举，
     *              仅校准类参数子类有此字段；null 缺省语义一致） */
    @Deprecated
    String calibrationPolicy;

    /** 同日优先级：NONE / LOW / HIGH；null=NONE（列缺省语义）。
     * @deprecated 走 {@code getParams()} 的 {@code getSameDayPriority()}（SdkSameDayPriority 枚举） */
    @Deprecated
    String sameDayPriority;

    /** 标气浓度 ppb（跨度族/人工核查；零点类为 null）。
     * @deprecated 走 {@code params} 的 {@code getConcentration()}（受检气种原生单位量：
     *              CO→ppm 3 位、其余→ppb 2 位，经工厂换算修约——本扁平值为内部 ppb 落库原值） */
    @Deprecated
    BigDecimal concentrationPpb;

    /** 标气流量 L/min（零点类为 null）。
     * @deprecated 走 {@code getParams()} 的 {@code getFlowRate()}（L/min 量；本扁平值为落库原值） */
    @Deprecated
    BigDecimal flowRateLpm;

    /** 量程百分比序列（0~1；null=默认序列，列缺省语义）。
     * @deprecated 走 {@code params} 的 {@code getPointPercents()}（0~100 百分比量序列） */
    @Deprecated
    List<BigDecimal> pointPercents;

    /** 设备零点漂移（内部 ppb；空=按系统配对规则）。
     * @deprecated 走 {@code SpanParams#getManualZeroDrift()}（原生单位量；仅跨度族参数子类有此字段） */
    @Deprecated
    BigDecimal zeroResponseManualPpb;

    /**
     * 读→改→写便利：把当前设置转成编辑请求（planId 非空，配合 {@link SdkPlanRequest#toBuilder()}
     * 改字段后交 {@code QualityControlSdk#updatePlan}），改名等小改不必手工重拼三段。
     * 只拷可编辑字段（固定段 + 同一组 {@code schedule}/{@code params} 对象，直接复用引用）；
     * INTERVAL 的读回形态带服务端锚点而请求侧拒收，故经 {@link IntervalSchedule#of(int, LocalTime)}
     * 请求形态工厂重建（锚点置 null）。运行时字段（status/enabled/nextFireTime/lastFireTime/审计）
     * 与仅创建语义的 {@code initialStatus} 一律不带入——计划启停不走本方法，经
     * {@code QualityControlSdk#enablePlan}/{@code QualityControlSdk#pausePlan}。
     */
    public SdkPlanRequest toRequest() {
        SdkSchedule requestSchedule = schedule;
        if (schedule instanceof IntervalSchedule) {
            IntervalSchedule readBack = (IntervalSchedule) schedule;
            requestSchedule = IntervalSchedule.of(readBack.getIntervalDays(), readBack.getTime());
        }
        return SdkPlanRequest.builder()
                .planId(planId)
                .planName(planName)
                .qcType(qcType)
                .instruments(instruments)
                .planStartTime(planStartTime)
                .planEndTime(planEndTime)
                .durationOverrides(durationOverrides)
                .schedule(requestSchedule)
                .params(params)
                .build();
    }
}
