package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 一次质控执行的结果（§4.0 五层结构）：全部来自完成时冻结的强类型列与三张子表，
 * 读路径零 live 查询——设备改名/计划编辑/钢瓶更换均不影响历史结果。
 *
 * <p>五层：事件层（定位/去重/审计）→ 过程层（阶段时间线）→ 判定层（数值因子）→
 * 工况+溯源层（标气/仪器/关键参数）→ 结论层（兜底人读）。
 * 快照缺失项如实为 null/空列表，不伪造（严格模式）。</p>
 *
 * <p>类型参数 {@code M}：按质控类型分型的结构化读出（{@link SdkMeasurement} 七形态闭集），
 * 经 {@link QualityControlSdk#queryResultsByFilter(SdkResultQuery)} 读取 {@code List<SdkExecutionResult<M>>}；
 * 既有读方法（queryResults(ResultFilter) 等）以裸类型继续工作（擦除后同一类，签名不变）。</p>
 *
 * <p>判定层（{@link Judgement}）是落库原值原单位面（浓度一律 ppb，CO 亦然），过渡期保留
 * （仅 {@code pass} 有效），换算修约后的同源读出走 {@link #getMeasurement()}（值+单位+位数
 * 四合一，设计稿 §1.3）。</p>
 *
 * @param <M> measurement 分型（7 个 final 子类之一）
 * @author coffee
 */
@Value
@Builder
public class SdkExecutionResult<M extends SdkMeasurement> {

    /**
     * 按质控类型分型的结构化读出（七形态闭集）：失败/运行中的执行无 measurement（null），
     * 历史遗留行（质控类型不在词汇域）亦 null；存量记录缺键的对应字段 null，不伪造。
     */
    M measurement;

    /** measurement 的 Optional 视图（消费方免 null 判写的便利面）。 */
    public Optional<M> measurementIfPresent() {
        return Optional.ofNullable(measurement);
    }

    // ===== 事件层 =====

    /** 记录 ID */
    long recordId;

    /** 批次标识（一次触发 1..N 条同值） */
    String batchId;

    /** 触发请求标识（trigger 受理时生成；受理→轮询→结果三段同一标识） */
    String triggerRequestId;

    /** 关联计划 ID（SDK 直接触发无计划时为 null） */
    Long planId;

    /** 质控类型（历史遗留行不在词汇域内时如实为 null） */
    SdkQcType qcType;

    /**
     * 受检仪器的<strong>质控参数位</strong>（SO2/NO2/…参数枚举，质控执行面的受检对象）。
     * 分析仪<strong>实例</strong>（设备名/出厂编号）在 {@link #instrumentName}/{@link #instrumentNo}
     * ——「instrument」一词两处各指其物：参数位 vs 设备实例，不混用。
     */
    SdkInstrument instrument;

    /** 触发源 */
    SdkTriggerSource triggerSource;

    /** 触发者（REMOTE=来源名 / MANUAL=用户名 / SCHEDULED=system） */
    String triggerUser;

    /** 执行开始时间 */
    Instant startTime;

    /** 执行结束时间（未结束时为 null） */
    Instant endTime;

    /** 执行状态码（qcm_record.execution_status int 编码，与 {@link #executionStatusName} 同值异形） */
    int executionStatus;

    /** 执行状态（中文展示由调用方自行 switch） */
    SdkExecutionStatus executionStatusName;

    /** 结构化失败原因（无结构化原因的行——运行中/成功/启动期失败——为 null，人读细节走 resultEvaluation） */
    SdkFailureReason failureReason;

    /**
     * 失败/异常叙述细节（日志 statusMap：errorMessage/resultMessage/缺失设备清单；头信息非量，
     * 不走旧字段废弃流程）。执行成功且无异常为 null；statusMap 缺失（存量/人工行）同为 null。
     */
    SdkFailureDetail failureDetail;

    // ===== 过程层 =====

    /** 阶段时间线（qcm_record_phase 子表，seq 升序；无记录时为空列表） */
    List<SdkRecordDetail.PhaseTimeline> phaseTimelines;

    // ===== 判定层 =====

    /** 判定数值因子（标量 + 多点序列 + 拟合曲线；快照缺失项如实 null） */
    Judgement judgement;

    // ===== 工况+溯源层 =====

    /** 关键参数快照（qcm_record_key_param 子表，seq 升序；无记录时为空列表） */
    List<KeyParameter> keyParameters;

    /**
     * 采样窗口起（<strong>整条记录</strong>的采样窗，快照缺失为 null）；
     * 逐点/逐轮的取值窗口在各分型 {@code SdkStability.window}（每点/每轮各自的稳定评估窗），
     * 两级时间上下文不混用。
     */
    Instant samplingStartTime;

    /** 采样窗口止（记录级，语义同 {@link #samplingStartTime}；快照缺失为 null） */
    Instant samplingEndTime;

    /** 仪器名称（分析仪实例，执行完成时冻结当时值，此后设备改名不影响历史） */
    String instrumentName;

    /** 仪器编号（分析仪实例出厂编号，执行完成时冻结当时值） */
    String instrumentNo;

    /** 标气钢瓶快照（来源+编号+浓度一个概念三样齐，受理时定格；O₃ 无钢瓶/未录入时各字段如实 null） */
    SdkStandardGas standardGas;

    /** 满量程（完成时冻结，统一 ppb 落列的结构化量；无冻结为 null） */
    SdkQuantity fullScaleQuantity;

    /**
     * 标气来源（执行受理时定格的钢瓶配置）。
     * @deprecated 走 {@link #getStandardGas()} 的 {@code source}
     */
    @Deprecated
    String gasSource;

    /**
     * 标气编号（执行受理时定格）。
     * @deprecated 走 {@link #getStandardGas()} 的 {@code no}
     */
    @Deprecated
    String gasNo;

    /**
     * 标气浓度（钢瓶档案原值原单位，落库数值不带单位）。
     * @deprecated 走 {@link #getStandardGas()} 的 {@code concentration}（同值+单位成量）
     */
    @Deprecated
    BigDecimal gasConcentration;

    /**
     * 满量程（统一 ppb 落列数值）。
     * @deprecated 走 {@link #getFullScaleQuantity()}（同值+单位成量）
     */
    @Deprecated
    BigDecimal fullScale;

    /** 执行体类型（composer ExecutorType className，与 qc_type 业务枚举正交） */
    String flowType;

    /** 排障关联标识（recordId@startMillis，可机器关联回 composer 日志） */
    String flowExecutionRef;

    // ===== 结论层 =====

    /**
     * 结果评定（兜底人读文本）：供人看的叙事串，<strong>不可机读</strong>——机读判定结论
     * 走 {@link Judgement#getPass()}（布尔判定事实）与 measurement 各分型字段。
     */
    String resultEvaluation;

    /**
     * 判定层：标量 + 多点序列 + 拟合曲线（全部为完成时冻结值）。
     *
     * <p><b>落库原值原单位面（浓度一律 ppb，CO 亦然），过渡期保留</b>：有对应项的字段已标
     * {@code @Deprecated}（javadoc 逐项指向 measurement 目标），下个 major 随旧字段整体删除；
     * 过渡期仅 {@code pass} 是唯一有效读点（判定事实，measurement 无对应项）。溯源/判定事实
     * 与过程字段无对应项的不标。</p>
     */
    @Value
    @Builder
    public static class Judgement {

        /** 计算值（漂移/计算值，落库原值）。
         * @deprecated 走 measurement：零点族 {@code ZeroCheckMeasurement#zeroDrift}、跨度族
         * {@code SpanCheckMeasurement#spanDrift}、转换率 {@code ConversionMeasurement#efficiency}、
         * 精密度 {@code PrecisionMeasurement#rsd}、准确度 {@code AccuracyMeasurement#relativeError}、
         * 人工核查 {@code AuditSpanMeasurement#spanDrift} */
        @Deprecated
        BigDecimal resultValue;

        /** 标准值（单点标气浓度，ppb 原值）。
         * @deprecated 走 measurement：各分型 {@code standardConcentration}（经工厂换算修约） */
        @Deprecated
        BigDecimal stdValue;

        /** 仪器读数（单点，ppb 原值）。
         * @deprecated 走 measurement：单点族 {@code reading}（经工厂换算修约；CO 出 ppm） */
        @Deprecated
        BigDecimal deviceValue;

        /** 核查通过限（落库标量，判定语义为对称区间 ±limit）。
         * @deprecated 走 measurement：各分型 {@code passLimit}（{@code SdkLimit}，零点族形状
         * SYMMETRIC、百分比族 UPPER_ONLY，值经工厂修约） */
        @Deprecated
        BigDecimal checkPassLimit;

        /** 校准通过限（落库标量，判定语义为对称区间 ±limit）。
         * @deprecated 走 measurement：单点族 {@code calibLimit}（{@code SdkLimit}，同上） */
        @Deprecated
        BigDecimal checkCalibLimit;

        /** 是否通过（快照缺失为 null；判定事实——判定层过渡期唯一有效读点，measurement 无对应项） */
        Boolean pass;

        /** 多点/精密度序列：各点标准值（qcm_record_point 子表，seq 升序；无记录时为空列表）。
         * @deprecated 走 measurement：多点/准确度 {@code points[].standardConcentration}
         * （精密度逐轮标气不走点表标准值列，在 {@code rounds[].standardConcentration}，源为判定键 deviceStdGas） */
        @Deprecated
        List<BigDecimal> stdValues;

        /** 多点/精密度序列：各点仪器读数（与 stdValues 等长对齐，ppb 原值）。
         * @deprecated 走 measurement：多点/准确度 {@code points[].reading}、精密度
         * {@code rounds[].readings}（经工厂换算修约） */
        @Deprecated
        List<BigDecimal> deviceValues;

        /** 拟合斜率（多点线性）。
         * @deprecated 走 measurement：多点/准确度 {@code slope}（unitless，经工厂修约） */
        @Deprecated
        BigDecimal slope;

        /** 拟合截距（多点线性，ppb 原值）。
         * @deprecated 走 measurement：多点/准确度 {@code intercept}（浓度单位按气种修约） */
        @Deprecated
        BigDecimal intercept;

        /** 相关系数（多点/精密度）。
         * @deprecated 走 measurement：多点/准确度 {@code correlation}（unitless，经工厂修约） */
        @Deprecated
        BigDecimal correlation;

        /** 设备校准系数快照（分析仪自身的斜率/截距原值，非拟合结果；无快照的存量记录为 null，不给空列表冒充「有」）。
         * @deprecated 走 measurement：各分型 {@code coefficients}（{@code SdkCoefficient}，量经工厂修约） */
        @Deprecated
        List<SdkDeviceCoefficient> deviceCoefficients;

        /** 所用零点漂移（ppb，完成时冻结；未扣零点或存量记录为 null）。
         * @deprecated 走 measurement：跨度族 {@code SpanCheckMeasurement#pairedZeroDrift}、
         * 人工核查 {@code AuditSpanMeasurement#zeroDrift} */
        @Deprecated
        BigDecimal zeroResponsePpb;

        /** 跨度漂移公式：SPAN_MINUS_ZERO（减零点漂移）/ SPAN_ONLY（不减）；空=历史口径（存量记录）。
         * 取值集封闭但按 String 承载：SDK 面只增不改（换枚举=新增 API 面且破坏既有消费方反序列化），
         * 词汇与 composer 侧字符串常量同源，两侧升级解耦。
         * @deprecated 走 measurement：{@code SpanCheckMeasurement#driftFormula}
         * （{@code SdkDriftFormula}，同值枚举化） */
        @Deprecated
        String driftFormula;

        /** 配对的零点记录 id（人工录入或存量记录为 null；配对零点记录此后被删也不影响本快照）。
         * @deprecated 走 measurement：{@code SpanCheckMeasurement#pairedZeroRecordId} */
        @Deprecated
        Long zeroRecordId;

        /** 取值分钟（判定读数所在的 ADM 分钟均值时标，完成时同事务冻结；旧记录为 null）。
         * @deprecated 走 measurement：单点族 {@code reading}/{@code verification}
         * （{@code SdkTimedQuantity#minute}）、序列族 {@code points[].reading}/{@code window} 各条
         * {@code minute} */
        @Deprecated
        Instant deviceValueMinute;

        /** 稳定结论：STABLE=稳定取值 / TIMEOUT=超时取值（同稳定度评估轨迹 outcome 词汇，完成时冻结入列；旧记录为 null）。
         * 取值集封闭但按 String 承载：SDK 面只增不改（换枚举=新增 API 面且破坏既有消费方反序列化），
         * 词汇与 composer 侧轨迹 outcome 字符串常量同源。
         * @deprecated 走 measurement：各分型 {@code stability}（{@code SdkStability#outcome}，
         * {@code SdkStabilityOutcome}：TIMEOUT 等价表达为 UNSTABLE） */
        @Deprecated
        String stabilityOutcome;
    }

    /** 工况层关键参数（qcm_record_key_param 行）；unit 可 null（快照行可能把单位并入 value 呈现）。 */
    @Value
    @Builder
    public static class KeyParameter {

        /** 参数名 */
        String name;

        /** 参数值（字符串呈现；数值语义由 name+unit 界定） */
        String value;

        /** 参数单位（快照未携带时为 null） */
        String unit;

        /** 参考范围（人读） */
        String refRange;
    }
}
