package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 报告机器值与统一修约口径：位数按气种/指标查 composer 统一配置源（CO ppm 3 位、其余 ppb 2 位、
 * 百分比 1 位），HALF_EVEN；报告域不再自带位数常量。
 * 平局样例取超出位数第一位恰为 5 的值，区分 HALF_EVEN（平局取偶）与旧 HALF_UP（平局进位）；
 * 展示串的数字部分必须与机器值恒相等，展示串由机器值派生而非独立格式化。
 *
 * @author coffee
 */
class ReportValueTest {

    @Test
    void reading_halfEvenTiesAtGasDigits() {
        // SO2（"1"）2 位：第三位恰 5 为平局——取偶；HALF_UP 会得 1.24——区分点
        assertEquals(new BigDecimal("1.24"), ReportValue.reading(1.235, "1").getNum());     // 1.235 → 1.24（偶）
        assertEquals(new BigDecimal("1.22"), ReportValue.reading(1.225, "1").getNum());    // 1.225 → 1.22（偶；HALF_UP 得 1.23）
        assertEquals(new BigDecimal("12.34"), ReportValue.reading(12.345, "1").getNum());
        assertEquals(new BigDecimal("12.36"), ReportValue.reading(12.355, "1").getNum());
        assertEquals(2, ReportValue.reading(23.785, "1").getNum().scale(), "SO2 _num 按 2 位输出");
        // CO（"4"）ppm 3 位：第四位恰 5 为平局
        assertEquals(new BigDecimal("40.000"), ReportValue.reading(40000.4, "4").getNum());   // 40.0004 → 40.000
        assertEquals(new BigDecimal("40.002"), ReportValue.reading(40001.5, "4").getNum());   // 40.0015 → 40.002（偶）
    }

    @Test
    void reading_unitFollowsDisplayGas_coDividesBy1000() {
        ReportValue so2 = ReportValue.reading(23.785, "1");                 // "1" = SO2 的 ParameterEnum code（沿既有夹具取值）
        assertEquals("ppb", so2.getUnit()); assertEquals("23.78 ppb", so2.display(), "SO2 2 位");
        ReportValue co = ReportValue.reading(40000d, "4");                  // "4" = CO
        assertEquals("ppm", co.getUnit()); assertEquals(new BigDecimal("40.000"), co.getNum());
        assertEquals("40 ppm", co.display(), "展示串去尾零");
        assertEquals(new BigDecimal("400.00"), ReportValue.reading(400d, "1").getNum());
        assertEquals("400 ppb", ReportValue.reading(400d, "1").display());
    }

    @Test
    void percent_andConcentration_displayDerivedFromNum() {
        ReportValue eff = ReportValue.percent(-50.717754);
        assertEquals("%", eff.getUnit()); assertEquals(new BigDecimal("-50.7"), eff.getNum());
        assertEquals("-50.7 %", eff.display());
        ReportValue gas = ReportValue.concentration(400.5555, "µL/L");
        assertEquals("µL/L", gas.getUnit()); assertEquals(new BigDecimal("400.56"), gas.getNum());
        assertEquals("400.56 µL/L", gas.display());
        ReportValue archive = ReportValue.concentration(400.55, "ppm");
        assertEquals("400.55 ppm", archive.display(), "不超过位数的档案原值展示不变");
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
        assertEquals(1.24d, ReportFormatSupport.roundForDisplay(1.235), 0d);     // 默认位数=SO2 2 位
        assertEquals(1.22d, ReportFormatSupport.roundForDisplay(1.225), 0d);
        assertEquals(40.002d, ReportFormatSupport.roundForDisplay(40001.5 / 1000.0, "4"), 0d, "按气种：CO 3 位");
        assertEquals(2, ReportFormatSupport.DISPLAY_DECIMALS);
        assertEquals(RoundingMode.HALF_EVEN, ReportFormatSupport.DISPLAY_ROUNDING);
        // 既有展示函数：位数随配置源（SO2 口径 2 位）、HALF_EVEN
        assertEquals("23.78", ReportFormatSupport.formatConcDisplayNumber(23.785));
        assertEquals("400.56", ReportFormatSupport.formatConcDisplayNumber(400.5555));
        assertEquals("400.55", ReportFormatSupport.formatConcDisplayNumber(400.55));
    }

    // ==================== 按气种/指标分位数（2026-12-14 统一修约配置源接入） ====================
    //
    // 规范：CO=ppm 3 位；O₃/NO₂/NO/NOx/SO₂=ppb 2 位；百分比类指标（跨度漂移/RSD/D/η）1 位。
    // 位数真相源=composer QcNumericRules（计算层与展示层同一份），报告不得再自带一套常量。

    @Test
    void reading_decimalsFollowGas_so2TwoDigits() {
        ReportValue v = ReportValue.reading(404.1234, "1");          // SO2
        assertEquals(new BigDecimal("404.12"), v.getNum());
        assertEquals(2, v.getNum().scale());
        assertEquals("404.12 ppb", v.display());
    }

    @Test
    void reading_decimalsFollowGas_coThreeDigitsPpm() {
        ReportValue v = ReportValue.reading(40412.34, "4");          // CO：ppb÷1000 显 ppm，3 位
        assertEquals(new BigDecimal("40.412"), v.getNum());
        assertEquals("ppm", v.getUnit());
        assertEquals("40.412 ppm", v.display());
    }

    @Test
    void reading_halfEvenAtGasDigits() {
        // SO2 2 位：404.125 → 平局成双 → 404.12；404.135 → 404.14
        assertEquals(new BigDecimal("404.12"), ReportValue.reading(404.125, "1").getNum());
        assertEquals(new BigDecimal("404.14"), ReportValue.reading(404.135, "1").getNum());
    }

    @Test
    void percent_oneDigit() {
        ReportValue v = ReportValue.percent(0.9425);
        assertEquals(new BigDecimal("0.9"), v.getNum());
        assertEquals("0.9 %", v.display());
        // 平局：5.05 → HALF_EVEN 1 位 → 5.0（0 为偶）；5.15 → 5.2
        assertEquals(new BigDecimal("5.0"), ReportValue.percent(5.05).getNum());
        assertEquals(new BigDecimal("5.2"), ReportValue.percent(5.15).getNum());
    }
}
