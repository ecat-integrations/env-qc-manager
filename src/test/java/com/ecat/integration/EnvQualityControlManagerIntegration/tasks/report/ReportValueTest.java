package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 报告机器值与统一修约口径：位数真相源=composer 统一配置源，报告域不自带位数
 * （ concentration 的不换算位=SO₂ 口径 2 位）；展示串由机器值派生而非独立格式化。
 * 读数/百分比量的工厂位修约语义随改线上收到量工厂与装配面（composer 侧锁测试承载），
 * 本类只锁报告域自家出口。
 *
 * @author coffee
 */
class ReportValueTest {

    @Test
    void concentration_roundsAtPlainConcDecimals_halfEven() {
        // SO₂ 口径 2 位：第三位恰 5 为平局——取偶；HALF_UP 会得 1.24——区分点
        assertEquals(new BigDecimal("1.24"), ReportValue.concentration(1.235, "ppb").getNum());
        assertEquals(new BigDecimal("1.22"), ReportValue.concentration(1.225, "ppb").getNum());
        assertEquals(2, ReportValue.concentration(23.785, "ppb").getNum().scale(), "不换算读出按 2 位收敛");
        // 不超过位数的档案原值展示不变
        assertEquals("400.55 ppm", ReportValue.concentration(400.55, "ppm").display());
        assertEquals("400.56 µL/L", ReportValue.concentration(400.5555, "µL/L").display());
    }

    @Test
    void empty_placeholder_machineNullUnitGiven() {
        ReportValue empty = ReportValue.empty("ppb");
        assertNull(empty.getNum());
        assertEquals("ppb", empty.getUnit());
        assertEquals("", empty.display(), "无值展示串空串");
    }

    @Test
    void of_sdkQuantity_passthroughNoRerounding() {
        // 同源直取：值与单位原样（量工厂已修约），报告侧不得二次修约
        SdkQuantity q = SdkQuantity.builder()
                .value(new BigDecimal("40.000")).unit("ppm").unitName("ppm").decimals(3).build();
        ReportValue v = ReportValue.of(q);
        assertEquals(new BigDecimal("40.000"), v.getNum());
        assertEquals("ppm", v.getUnit());
        assertEquals("40 ppm", v.display(), "展示串去尾零");
    }

    @Test
    void displayNumberPartEqualsNum_forSurvivingFactories() {
        for (ReportValue v : new ReportValue[]{ReportValue.concentration(2.5, "ppm"),
                ReportValue.concentration(23.785, "ppb")}) {
            String numPart = v.display().substring(0, v.display().length() - v.getUnit().length()).trim();
            assertEquals(0, v.getNum().compareTo(new BigDecimal(numPart)), v.display());
        }
    }

    @Test
    void roundForDisplay_isTheSingleRoundingPrimitive() {
        assertEquals(1.24d, ReportFormatSupport.roundForDisplay(1.235), 0d);     // 默认位数=SO2 2 位
        assertEquals(1.22d, ReportFormatSupport.roundForDisplay(1.225), 0d);
        assertEquals(40.002d, ReportFormatSupport.roundForDisplay(40001.5 / 1000.0, "4"), 0d, "按气种：CO 3 位");
        assertEquals(2, ReportFormatSupport.DISPLAY_DECIMALS);
        assertEquals(RoundingMode.HALF_EVEN, ReportFormatSupport.DISPLAY_ROUNDING);
        // 效率位数 2 位（composer 规则源），详情读出面同源引用
        assertEquals(2, ReportFormatSupport.EFFICIENCY_DECIMALS);
        assertEquals(1, ReportFormatSupport.PERCENT_DECIMALS);
    }
}
