package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 前端浓度类展示位数守卫：报告页与记录详情弹窗的浓度类数值一律由后端统一 3 位（HALF_EVEN）
 * 修约后下发，前端只展示、不写死位数——任何 toFixed(2|3|4) 回潮都会让同一数值在不同页面位数分叉。
 * 流量（L/min）与限值区间的固定 1 位展示属非浓度工程量，不在本守卫范围。
 *
 * @author coffee
 */
class FrontendDisplayDecimalsGuardTest {

    private static final Pattern HARDCODED_CONCENTRATION_DECIMALS = Pattern.compile("toFixed\\(\\s*[234]\\s*\\)");

    @Test
    void guardRegex_catchesConcentrationDigitsAndSparesEngineeringQuantities() {
        assertTrue(HARDCODED_CONCENTRATION_DECIMALS.matcher("String(Number(n.toFixed(2)))").find(), "浓度类 2 位必须命中");
        assertTrue(HARDCODED_CONCENTRATION_DECIMALS.matcher("n.toFixed( 4 )").find(), "浓度类 4 位必须命中");
        assertFalse(HARDCODED_CONCENTRATION_DECIMALS.matcher("${n.toFixed(1)} L/min").find(), "非浓度工程量（流量）的 1 位允许");
        assertFalse(HARDCODED_CONCENTRATION_DECIMALS.matcher("Math.abs(n).toFixed(1)").find(), "限值区间的 1 位允许");
    }

    @Test
    void frontend_displaysBackendValues_noHardcodedDecimals() throws IOException {
        Path js = Paths.get("src/main/resources/vue-modules/quality-control-manager/views/quality_control/report/formatReportValue.js");
        assertTrue(Files.exists(js), "渲染函数模块必须存在");
        // 只约束浓度类位数：formatFlowLpm（流量 L/min）与两处限值区间的固定 1 位展示属非浓度工程量，
        // 正则只匹配 2|3|4 位，天然放行
        for (String f : new String[]{"report/ReportD1AuditSpanCheck.vue", "report/ReportD2ZeroSpanCheck.vue", "report/ReportD3MultiCheck.vue",
                "report/ReportD4PrecisionCheck.vue", "report/ReportD5AccuracyCheck.vue", "report/ReportD6ConversionCheck.vue",
                "records/components/ExecutionLogDetailDialog.vue"}) {
            String vue = read(f);
            assertFalse(HARDCODED_CONCENTRATION_DECIMALS.matcher(vue).find(), f + " 浓度类格式化不得写死 toFixed(2|3|4)");
        }
    }

    private static String read(String relativePath) {
        Path path = Paths.get("src/main/resources/vue-modules/quality-control-manager/views/quality_control", relativePath);
        try {
            return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("读取前端源文件失败: " + path, e);
        }
    }
}
