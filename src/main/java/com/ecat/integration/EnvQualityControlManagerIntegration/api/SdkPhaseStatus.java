package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 执行阶段状态（闭集）：质控执行时间线里单个相位的执行结论，词汇=composer
 * {@code PhaseExecutionStatus} 枚举名逐一同值（写侧唯一来源，两侧升级解耦）。
 *
 * <p>出现位置：{@code MultiPointMeasurement.Point#getPhaseStatus()} /
 * {@code AccuracyMeasurement.Point#getPhaseStatus()}（逐构线点相位，派生自头
 * {@code phaseTimelines} 中 {@code phaseCode=point_N} 的行，一致性由锁测试保证）。</p>
 *
 * @author coffee
 */
public enum SdkPhaseStatus {

    /** 已执行完成（带起止时间） */
    COMPLETED,

    /** 按需跳过（未进入执行；无起止时间，如多仪器零点只校准 NEED_CALIBRATION 子集） */
    SKIPPED,

    /** 执行中（有开始无结束） */
    ACTIVE,

    /** 未到达（无起止时间；流程在它之前结束/被停止） */
    PENDING,

    /** 该阶段执行失败导致流程终止 */
    FAILED;

    /**
     * 落库/日志词汇 → 枚举：值域即本枚举名（composer 逐相位显式落库）。null 入参抛 IAE：
     * 存量缺该键的行上层以 null 表达「无显式状态」、不经本方法（缺键与词汇外两类
     * 「没有」在装配层分别表达，本方法只认词汇内值）。
     *
     * @throws IllegalArgumentException 词汇外值或 null（带原值，不猜不兜底）
     */
    public static SdkPhaseStatus fromStored(String stored) {
        if (stored == null) {
            throw new IllegalArgumentException("阶段状态为空，无法映射");
        }
        try {
            return SdkPhaseStatus.valueOf(stored.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知的阶段状态词汇: " + stored, e);
        }
    }
}
