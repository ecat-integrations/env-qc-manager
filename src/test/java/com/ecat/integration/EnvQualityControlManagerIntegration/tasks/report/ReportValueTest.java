package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 报告机器值与统一修约口径：3 位小数、HALF_EVEN（对齐 ADM 默认显示精度）是全报告域唯一舍入源。
 * 平局样例取第四位小数恰为 5 的值，区分 HALF_EVEN（平局取偶）与旧 HALF_UP（平局进位）；
 * 展示串的数字部分必须与机器值恒相等，展示串由机器值派生而非独立格式化。
 *
 * @author coffee
 */
class ReportValueTest {

    @Test
    void reading_halfEvenTiesThreeDecimals() {
        assertEquals(new BigDecimal("1.234"), ReportValue.reading(1.2345, "1").getNum());  // 平局取偶；HALF_UP 会得 1.235——区分点
        assertEquals(new BigDecimal("1.236"), ReportValue.reading(1.2355, "1").getNum());  // 平局取偶（前一位 5 为奇，进位）
        assertEquals(new BigDecimal("12.344"), ReportValue.reading(12.3445, "1").getNum());
        assertEquals(new BigDecimal("12.346"), ReportValue.reading(12.3455, "1").getNum());
        assertEquals(new BigDecimal("23.785"), ReportValue.reading(23.785, "1").getNum());
        assertEquals(3, ReportValue.reading(23.785, "1").getNum().scale(), "_num 按 3 位输出");
    }

    @Test
    void reading_unitFollowsDisplayGas_coDividesBy1000() {
        ReportValue so2 = ReportValue.reading(23.785, "1");                 // "1" = SO2 的 ParameterEnum code（沿既有夹具取值）
        assertEquals("ppb", so2.getUnit()); assertEquals("23.785 ppb", so2.display());
        ReportValue co = ReportValue.reading(40000d, "4");                  // "4" = CO
        assertEquals("ppm", co.getUnit()); assertEquals(new BigDecimal("40.000"), co.getNum());
        assertEquals("40 ppm", co.display(), "展示串去尾零");
        assertEquals(new BigDecimal("400.000"), ReportValue.reading(400d, "1").getNum());
        assertEquals("400 ppb", ReportValue.reading(400d, "1").display());
    }

    @Test
    void percent_andConcentration_displayDerivedFromNum() {
        ReportValue eff = ReportValue.percent(-50.717754);
        assertEquals("%", eff.getUnit()); assertEquals(new BigDecimal("-50.718"), eff.getNum());
        assertEquals("-50.718 %", eff.display());
        ReportValue gas = ReportValue.concentration(400.5555, "µL/L");
        assertEquals("µL/L", gas.getUnit()); assertEquals(new BigDecimal("400.556"), gas.getNum());
        assertEquals("400.556 µL/L", gas.display());
        ReportValue archive = ReportValue.concentration(400.55, "ppm");
        assertEquals("400.55 ppm", archive.display(), "不超过 3 位的档案原值展示不变");
        ReportValue empty = ReportValue.empty("ppb");
        assertNull(empty.getNum()); assertEquals("ppb", empty.getUnit()); assertEquals("", empty.display());
    }

    @Test
    void displayNumberPartEqualsNum_forEveryFactory() {
        for (ReportValue v : new ReportValue[]{ReportValue.reading(0.35, "1"), ReportValue.reading(-0.0004, "4"),
                ReportValue.percent(1.0055), ReportValue.concentration(2.5, "ppm")}) {
            String numPart = v.display().substring(0, v.display().length() - v.getUnit().length()).trim();
            assertEquals(0, v.getNum().compareTo(new BigDecimal(numPart)), v.display());
        }
        assertEquals("0 ppb", ReportValue.reading(-0.0004, "1").display(), "负零不露出");
    }

    @Test
    void roundForDisplay_isTheSingleRoundingPrimitive() {
        assertEquals(1.234d, ReportFormatSupport.roundForDisplay(1.2345), 0d);
        assertEquals(1.236d, ReportFormatSupport.roundForDisplay(1.2355), 0d);
        assertEquals(3, ReportFormatSupport.DISPLAY_DECIMALS);
        assertEquals(RoundingMode.HALF_EVEN, ReportFormatSupport.DISPLAY_ROUNDING);
        // 既有展示函数改派生后的可见变化：2 位 HALF_UP → 3 位 HALF_EVEN
        assertEquals("23.785", ReportFormatSupport.formatConcDisplayNumber(23.785));
        assertEquals("400.556", ReportFormatSupport.formatConcDisplayNumber(400.5555));
        assertEquals("400.55", ReportFormatSupport.formatConcDisplayNumber(400.55));
    }
}
