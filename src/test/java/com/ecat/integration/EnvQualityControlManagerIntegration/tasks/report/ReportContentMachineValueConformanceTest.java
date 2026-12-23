package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 报告机器值三键一致性机检（AC2-01/AC2-02 的 L1 守卫）：
 * 对六类报告真实生成的 report_content 逐键核对「数值+单位展示串 ⇔ _num/_unit 兄弟键」——
 * 数字部分与 _num 数值相等、单位词与 _unit 相等、列表三键等长且逐位「展示空 ⇔ _num null」；
 * 展示口径 A/D 表（2026-12-24）增两形态：曲线 a/b/r 裸值格（纯数字无单位词，与 _num 比数）
 * 与空值占位半角 {@code -}（视同空格，占位 ⇔ _num null）。
 * 另按清单硬断言多点/准确度曲线键 a_num/b_num/r_num 在位。命中数下限断言防空跑，
 * 四连负向自检证明检查器有牙（删键/改值/清空/档案单位改动都能红）。
 * <p>约定口径：人工核查的跨度漂移无源恒空（composer 人工核查链路不产出漂移，无漂移源可算），
 * 机检按「展示占位 → _num null」放行且计入命中，不判违例；量值传递报告无数值键，零命中对照。</p>
 *
 * @author coffee
 */
class ReportContentMachineValueConformanceTest {

    /** 判定「数值+单位」展示串：可选负号 + 数字 + 可选空格 + 非数字非空白单位词（大小写不敏感；覆盖 ppm/ppb/%/µL/L/mg/m³ 等档案单位）。 */
    private static final Pattern VALUE_WITH_UNIT = Pattern.compile("^-?\\d+(\\.\\d+)?\\s*[^\\d\\s]+$");

    /** 同一形态加捕获组（数字段/单位段）——与 VALUE_WITH_UNIT 语义一致，仅供拆分展示串，须同改。 */
    private static final Pattern DISPLAY_SPLIT = Pattern.compile("^(-?\\d+(?:\\.\\d+)?)\\s*([^\\d\\s]+)$");

    /** 系数类裸值格（A 表：斜率/截距/相关系数不带单位）：纯数字串，与 _num 比数、不比单位。 */
    private static final Pattern DISPLAY_BARE = Pattern.compile("^-?\\d+(\\.\\d+)?$");

    /** 空值占位（D 表统一半角横杠）：视同空展示位，核对 _num 为 null。 */
    private static final Pattern DISPLAY_PLACEHOLDER = Pattern.compile("-");

    /**
     * 文本键白名单：纯文本/结构性键不参与匹配（形态随内容而异，非规则化「数值+单位」字段）；
     * {@code key_parameters} 是自有 name/value/unit 结构，整支跳过。
     */
    private static final Set<String> TEXT_KEYS = new HashSet<>(Arrays.asList(
            "title", "component", "report_display_type", "point_name", "formula",
            "calibration_result", "audit_result", "result_evaluation", "remark",
            "qc_stamp", "filer", "reviewer", "key_parameters"));

    /** 多点/准确度曲线的机器键清单：内容里出现 calibration_curve 即按此清单硬断言键在位（裸值口径下 a/b/r 均不配单位键）。 */
    private static final List<String> CURVE_CHECK_KEYS = Arrays.asList("a_num", "b_num", "r_num");

    /** 检查器唯一入口：返回违例清单（空 = 该报告内容通过机检）。 */
    static List<String> violations(Map<String, Object> content) {
        Walk walk = new Walk();
        walk.map(content);
        walk.curveChecklist(content);
        return walk.violations;
    }

    /** 命中数 = 机检真正核对过的键位数（匹配展示串 + 空串占位 + 非空列表 + 曲线清单三项），供下限断言防空跑。 */
    static int machineValueHitCount(Map<String, Object> content) {
        Walk walk = new Walk();
        walk.map(content);
        walk.curveChecklist(content);
        return walk.hits;
    }

    /** 单趟递归同时收集违例与命中数：Map 逐键、List 逐元素（元素为 Map 则下钻），白名单键整支跳过。 */
    private static final class Walk {
        private final List<String> violations = new ArrayList<>();
        private int hits;

