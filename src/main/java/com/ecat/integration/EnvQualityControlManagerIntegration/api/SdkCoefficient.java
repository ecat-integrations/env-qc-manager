package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

/**
 * 设备校准系数（设计稿 §1.3 公共积木）：分析仪单个通道校准前/后的斜率与截距快照，
 * 数值均为 SDK 量（浓度单位按通道气种规则定型），不是裸浮点。
 *
 * <p>词汇澄清：本类 {@code channel} 是<strong>分析仪实例的系数通道</strong>（NOx 分析仪
 * 为 NO 与 NOX 双通道），不是质控气种/受检参数位——后者在 {@code SdkExecutionResult} 头的
 * {@code instrument}；分析仪实例（设备名/出厂编号）在头的
 * {@code instrumentName}/{@code instrumentNo}。「instrument」一词各指其物，不混用。</p>
 *
 * <p>{@code modified}=false 表示校准未改变系数（校准前后同值，报告显示「数值（未修改）」）；
 * 某侧系数不可读时以 {@code unreadableReason} 说明、对应组内量为 null——两种情形互斥：
 * 有原因必有缺失，给值就不给原因。{@code modified} 按<strong>原值</strong>判定（修约前
 * 的快照浮点逐对比较），防止修约后假相等。</p>
 *
 * @author coffee
 */
@Value
@Builder
public class SdkCoefficient {

    /** 通道标识（分析仪实例的系数通道，非质控气种——受检参数位在头 instrument；NOx 分析仪为 NO 与 NOX 两通道） */
    SdkGasChannel channel;

    /** 校准前系数（斜率/截距，截距按通道原生单位只修约；不可读侧为 null） */
    SdkCurveCoefficient before;

    /** 校准后系数（未做校准=与校准前同值；不可读侧为 null） */
    SdkCurveCoefficient after;

    /** 校准是否实际修改了系数（按原值判定；false=校准前后同值或未回填校准后值） */
    boolean modified;

    /** 系数不可读的原因（读到值时为 null） */
    SdkUnreadableReason unreadableReason;
}
