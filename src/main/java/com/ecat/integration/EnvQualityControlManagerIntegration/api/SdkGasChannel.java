package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 分析仪系数通道（闭集）：设备系数快照（{@code SdkCoefficient}）的通道标识。词汇=
 * composer 系数快照的 channel 串逐一同值——单通道气体为 SO2/CO/O3，NOx 分析仪为
 * NO 与 NOX 两个独立通道（分析仪自己按双通道读取与回填，与质控参数侧「NO₂/NOx 归一
 * 走 NO 通道」是两回事：本词是仪器实例的通道，不是质控气种）。
 *
 * <p>系数量化（截距单位/位数）按通道经气种规则解析：NOX 通道归一 NO 气种
 * （ppb 3 位），其余按名直取——每个常量都可解析是锁测试断言面。</p>
 *
 * @author coffee
 */
public enum SdkGasChannel {

    /** 二氧化硫通道 */
    SO2,

    /** 一氧化碳通道（分析仪原生 ppm 口径） */
    CO,

    /** 氮氧化物分析仪 NO 通道 */
    NO,

    /** 氮氧化物分析仪 NOX 通道（量化时归一 NO 气种规则） */
    NOX,

    /** 臭氧通道 */
    O3;

    /**
     * 系数快照 channel 串 → 枚举。null 入参抛 IAE：null=存量缺键（调用方先判空再翻译，
     * 缺键与词汇外两类「没有」在装配层分别表达，本方法只认词汇内值）。
     *
     * @throws IllegalArgumentException 词汇外值或 null（带原值，不猜不兜底）
     */
    public static SdkGasChannel fromStored(String stored) {
        if (stored == null) {
            throw new IllegalArgumentException("系数通道为空，无法映射");
        }
        try {
            return SdkGasChannel.valueOf(stored.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知的系数通道词汇: " + stored, e);
        }
    }
}
