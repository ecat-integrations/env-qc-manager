package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 稳定度取数结局（闭集）：取数环节「稳定即停」评估的结论。词汇源=composer 稳定度轨迹
 * outcome（STABLE/TIMEOUT，锁测试钉住包含关系），按评估内容折叠为四值：
 *
 * <ul>
 *   <li>轨迹有逐次评估 → STABLE / UNSTABLE 按轨迹原词（TIMEOUT=到时仍未稳定、取最新有值分钟）；</li>
 *   <li>轨迹无逐次评估且原词 TIMEOUT → {@link #TIMEOUT}（到点收尾但没有任何评估发生——
 *       「超时」与「无可评估窗口」是两件事，分立呈现）；</li>
 *   <li>轨迹无逐次评估且原词 STABLE → {@link #NOT_EVALUABLE}（无可评估窗口）。</li>
 * </ul>
 *
 * <p>轨迹整体缺失（存量记录/未产生评估）不走折叠——{@code SdkStability} 本身如实 null。</p>
 *
 * @author coffee
 */
public enum SdkStabilityOutcome {

    /** 判稳提前结束（评估窗口波动小于阈值） */
    STABLE,

    /** 到时仍未稳定、取最新有值分钟结束（有逐次评估时 composer 原词 TIMEOUT 的等价表达） */
    UNSTABLE,

    /** 无可评估窗口（轨迹原词 STABLE 但没有任何逐次评估，波动 P/窗口如实为空） */
    NOT_EVALUABLE,

    /** 超时收尾且无逐次评估（composer 原词 TIMEOUT 但无任何评估发生） */
    TIMEOUT;

    /** composer 原词 STABLE */
    private static final String TRACE_STABLE = "STABLE";

    /** composer 原词 TIMEOUT */
    private static final String TRACE_TIMEOUT = "TIMEOUT";

    /**
     * 轨迹结局折叠（装配唯一入口消费）：词汇先验（原词外 IAE 带原值），再按有无逐次评估折叠——
     * 有评估按原词映射（TIMEOUT→UNSTABLE）；无评估时 TIMEOUT→{@link #TIMEOUT}、STABLE→{@link #NOT_EVALUABLE}。
     *
     * @param traceOutcome composer 稳定度轨迹 outcome 原词
     * @param hasEvaluations 轨迹是否携带逐次评估
     * @throws IllegalArgumentException 词汇外原词（带原值，不猜不兜底）
     */
    public static SdkStabilityOutcome fromTrace(String traceOutcome, boolean hasEvaluations) {
        if (!TRACE_STABLE.equals(traceOutcome) && !TRACE_TIMEOUT.equals(traceOutcome)) {
            throw new IllegalArgumentException("未知的稳定度结局词汇: " + traceOutcome);
        }
        if (hasEvaluations) {
            return TRACE_STABLE.equals(traceOutcome) ? STABLE : UNSTABLE;
        }
        return TRACE_TIMEOUT.equals(traceOutcome) ? TIMEOUT : NOT_EVALUABLE;
    }
}