        private void map(Map<?, ?> m) {
            for (Map.Entry<?, ?> entry : m.entrySet()) {
                String key = String.valueOf(entry.getKey());
                Object value = entry.getValue();
                if (key.endsWith("_num")) {
                    String base = key.substring(0, key.length() - "_num".length());
                    if (!m.containsKey(base)) {
                        violations.add(key + ": 基键 " + base + " 不存在");
                    }
                    continue;
                }
                if (key.endsWith("_unit") || isTextKey(key)) {
                    continue;
                }
                if (value instanceof Map) {
                    map((Map<?, ?>) value);
                } else if (value instanceof List) {
                    list(key, (List<?>) value, m);
                } else if (value instanceof String) {
                    scalar(key, (String) value, m);
                }
            }
        }

        /** 标量键：展示串命中「数值+单位」→ 核对 _num 数值与 _unit 单位词；裸值格（系数类，无单位词）
         * → 核对 _num 数值；占位横杠/空串且有 _num 兄弟 → 核对 _num 为 null。 */
        private void scalar(String key, String display, Map<?, ?> owner) {
            Matcher split = DISPLAY_SPLIT.matcher(display);
            if (split.matches()) {
                machineNumber(key + "_num", new BigDecimal(split.group(1)), owner);
                if (owner.containsKey(key + "_unit")) {
                    machineUnit(key + "_unit", split.group(2), owner);
                }
                hits++;
            } else if (DISPLAY_BARE.matcher(display).matches() && owner.containsKey(key + "_num")) {
                machineNumber(key + "_num", new BigDecimal(display), owner);
                hits++;
            } else if (isDisplayEmpty(display)) {
                if (owner.containsKey(key + "_num") && owner.get(key + "_num") != null) {
                    violations.add(key + "_num: 展示占位但机器值非 null（" + owner.get(key + "_num") + "）");
                }
                hits++;
            }
        }

        /** 空展示位判定：空串或统一占位横杠（D 表）视同空。 */
        private static boolean isDisplayEmpty(String cell) {
            return cell == null || cell.trim().isEmpty() || DISPLAY_PLACEHOLDER.matcher(cell.trim()).matches();
        }

        /** 列表键：元素为 Map 属结构容器（下钻即返回）；字符串列表按数值列表核对三键等长与逐位对应。 */
        private void list(String key, List<?> display, Map<?, ?> owner) {
            boolean hasMapElement = false;
            for (Object element : display) {
                if (element instanceof Map) {
                    hasMapElement = true;
                    map((Map<?, ?>) element);
                }
            }
            if (hasMapElement) {
                return;
            }
            Object numObj = owner.get(key + "_num");
            if (!owner.containsKey(key + "_num")) {
                if (anyPositionMatches(display)) {
                    violations.add(key + ": 数值列表缺 _num/_unit 兄弟键");
                }
                return;
            }
            if (!(numObj instanceof List)) {
                violations.add(key + "_num: 应为与展示列表等长的数组，实际 " + typeName(numObj));
                return;
            }
            Object unitObj = owner.get(key + "_unit");
            if (!(unitObj instanceof List)) {
                violations.add(key + "_unit: 应为与展示列表等长的数组，实际 " + typeName(unitObj));
                return;
            }
            List<?> nums = (List<?>) numObj;
            List<?> units = (List<?>) unitObj;
            if (display.size() != nums.size() || display.size() != units.size()) {
                violations.add(key + ": 展示/_num/_unit 三键不等长（" + display.size() + "/" + nums.size()
                        + "/" + units.size() + "）");
                return;
            }
            for (int i = 0; i < display.size(); i++) {
                String cell = display.get(i) instanceof String ? (String) display.get(i) : null;
                boolean displayEmpty = isDisplayEmpty(cell);
                Object num = nums.get(i);
                if (displayEmpty != (num == null)) {
                    violations.add(key + "[" + i + "]: 展示占位 ⇔ _num 为 null 不成立");
                    continue;
                }
                if (!displayEmpty) {
                    Matcher split = DISPLAY_SPLIT.matcher(cell);
                    if (!split.matches()) {
                        violations.add(key + "[" + i + "]: 展示位非「数值+单位」形态：" + cell);
                        continue;
                    }
                    machineNumber(key + "[" + i + "]_num", new BigDecimal(split.group(1)), num);
                    Object unit = units.get(i);
                    if (unit == null) {
                        violations.add(key + "[" + i + "]_unit: 非空展示位单位键为 null");
                    } else if (!unit.equals(split.group(2))) {
                        violations.add(key + "[" + i + "]_unit: 期望 " + split.group(2) + "，实际 " + unit);
                    }
                }
            }
            if (!display.isEmpty()) {
                hits++;
            }
        }

