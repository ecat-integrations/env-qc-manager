package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 跨度漂移公式（闭集）：本次漂移数值按哪个公式算出——同一漂移数值两种公式语义不同，
 * 消费方据此解读。词汇=composer {@code CheckResult.DRIFT_FORMULA_*} 字符串常量与
 * qcm 记录列 {@code drift_formula} 落库串逐一同值（两侧升级解耦）。
 *
 * <p>存量历史口径（漂移公式概念引入前的记录）该列与日志键为 null，measurement
 * 对应字段同为 null。</p>
 *
 * @author coffee
 */
public enum SdkDriftFormula {

    /** 已减零点漂移：漂移=(跨度读数−零点漂移−标准值)/标准值×100（带配对零点） */
    SPAN_MINUS_ZERO,

    /** 未减零点漂移：漂移=(跨度读数−标准值)/标准值×100（未配对零点） */
    SPAN_ONLY;

    /**
     * 落库列值/日志键 → 枚举。null 入参抛 IAE：null=存量缺键（调用方先判空再翻译，
     * 缺键与词汇外两类「没有」在装配层分别表达，本方法只认词汇内值）。
     *
     * @throws IllegalArgumentException 词汇外值或 null（带原值，不猜不兜底）
     */
    public static SdkDriftFormula fromStored(String stored) {
        if (stored == null) {
            throw new IllegalArgumentException("漂移公式为空，无法映射");
        }
        try {
            return SdkDriftFormula.valueOf(stored.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知的漂移公式词汇: " + stored, e);
        }
    }
}
