package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDurationKey;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 前端稳定度参数守卫：vue-modules 无 JS 单测框架，计划表单的时长项表、详情弹窗的取值分钟/稳定结论、
 * 报告页的分钟小字是「取值分钟」链路的三个前端承载点——后端键集漂移后前端不同步 = 用户配置废弃键、
 * 看不到取值分钟或时区显示错乱。本守卫按源码正则与 {@link SdkDurationKey} 对锁，任何一侧漂移即红。
 *
 * @author coffee
 */
class FrontendDurationKeyGuardTest {

    private static final String VUE_DIR = "src/main/resources/vue-modules/quality-control-manager/views/quality_control/";

    private static String read(String moduleRelativePath) throws IOException {
        Path path = Paths.get(VUE_DIR + moduleRelativePath);
        assertTrue(Files.isRegularFile(path), "源文件应存在（测试须在模块根目录运行）: " + path.toAbsolutePath());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    /** 计划表单时长项表：键全集 ⊆ 非废弃枚举键，七个稳定度键一个不缺；复测两项钉在三个检查及校准类型上。 */
    @Test
    void planDialog_durationTable_hasSevenStableKeys_noDeprecatedKeys() throws Exception {
        String vue = read("plan/PlanEditDialog.vue");
        Set<String> tableKeys = new HashSet<>();
        Matcher m = Pattern.compile("\\{ key: '([A-Za-z]+)', label:").matcher(vue);
        while (m.find()) {
            tableKeys.add(m.group(1));
        }
        Set<String> live = Arrays.stream(SdkDurationKey.values()).filter(k -> !k.isDeprecated())
                .map(SdkDurationKey::getKey).collect(Collectors.toSet());
        assertTrue(live.containsAll(tableKeys), "表单时长项必须都是非废弃键: " + tableKeys);
        for (String k : new String[]{"stableMaxWaitSeconds", "stableWindowSize", "stableThresholdPpb", "verificationMaxWaitSeconds",
                "verificationWindowSize", "minuteDataPollSeconds", "minuteDataGraceSeconds"}) {
            assertTrue(tableKeys.contains(k), "缺稳定度参数项: " + k);
        }
        assertTrue(vue.contains("const VERIFICATION_PARAM_TYPES = ['zero_check', 'span_check', 'multi_zero_check'];"), "复测项只对三个检查及校准类型出现");
        // 钉住复测行的适用域写法：applicableTypes 必须引用常量——散写同清单会在常量改名时静默脱钩
        assertTrue(vue.contains("applicableTypes: t => VERIFICATION_PARAM_TYPES.includes(t)"), "复测两项的 applicableTypes 须引用 VERIFICATION_PARAM_TYPES 常量");
        assertTrue(vue.contains("title=\"稳定度参数\""));
    }

    /** 详情弹窗取值分钟/稳定结论/轨迹表 + 全部枚举键（含废弃键）任务参数标签 + 五报告页分钟小字。 */
    @Test
    void detailDialogAndReports_renderMinuteAndStability() throws Exception {
        String detail = read("records/components/ExecutionLogDetailDialog.vue");
        // 稳定度分钟的承载点=「稳定数据」表的 windowMinutes 时间列（逐次评估的「评估分钟」列已随轨迹表移除，
        // 详情只展示最后一次评估）；取值分钟/稳定结论仍在参数列表
        assertTrue(detail.contains("deviceValueMinute") && detail.contains("稳定结论") && detail.contains("windowMinutes"));
        for (SdkDurationKey k : SdkDurationKey.values()) {                      // 含废弃键：存量记录的任务参数仍须可读
            assertTrue(Pattern.compile("(?m)^\\s*" + k.getKey() + ": '").matcher(detail).find(), "任务参数标签缺: " + k.getKey());
        }
        for (String f : new String[]{"ReportD2ZeroSpanCheck.vue", "ReportD3MultiCheck.vue", "ReportD4PrecisionCheck.vue", "ReportD5AccuracyCheck.vue", "ReportD6ConversionCheck.vue"}) {
            assertTrue(read("report/" + f).contains("_minute") && read("report/" + f).contains("minuteClock"), f + " 须显示取值分钟且按串内偏移显示");
        }
        // minuteClock 按「串自带偏移」取 HH:mm 的正则须含秒段：漏秒形态匹配不了 2026-12-07T08:05:00+08:00，会静默不渲染小字
        Matcher clock = Pattern.compile("\\):\\\\d\\{2\\}\\[\\+-]").matcher(read("report/formatReportValue.js"));
        assertTrue(clock.find(), "minuteClock 正则须含秒段（T HH:mm:ss + 偏移形态），漏秒则带偏移串永不渲染");
    }
}
