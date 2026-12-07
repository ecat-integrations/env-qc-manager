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
        assertTrue(detail.contains("设备校准系数") && detail.contains("deviceCoeffs"), "记录详情须有设备校准系数小表");
        assertTrue(detail.contains("校准前斜率") && detail.contains("校准后截距"));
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
