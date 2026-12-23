package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 跨度检查所用零点漂移的来源（闭集）：词汇=qcm 记录列 {@code zero_response_source}
 * 落库串逐一同值（编排器写入，常量住配对服务）。跨度未减零点的情形（未配到零点/
 * 存量历史口径）该列为 null，measurement 对应字段同为 null——不设 NONE 常量，
 * 「没有」用 null 表达、不造永不出现的词。
 *
 * @author coffee
 */
public enum SdkZeroDriftSource {

    /** 系统配对：配对到同日历史零点记录的漂移读数（带配对零点记录 id） */
    PAIRED,

    /** 人工录入：触发/执行时人工给定的零点漂移值（无零点记录可指） */
    MANUAL;

    /**
     * 落库列值 → 枚举。null 入参抛 IAE：null=存量缺键（调用方先判空再翻译，
     * 缺键与词汇外两类「没有」在装配层分别表达，本方法只认词汇内值）。
     *
     * @throws IllegalArgumentException 词汇外值或 null（带原值，不猜不兜底）
     */
    public static SdkZeroDriftSource fromStored(String stored) {
        if (stored == null) {
            throw new IllegalArgumentException("零点漂移来源为空，无法映射");
        }
        try {
            return SdkZeroDriftSource.valueOf(stored.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知的零点漂移来源词汇: " + stored, e);
        }
    }
}