        /** _num 数值核对（标量形态：从属 Map 直接取键）。 */
        private void machineNumber(String key, BigDecimal expected, Map<?, ?> owner) {
            machineNumber(key, expected, owner.get(key));
        }

        /** _num 数值核对：机器值必须是 BigDecimal（ReportValue.getNum 的契约形态）且与展示数字相等。 */
        private void machineNumber(String label, BigDecimal expected, Object actual) {
            if (!(actual instanceof BigDecimal)) {
                violations.add(label + ": 应为数值机器值，实际 " + typeName(actual));
                return;
            }
            if (((BigDecimal) actual).compareTo(expected) != 0) {
                violations.add(label + ": 展示数字 " + expected.toPlainString() + "，机器值 "
                        + ((BigDecimal) actual).toPlainString());
            }
        }

        private void machineUnit(String key, String expectedUnit, Map<?, ?> owner) {
            Object unit = owner.get(key);
            if (!(unit instanceof String)) {
                violations.add(key + ": 应为单位词，实际 " + typeName(unit));
            } else if (!unit.equals(expectedUnit)) {
                violations.add(key + ": 期望 " + expectedUnit + "，实际 " + unit);
            }
        }

        /** 曲线清单（规则 3）：内容含 calibration_curve 即硬断言四个机器键在位，命中数计曲线三键。 */
        private void curveChecklist(Map<String, Object> content) {
            Object curve = content.get("calibration_curve");
            if (!(curve instanceof Map)) {
                return;
            }
            for (String key : CURVE_CHECK_KEYS) {
                if (!((Map<?, ?>) curve).containsKey(key)) {
                    violations.add("calibration_curve: 缺 " + key);
                }
            }
            hits += 3;
        }

        private static boolean anyPositionMatches(List<?> display) {
            for (Object element : display) {
                if (element instanceof String && VALUE_WITH_UNIT.matcher((String) element).matches()) {
                    return true;
                }
            }
            return false;
        }

        private static boolean isTextKey(String key) {
            return TEXT_KEYS.contains(key) || key.endsWith("_time") || "report_date".equals(key);
        }

