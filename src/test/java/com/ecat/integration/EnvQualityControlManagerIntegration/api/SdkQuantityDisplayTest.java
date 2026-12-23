package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 报告文本 conform 断言：{@link SdkQuantity#display()} 产出报告单元格文本
 * （HALF_EVEN 已修约值去尾零 + 空格 + 单位符号；无值空串）——SDK 调用者复现报告文本
 * 的唯一入口。用例覆盖 CO/SO₂/百分比/去尾零/平局零/无值各一（期望为设计语义手算的
 * 字面文本；报告域同串的交叉对锁随报告改线删除，报告侧文本改由本方法派生）。
 *
 * @author coffee
 */
class SdkQuantityDisplayTest {

    /** CO 读数 25.000 ppm：去尾零 → 「25 ppm」。 */
    @Test
    void coPpm_stripsTrailingZeros() {
        assertEquals("25 ppm", quantity(new BigDecimal("25.000"), "AirVolumeUnit.PPM", "ppm").display());
    }

    /** SO₂ 400.00 ppb → 「400 ppb」。 */
    @Test
    void so2Ppb_matchesReportText() {
        assertEquals("400 ppb", quantity(new BigDecimal("400.00"), "AirVolumeUnit.PPB", "ppb").display());
    }

    /** 百分比负数（-50.7 经工厂 1 位修约的值）：负号与既有小数原样保留。 */
    @Test
    void percent_keepsDecimalsAndSign() {
        assertEquals("-50.7 %", quantity(new BigDecimal("-50.7"), "RatioUnit.PERCENT", "%").display());
    }

    /** 中间位尾零也去掉：12.340 → 「12.34 ppm」。 */
    @Test
    void trailingZeros_strippedMidScale() {
        assertEquals("12.34 ppm", quantity(new BigDecimal("12.340"), "AirVolumeUnit.PPM", "ppm").display());
    }

    /** 修约平局归零形态：0.000 → 「0 ppm」（零值去尾零后为「0」，不空串、不 -0）。 */
    @Test
    void zeroValue_displaysPlainZero() {
        assertEquals("0 ppm", quantity(new BigDecimal("0.000"), "AirVolumeUnit.PPM", "ppm").display());
    }

    /** 无值（哨兵读数）→ 空串（同报告域占位口径）。 */
    @Test
    void nullValue_displaysEmpty() {
        assertEquals("", quantity(null, "AirVolumeUnit.PPM", "ppm").display());
    }

    private static SdkQuantity quantity(BigDecimal value, String unit, String unitName) {
        return SdkQuantity.builder()
                .value(value)
                .unit(unit)
                .unitName(unitName)
                .decimals(3)
                .build();
    }
}
