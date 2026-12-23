package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * QcmPlanMapper.updateAll 的 XML 静态契约：zero_response_manual_ppb 必须是「无条件 SET」。
 * 为什么：updateAll 承载编辑保存的全量覆盖——人工录入值被清空后，只有无条件 SET 才会把该列
 * 落 NULL；一旦被包进 &lt;if test="zeroResponseManualPpb != null"&gt; 条件，清空保存静默失效，
 * 跨度漂移继续按旧录入值计算。mock 测试看不到 XML、现有守卫不查该语句列集，只能在本契约
 * 用源码层拦截。逐行扫 &lt;if 深度而非单看 contains：整行/多行包进 &lt;if&gt; 的改造都能红。
 *
 * @author coffee
 */
class QcmPlanMapperXmlContractTest {

    private static final Path XML = Paths.get("src/main/resources/mapper/quality_control/QcmPlanMapper.xml");

    /**
     * 仪器筛选算子静态契约：instruments 是 jsonb 列，PG 无 {@code jsonb ~~ text} 算子——文本 like
     * 过滤真库即 42883（REST plan/list 与 SDK queryPlansByFilter(instrument=…) 全炸）；必须用
     * {@code @>} 数组成员包含。真库可执行性由 QcmPlanMapperJsonbRealDbTest 锁（opt-in），本断言
     * 默认跑锁 XML 本身不回退。
     */
    @Test
    void selectList_instrumentFilter_usesJsonbContainsOperator() throws Exception {
        String xml = new String(Files.readAllBytes(XML), StandardCharsets.UTF_8);
        String selectList = section(xml, "<select id=\"selectList\"", "</select>");
        assertTrue(selectList.contains("instruments @> cast(concat('[\"', #{instrument}, '\"]') as jsonb)"),
                "instrument 过滤必须用 jsonb @> 成员包含算子（jsonb 无 like 算子，真库 42883）");
        assertFalse(selectList.contains("instruments like"),
                "instruments 不得用文本 like 过滤（jsonb ~~ text 算子不存在，真库即炸）");
    }

    @Test
    void updateAll_zeroResponseManualPpb_isUnconditionalSet() throws Exception {
        String xml = new String(Files.readAllBytes(XML), StandardCharsets.UTF_8);
        String section = section(xml, "<update id=\"updateAll\"", "</update>");
        assertTrue(section.contains("zero_response_manual_ppb = #{zeroResponseManualPpb,jdbcType=NUMERIC}"),
                "updateAll 须 SET zero_response_manual_ppb（清空录入值经编辑保存落 NULL）");
        int depth = 0;
        String targetLine = null;
        for (String line : section.split("\n")) {
            if (line.contains("<if")) {
                depth++;
            }
            if (line.contains("</if>")) {
                depth--;
            }
            if (line.trim().startsWith("zero_response_manual_ppb")) {
                targetLine = line;
                assertEquals(0, depth, "zero_response_manual_ppb 不得包进 <if> 条件 SET（清空会静默失效）");
            }
        }
        assertNotNull(targetLine, "updateAll 段内应存在 zero_response_manual_ppb 的 SET 行");
    }

    /** 取 start 首次出现到其后第一个 end 的片段（限定断言作用域，防止别处同名列让断言空转）。 */
    private static String section(String xml, String start, String end) {
        int begin = xml.indexOf(start);
        assertTrue(begin >= 0, "XML 段缺失: " + start);
        int stop = xml.indexOf(end, begin + start.length());
        assertTrue(stop > begin, "XML 段未闭合: " + start);
        return xml.substring(begin, stop + end.length());
    }
}