        private static String typeName(Object value) {
            return value == null ? "null" : value.getClass().getSimpleName();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> instrumentInfo(Map<String, Object> content) {
        return (Map<String, Object>) content.get("instrument_info");
    }

    private static void assertNoViolations(String name, Map<String, Object> content, int lowerBound) {
        List<String> found = violations(content);
        assertTrue(found.isEmpty(), name + " 机检违例：" + found);
        int hits = machineValueHitCount(content);
        assertTrue(hits >= lowerBound, name + " 命中键位数 " + hits + " 低于下限 " + lowerBound
                + "（检查器空跑或夹具数值键缺失）");
    }

    private static void assertHitCountBelow(Map<String, Object> content, int upperBound) {
        int hits = machineValueHitCount(content);
        assertTrue(hits < upperBound, "命中键位数 " + hits + " 未低于 " + upperBound + "（清空夹具应显著掉命中）");
    }

    /** 六类报告全数值键夹具：0 违例 + 命中数不低于按设计 2 §3.4 键位表逐键数出的下限（防空跑）。 */
    @Test
    void allSixReportTypes_zeroViolations_andHitCountsAboveLowerBound() {
        assertNoViolations("zero_span", ReportContentFixtures.zeroSpanAllFilled(), 10);
        assertNoViolations("multi", ReportContentFixtures.multiAllFilled(), 6);
        assertNoViolations("precision", ReportContentFixtures.precisionAllFilled(), 4);
        assertNoViolations("accuracy", ReportContentFixtures.accuracyAllFilled(), 7);
        // conversion 命中：no_concentration/no2_concentration 同源同值各计一键 + 四读数列表 + 四均值 + 效率（≥ 10）
        assertNoViolations("conversion", ReportContentFixtures.conversionAllFilled(), 10);
        assertNoViolations("audit_span", ReportContentFixtures.auditSpanAllFilled(), 6);
        assertTrue(violations(ReportContentFixtures.transferAndTrace()).isEmpty(), "量值传递报告无数值键");
        assertEquals(0, machineValueHitCount(ReportContentFixtures.transferAndTrace()), "量值传递报告零命中对照");
    }

    /** 空值两情形：整表空 → 两个空数组；表内个别空 → null 占位且三键等长，机检不误报。 */
    @Test
    void emptyList_givesEmptyArrays_inListEmptyGivesNulls() {
        Map<String, Object> c = ReportContentFixtures.precisionNoResponses();
        assertEquals(Collections.emptyList(), c.get("instrument_responses_num"));
        assertTrue(violations(c).isEmpty());
        Map<String, Object> m = ReportContentFixtures.multiTwoPoints();
        assertNull(((List<?>) m.get("instrument_responses_num")).get(5));
        assertTrue(violations(m).isEmpty());
    }

    // ---- 负向自检四连（AC2-01）：检查器写对的前提下恒绿；任一红即检查器无牙 ----

    @Test
    void negative_missingNumKey_isDetected() {
        Map<String, Object> c = ReportContentFixtures.zeroSpanAllFilled();
        instrumentInfo(c).remove("gas_concentration_num");
        assertFalse(violations(c).isEmpty(), "删 _num 键必须被抓到");
    }

    @Test
    void negative_wrongNumValue_isDetected() {
        Map<String, Object> c = ReportContentFixtures.zeroSpanAllFilled();
        instrumentInfo(c).put("gas_concentration_num", new BigDecimal("401.000"));
        assertFalse(violations(c).isEmpty(), "机器值与展示数字不符必须被抓到");
    }

    @Test
    void negative_blankFixture_dropsBelowLowerBound() {
        Map<String, Object> c = ReportContentFixtures.zeroSpanAllFilled();
        instrumentInfo(c).put("gas_concentration", "");
        instrumentInfo(c).remove("gas_concentration_num");
        instrumentInfo(c).remove("gas_concentration_unit");
        ((List<?>) c.get("calibration_points")).clear();
        assertHitCountBelow(c, 10);
    }

    @Test
    void negative_archiveUnitNotPpm_isDetected() {
        Map<String, Object> c = ReportContentFixtures.zeroSpanAllFilled();
        instrumentInfo(c).put("gas_concentration", "400.556 µL/L");
        instrumentInfo(c).remove("gas_concentration_num");
        assertFalse(violations(c).isEmpty(), "档案单位展示串缺 _num 兄弟键必须被抓到");
    }

    /**
     * 档案单位角落：标气档案单位为 µL/L（非 ppb/ppm）时，受理定格档案量原值原单位直出
     * （display() 与 _num/_unit 同源三键一致）；若日后任一侧单独改动，本用例红即提示另一侧同步。
     */
    @Test
    void archiveUnitMicroLitrePerLitre_machineValueMatchesDisplay() {
        Map<String, Object> c = ReportContentFixtures.zeroSpanArchiveUnitMicroLitrePerLitre();
        assertTrue(violations(c).isEmpty(), "µL/L 档案单位下三键应一致：违例 " + violations(c));
        Map<String, Object> info = instrumentInfo(c);
        assertEquals("400.556 µL/L", info.get("gas_concentration"));                 // 档案值 400.556 原值直出（不经气种默认单位改写）
        assertEquals(new BigDecimal("400.556"), info.get("gas_concentration_num"));  // 与展示串同源
        assertEquals("µL/L", info.get("gas_concentration_unit"));
    }
}
