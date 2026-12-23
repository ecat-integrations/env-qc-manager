package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * 结果分页查询（设计稿 §1.3）：Builder 拼条件，经
 * {@link QualityControlSdk#queryResultsByFilter(SdkResultQuery)} 读取 {@code List<SdkExecutionResult<M>>} 页切片。
 * 页大小必填、上限沿 {@code queryResults(ResultFilter)} 既有 500 行上限同一常数；index 0 基。
 *
 * <p>约束（构造期强校验，违例即 {@link IllegalArgumentException}）：</p>
 * <ul>
 *   <li>{@code builder(Class)} 给出 7 个 measurement 类型之一，未知类型拒绝；
 *       {@code qcType} 子过滤是该类型对应的质控类型子集，越界即拒（构造期闭环）；</li>
 *   <li>页大小必填且 &gt;0（上限在实现侧与既有查询同一常数校验）；index 0 基；
 *       返回页切片、无总数（短页即末页）；排序 {@code start_time desc, id desc}；</li>
 *   <li>无任何条件等价全表扫，构造期拒绝（沿 {@link ResultFilter} 同一防全表扫纪律）。</li>
 * </ul>
 *
 * @author coffee
 */
public final class SdkResultQuery<M extends SdkMeasurement> {

    /** 分型（builder 类型入参的解析产物，决定 qcType 子过滤的合法子集） */
    private final MeasurementKind kind;

    private final Instant begin;
    private final Instant end;
    private final SdkExecutionStatus executionStatus;
    private final SdkInstrument instrument;
    private final String batchId;
    private final String triggerRequestId;
    private final Long planId;
    private final SdkQcType qcType;
    private final int pageSize;
    private final int pageIndex;

    private SdkResultQuery(Builder<M> b) {
        this.kind = b.kind;
        this.begin = b.begin;
        this.end = b.end;
        this.executionStatus = b.executionStatus;
        this.instrument = b.instrument;
        this.batchId = b.batchId;
        this.triggerRequestId = b.triggerRequestId;
        this.planId = b.planId;
        this.qcType = b.qcType;
        this.pageSize = b.pageSize;
        this.pageIndex = b.pageIndex;
    }

    /** 时间窗起（含，按 {@code qcm_record.start_time} 闭区间） */
    public Instant getBegin() {
        return begin;
    }

    /** 时间窗止（含） */
    public Instant getEnd() {
        return end;
    }

    /** 执行状态过滤（精确） */
    public SdkExecutionStatus getExecutionStatus() {
        return executionStatus;
    }

    /** 受检仪器过滤（精确） */
    public SdkInstrument getInstrument() {
        return instrument;
    }

    /** 批次标识过滤（精确） */
    public String getBatchId() {
        return batchId;
    }

    /** 触发请求标识过滤（精确） */
    public String getTriggerRequestId() {
        return triggerRequestId;
    }

    /** 关联计划 ID 过滤（精确） */
    public Long getPlanId() {
        return planId;
    }

    /** 质控类型子过滤（必须落在分型对应的子集内，构造期已校验） */
    public SdkQcType getQcType() {
        return qcType;
    }

    /** 页大小（必填，0 基翻页的一页行数） */
    public int getPageSize() {
        return pageSize;
    }

    /** 页序号（0 基） */
    public int getPageIndex() {
        return pageIndex;
    }

    /** 分型对应的质控类型子集（实现侧换算存储词汇用） */
    Set<SdkQcType> kindQcTypes() {
        return kind.qcTypes;
    }

    /**
     * 分型对应的质控类型全集（实现侧 SQL 按此圈定行的类型集——不带 qcType 子过滤的查询
     * 也只落本分型类型，混型行在 SQL 边界消除）。
     */
    public Set<SdkQcType> kindTypes() {
        return Collections.unmodifiableSet(kind.qcTypes);
    }

    /** 分型的 measurement 运行时类型（实现侧装配分发与形态校验用；消费方可用于泛型自省）。 */
    public Class<? extends SdkMeasurement> measurementType() {
        return kind.type;
    }

    /**
     * 指定 measurement 分型开始构造：类型必须是本包 7 个 measurement 类之一，
     * 未知类型抛 {@link IllegalArgumentException}。
     */
    public static <M extends SdkMeasurement> Builder<M> builder(Class<M> measurementType) {
        if (measurementType == null) {
            throw new IllegalArgumentException("measurement 类型不能为空");
        }
        for (MeasurementKind kind : MeasurementKind.values()) {
            if (kind.type.equals(measurementType)) {
                return new Builder<>(kind);
            }
        }
        throw new IllegalArgumentException("不是受支持的 measurement 类型: " + measurementType.getName());
    }

    /** Builder：条件方法可任意组合，build() 做全量强校验。 */
    public static final class Builder<M extends SdkMeasurement> {

        private final MeasurementKind kind;
        private Instant begin;
        private Instant end;
        private SdkExecutionStatus executionStatus;
        private SdkInstrument instrument;
        private String batchId;
        private String triggerRequestId;
        private Long planId;
        private SdkQcType qcType;
        private int pageSize = -1;
        private int pageIndex = -1;

        private Builder(MeasurementKind kind) {
            this.kind = kind;
        }

        /** 时间窗（start_time 闭区间 [begin, end]；单边可用 null 让位） */
        public Builder<M> timeRange(Instant begin, Instant end) {
            this.begin = begin;
            this.end = end;
            return this;
        }

        /** 执行状态过滤 */
        public Builder<M> executionStatus(SdkExecutionStatus status) {
            this.executionStatus = status;
            return this;
        }

        /** 受检仪器过滤 */
        public Builder<M> instrument(SdkInstrument instrument) {
            this.instrument = instrument;
            return this;
        }

        /** 批次标识过滤 */
        public Builder<M> batchId(String batchId) {
            this.batchId = batchId;
            return this;
        }

        /** 触发请求标识过滤 */
        public Builder<M> triggerRequestId(String triggerRequestId) {
            this.triggerRequestId = triggerRequestId;
            return this;
        }

        /** 关联计划 ID 过滤 */
        public Builder<M> planId(Long planId) {
            this.planId = planId;
            return this;
        }

        /**
         * 质控类型子过滤：必须是分型对应的质控类型子集成员（如零点分型可筛
         * ZERO_CHECK/ZERO_CHECK_ONLY/MULTI_ZERO_CHECK/MULTI_ZERO_CHECK_ONLY），
         * 越界抛 {@link IllegalArgumentException}——类型与记录列不一致的查询必然查空，
         * 构造期拒绝优于静默空页。
         */
        public Builder<M> qcType(SdkQcType qcType) {
            if (qcType != null && !kind.qcTypes.contains(qcType)) {
                throw new IllegalArgumentException("qcType " + qcType + " 不在分型 " + kind.type.getSimpleName()
                        + " 对应的质控类型集 " + kind.qcTypes + " 内");
            }
            this.qcType = qcType;
            return this;
        }

        /** 分页：size 每页行数（必填且 &gt;0，上限实现侧校验）；index 页序号（0 基，&ge;0） */
        public Builder<M> page(int size, int index) {
            this.pageSize = size;
            this.pageIndex = index;
            return this;
        }

        /** 全量强校验并构造：页必填、index 0 基、至少一个条件（防全表扫）。 */
        public SdkResultQuery<M> build() {
            if (pageSize <= 0) {
                throw new IllegalArgumentException("页大小必填且必须为正整数（page(size, index)）");
            }
            if (pageIndex < 0) {
                throw new IllegalArgumentException("页序号必须 0 基（page(size, index)）");
            }
            if (begin == null && end == null
                    && executionStatus == null && instrument == null
                    && (batchId == null || batchId.trim().isEmpty())
                    && (triggerRequestId == null || triggerRequestId.trim().isEmpty())
                    && planId == null && qcType == null) {
                throw new IllegalArgumentException("查询条件不能全空（至少提供时间窗/执行状态/仪器/批次/触发请求/计划/质控类型之一，防全表扫）");
            }
            return new SdkResultQuery<>(this);
        }
    }

    /**
     * measurement 分型 ↔ SdkQcType 子集（Class ↔ 枚举集映射，设计稿 §1.3）：
     * 包内枚举，实现侧据此把 Class 泛型换成存储词汇。
     */
    enum MeasurementKind {

        /** 零点族四类型（含多仪器与只检查形态），行形态同构 */
        ZERO(ZeroCheckMeasurement.class, EnumSet.of(SdkQcType.ZERO_CHECK, SdkQcType.ZERO_CHECK_ONLY,
                SdkQcType.MULTI_ZERO_CHECK, SdkQcType.MULTI_ZERO_CHECK_ONLY)),

        /** 跨度族两类型（含只检查形态） */
        SPAN(SpanCheckMeasurement.class, EnumSet.of(SdkQcType.SPAN_CHECK, SdkQcType.SPAN_CHECK_ONLY)),

        /** 多点检查 */
        MULTI_POINT(MultiPointMeasurement.class, EnumSet.of(SdkQcType.MULTI_CHECK)),

        /** 精密度检查 */
        PRECISION(PrecisionMeasurement.class, EnumSet.of(SdkQcType.PRECISION_CHECK)),

        /** 准确度检查 */
        ACCURACY(AccuracyMeasurement.class, EnumSet.of(SdkQcType.ACCURACY_CHECK)),

        /** 转换率检查 */
        CONVERSION(ConversionMeasurement.class, EnumSet.of(SdkQcType.CONVERSION_CHECK)),

        /** 人工核查 */
        AUDIT_SPAN(AuditSpanMeasurement.class, EnumSet.of(SdkQcType.AUDIT_SPAN_CHECK));

        final Class<? extends SdkMeasurement> type;
        final Set<SdkQcType> qcTypes;

        MeasurementKind(Class<? extends SdkMeasurement> type, Set<SdkQcType> qcTypes) {
            this.type = type;
            this.qcTypes = qcTypes;
        }
    }
}
