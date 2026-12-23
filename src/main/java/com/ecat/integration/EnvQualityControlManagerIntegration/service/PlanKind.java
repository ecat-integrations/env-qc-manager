package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvQualityControlManagerIntegration.api.AccuracyParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AuditSpanParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ConversionParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiPointParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiZeroParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.PrecisionParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcType;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SpanParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroParams;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * 计划参数分型 ↔ 质控类型全函数映射（计划 DTO 类型化设计稿 §2，与结果面 MeasurementKind
 * 同手法）：每种质控类型恰对应一个 {@link SdkQcParams} 子类，子类集是闭集——闭集由
 * classpath 扫描锁测试守卫（8 个 final 子类、构造器非 public），全函数性（SdkQcType 每值
 * 恰落一个分型）同由锁测试钉住。实现内映射（不进 api 面），保存入口形态把关与读回装配共用。
 *
 * <p>分型粒度以计划保存校验器的类型矩阵为准：浓度只在跨度族与人工核查必填、多仪器零点
 * 禁浓度（无字段）、校准策略只在三个校准类可设、量程百分比只在多点/准确度可设——
 * 字段不出现在子类上即「该类型不可设」，比运行期拒绝更早挡住。</p>
 *
 * @author coffee
 */
enum PlanKind {

    /** 零点检查及校准 / 零点检查（单仪器零点族） */
    ZERO(ZeroParams.class, SdkQcType.ZERO_CHECK, SdkQcType.ZERO_CHECK_ONLY),

    /** 多仪器零点检查及校准 / 多仪器零点检查（1~4 台，零点浓度禁设） */
    MULTI_ZERO(MultiZeroParams.class, SdkQcType.MULTI_ZERO_CHECK, SdkQcType.MULTI_ZERO_CHECK_ONLY),

    /** 跨度检查及校准 / 跨度检查（浓度必填族） */
    SPAN(SpanParams.class, SdkQcType.SPAN_CHECK, SdkQcType.SPAN_CHECK_ONLY),

    /** 人工核查（浓度必填；无零点漂移与校准策略） */
    AUDIT_SPAN(AuditSpanParams.class, SdkQcType.AUDIT_SPAN_CHECK),

    /** 多点检查（量程百分比可选） */
    MULTI_POINT(MultiPointParams.class, SdkQcType.MULTI_CHECK),

    /** 准确度检查（量程百分比可选） */
    ACCURACY(AccuracyParams.class, SdkQcType.ACCURACY_CHECK),

    /** 精密度检查（参数全在时长覆盖） */
    PRECISION(PrecisionParams.class, SdkQcType.PRECISION_CHECK),

    /** 转换率检查（仪器锁 NOx；参数全在时长覆盖） */
    CONVERSION(ConversionParams.class, SdkQcType.CONVERSION_CHECK);

    /** 分型对应的参数子类（保存入口 instanceof 把关 + 读回装配分发） */
    final Class<? extends SdkQcParams> type;

    /** 分型覆盖的质控类型集 */
    final Set<SdkQcType> qcTypes;

    PlanKind(Class<? extends SdkQcParams> type, SdkQcType... qcTypes) {
        this.type = type;
        this.qcTypes = Collections.unmodifiableSet(EnumSet.copyOf(Arrays.asList(qcTypes)));
    }

    /** 质控类型 → 参数分型。SdkQcType 每值必有行（全函数性由锁测试守卫）；落空即结构被破坏，显式报错。 */
    static PlanKind of(SdkQcType qcType) {
        if (qcType != null) {
            for (PlanKind kind : values()) {
                if (kind.qcTypes.contains(qcType)) {
                    return kind;
                }
            }
        }
        throw new IllegalArgumentException("质控类型没有对应的参数分型: " + qcType);
    }
}
