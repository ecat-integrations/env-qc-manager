package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import java.util.Locale;

/**
 * 设备系数不可读的结构化原因（闭集）：词汇=composer 系数快照 reason 串逐一同值
 * （斜率/截距读不到时落该侧原因，读到值时为 null——有值不给原因，互斥）。
 *
 * @author coffee
 */
public enum SdkUnreadableReason {

    /** 属性缺失：分析仪未上报该系数属性 */
    MISSING,

    /** 型号不提供：该分析仪型号设计上没有该系数 */
    UNSUPPORTED,

    /** 其它读取异常：读取链路失败（只留痕不改变质控判定） */
    UNREADABLE;

    /**
     * 系数快照 reason 串（小写词汇）→ 枚举。null 入参原样返回 null：本字段的「没有」=
     * 系数可读无原因（与轨迹/来源类字段「没有」=存量缺键不同义——可读是无原因的合法常态）。
     *
     * @throws IllegalArgumentException 词汇外值（带原值，不猜不兜底）
     */
    public static SdkUnreadableReason fromStored(String stored) {
        if (stored == null) {
            return null;
        }
        try {
            return SdkUnreadableReason.valueOf(stored.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知的系数不可读原因词汇: " + stored, e);
        }
    }
}
