package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 前端跨度漂移/设备系数展示守卫：vue-modules 无 JS 单测框架，零跨报告说明行、记录详情
 * 设备校准系数小表与计划表单「设备零点漂移」输入是本轮新事实的第二承载点——键名/常量漂移
 * 即用户看不到新事实或输入框错出现在非跨度族类型下。本守卫按源码断言锁住承载点。
 *
 * @author coffee
 */
class FrontendSpanZeroGuardTest {

    private static final String VUE_DIR = "src/main/resources/vue-modules/quality-control-manager/views/quality_control/";

    private static String read(String moduleRelativePath) throws IOException {
        Path path = Paths.get(VUE_DIR + moduleRelativePath);
        assertTrue(Files.isRegularFile(path), "源文件应存在（测试须在模块根目录运行）: " + path.toAbsolutePath());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    @Test
    void reportAndDetailDialog_renderNewKeys() throws Exception {
        String d2 = read("report/ReportD2ZeroSpanCheck.vue");
        assertTrue(d2.contains("span_zero_note"), "零跨报告组件须渲染说明行键");
        String detail = read("records/components/ExecutionLogDetailDialog.vue");
        // 系数小表同源（展示口径 E 表）：数据源=详情信封 measurement.data.coefficients，不再直读 device_coeffs 列
        assertTrue(detail.contains("设备校准系数") && detail.contains("measurement?.data?.coefficients"),
                "记录详情须有设备校准系数小表且读详情信封 measurement.coefficients");
        assertFalse(detail.contains("deviceCoeffs"), "系数小表不得回退直读 device_coeffs 列");
        assertTrue(detail.contains("校准前斜率") && detail.contains("校准后截距"));
        // 多仪器零点落库即有逐台系数（measurement 零点族同一装配，每气通道一行）——
        // 适用类型须含 multi 两键；「通道」列是分台依据（每气一台分析仪）
        assertTrue(Pattern.compile(
                        "DEVICE_COEFF_TYPES\\s*=\\s*\\[[^\\]]*'multi_zero_check'[^\\]]*'multi_zero_check_only'[^\\]]*\\];")
                .matcher(detail).find(), "系数小表适用类型须含多仪器零点两形态（multi 零点有逐台系数快照）");
        assertTrue(Pattern.compile("<el-table-column label=\"通道\" prop=\"channel\"").matcher(detail).find(),
                "系数小表须有通道列（多气体逐行分台）");
        for (String key : new String[]{"zeroRecordId", "zeroResponsePpb", "zeroResponseMinute", "zeroResponseSource"}) {
            assertTrue(Pattern.compile("(?m)^\\s*" + key + ": '").matcher(detail).find(), "任务参数标签缺: " + key);
        }
        // 漂移换算禁前端舍入（修约只在后端）：Math.round 的 4 位截断会把小漂移抹成假零（0.03 ppb→"0 ppm"）；
        // 只锁 formatDriftResponsePpb 函数体——percent 序列整数百分比缩放的既有 Math.round 不属此列
        int driftFn = detail.indexOf("function formatDriftResponsePpb");
        assertTrue(driftFn >= 0, "所减零点漂移格式化函数应存在");
        int driftFnEnd = detail.indexOf("\n}", driftFn);
        assertTrue(driftFnEnd > driftFn, "漂移格式化函数体应有闭合");
        assertFalse(detail.substring(driftFn, driftFnEnd).contains("Math.round("),
                "所减零点漂移的 ppm 换算只许 ÷1000 直出，禁前端舍入");
    }

    @Test
    void detailDialog_fetchChain_mergesMeasurementEnvelope() throws Exception {
        String detail = read("records/components/ExecutionLogDetailDialog.vue");
        // 详情响应是顶层信封 {code,msg,data:记录,measurement}（QcmRecordController）：取数链若只
        // Object.assign(data) 而不把顶层 measurement 赋进 row，deviceCoeffRows 读
        // row.measurement 恒 undefined，系数小表对真实记录恒显占位行——锁住信封进 row 的语句形态
        assertTrue(Pattern.compile("row\\.value\\.measurement\\s*=\\s*resRow\\.measurement").matcher(detail).find(),
                "详情取数链须把响应顶层 measurement 信封赋进 row.value（缺失则系数小表恒占位）");
    }

    @Test
    void planDialog_hasManualZeroInput_forSpanFamilyOnly() throws Exception {
        String vue = read("plan/PlanEditDialog.vue");
        assertTrue(vue.contains("zeroResponseManualPpb") && vue.contains("设备零点漂移"));
        // 输入只在跨度两类型下出现：模板条件引用常量，不逐个写字面类型名；人工核查不属跨度族
        assertTrue(vue.contains("const SPAN_ZERO_INPUT_TYPES = ['span_check', 'span_check_only'];"));
        assertTrue(Pattern.compile("v-if=\"[^\"]*SPAN_ZERO_INPUT_TYPES[^\"]*\"").matcher(vue).find());
        assertTrue(vue.contains("form.zeroResponseManualPpb = null"), "切换到非跨度族类型须清空");
        // 清空是条件式：仅切到非跨度两形态才清（span_check ↔ span_check_only 互切输入框仍在，不得清）
        assertTrue(Pattern.compile(
                        "if \\(!SPAN_ZERO_INPUT_TYPES\\.includes\\(form\\.qcType\\)\\) \\{\\s*form\\.zeroResponseManualPpb = null;")
                .matcher(vue).find(), "清空须以「非跨度族才清」的条件式出现（互切不清）");
    }
}
