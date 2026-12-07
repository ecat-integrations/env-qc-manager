package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 前端质控类型映射守卫：vue-modules 无 JS 单测框架，而前端选项表/文案映射是枚举显示名的
 * 第二承载点（后端枚举改名/新增后前端不同步 = 用户看到旧名、选不到新类型或裸英文内部名）。
 * 本守卫按源码正则提取映射表，与 QualityControlTypeEnum 逐项对锁——任何一侧漂移即红。
 *
 * @author coffee
 */
class FrontendQcTypeMappingGuardTest {

    private static final String VUE_DIR = "src/main/resources/vue-modules/quality-control-manager/views/quality_control/";

    private static String read(String moduleRelativePath) throws IOException {
        Path path = Paths.get(moduleRelativePath);
        assertTrue(Files.isRegularFile(path), "源文件应存在（测试须在模块根目录运行）: " + path.toAbsolutePath());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    /** 计划页两张选项表（弹窗 + 列表筛选）必须与枚举 11 项逐项一致：值 = 内部名、标签 = 显示名。 */
    @Test
    void planTypeOptions_matchEnumNamesAndDisplayNames() throws Exception {
        Map<String, String> expected = new LinkedHashMap<>();
        for (QualityControlTypeEnum e : QualityControlTypeEnum.values()) {
            expected.put(e.getName(), e.getDisplayName());
        }
        for (String f : new String[]{"plan/PlanEditDialog.vue", "plan/index.vue"}) {
            String vue = read(VUE_DIR + f);
            Map<String, String> actual = new LinkedHashMap<>();
            // 正则只认小写内部名，天然排除同文件 INSTRUMENT_OPTIONS / STATUS_OPTIONS 等大写键选项表
            Matcher m = Pattern.compile("\\{ value: '([a-z_0-9]+)', label: '([^']+)' \\}").matcher(vue);
            while (m.find()) {
                actual.put(m.group(1), m.group(2));
            }
            assertEquals(expected, actual, f + " 的 QC_TYPE_OPTIONS 必须与枚举 11 项逐项一致");
        }
    }

    /** 记录详情弹窗两张类型映射与枚举逐项一致：内部名→显示名、落库码→内部名；码 10 不落记录列、不进码表。 */
    @Test
    void detailDialogTypeMappings_matchEnum() throws Exception {
        String vue = read(VUE_DIR + "records/components/ExecutionLogDetailDialog.vue");
        // 同形状的「键: '值'」行在文件别处也有（任务类型/参数编码等映射），必须限定在 const 块内提取防误配
        Map<String, String> texts = extractMappingBlock(vue, "QC_TYPE_TEXTS",
                Pattern.compile("(?m)^\\s*([a-z_0-9]+):\\s*'([^']+)'\\s*,?\\s*$"));
        Map<String, String> codeToKey = extractMappingBlock(vue, "QC_TYPE_CODE_TO_KEY",
                Pattern.compile("(?m)^\\s*(\\d+):\\s*'([a-z_0-9]+)'\\s*,?\\s*$"));

        Map<String, String> expectedTexts = new LinkedHashMap<>();
        for (QualityControlTypeEnum e : QualityControlTypeEnum.values()) {
            expectedTexts.put(e.getName(), e.getDisplayName());
        }
        assertEquals(expectedTexts, texts, "QC_TYPE_TEXTS 必须与枚举 11 项逐项一致");

        // 记录列码表 = 落记录列的码全集（多仪器只检查的码 10 不落记录列，随全集排除）
        Set<String> expectedCodes = new LinkedHashSet<>();
        for (QualityControlTypeEnum e : QualityControlTypeEnum.values()) {
            if (!"10".equals(e.getCode())) {
                expectedCodes.add(e.getCode());
            }
        }
        assertEquals(expectedCodes, codeToKey.keySet(), "QC_TYPE_CODE_TO_KEY 键应恰为落记录列的码 0..9");
        for (Map.Entry<String, String> entry : codeToKey.entrySet()) {
            QualityControlTypeEnum e = QualityControlTypeEnum.fromCode(entry.getKey());
            assertNotNull(e, "码 " + entry.getKey() + " 应能按枚举反查");
            assertEquals(e.getName(), entry.getValue(), "码 " + entry.getKey() + " 应映射到枚举内部名");
        }
    }

    /** 截取「const NAME = { … };」块内文本，再按行模式提取键值对（保持出现次序）。 */
    private static Map<String, String> extractMappingBlock(String vue, String constName, Pattern linePattern) {
        int start = vue.indexOf("const " + constName + " = {");
        assertTrue(start >= 0, constName + " 定义块应存在");
        int end = vue.indexOf("};", start);
        assertTrue(end > start, constName + " 定义块应有闭合");
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = linePattern.matcher(vue.substring(start, end));
        while (m.find()) {
            out.put(m.group(1), m.group(2));
        }
        return out;
    }
}
