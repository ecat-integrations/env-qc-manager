package com.ecat.integration.EnvQualityControlManagerIntegration;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 跨度漂移溯源六列（device_coeffs + zero_* 五列）的静态契约守卫：六列必须同时出现在
 * resultMap / selectQcmRecordVo / insert / update 四处（读写管道缺一即漂移）；
 * device_coeffs 为 jsonb，写入须显式 ::jsonb 转型（沿 record_snapshot 先例）；
 * insertBatch 不带新列——受理定格列集不变（受理时无这些判定事实）。
 * 断言全部限定在指定 XML 段内匹配，别处的同名列不会让断言空转。
 *
 * @author coffee
 */
class QcmRecordSpanDriftColumnsTest {

    private static final Path XML = Paths.get("src/main/resources/mapper/quality_control/QcmRecordMapper.xml");
    private static final String TYPE_HANDLER = "TimestamptzInstantTypeHandler";
    private static final String[] COLS = {"device_coeffs", "zero_record_id", "zero_response_ppb",
        "zero_response_minute", "zero_response_source", "drift_formula"};

    @Test
    void sixColumns_mappedInResultMapSelectInsertUpdate() throws Exception {
        String xml = read(XML);
        String resultMap = section(xml, "<resultMap", "</resultMap>");
        String selectVo = section(xml, "<sql id=\"selectQcmRecordVo\">", "</sql>");
        String insert = section(xml, "<insert id=\"insert\"", "</insert>");
        String update = section(xml, "<update id=\"update\" ", "</update>");
        for (String col : COLS) {
            assertTrue(resultMap.contains("column=\"" + col + "\""), col);
            assertTrue(selectVo.contains(col), col);
            assertTrue(insert.contains(col + ","), col);            // 条件 insert 的列名行
            assertTrue(update.contains(col + " = #{"), col);
        }
        assertTrue(insert.contains("#{deviceCoeffs}::jsonb"));
        assertTrue(update.contains("device_coeffs = #{deviceCoeffs}::jsonb"));
        // insertBatch 不带新列：受理定格列集不变（受理时无这些判定事实）
        String insertBatch = section(xml, "<insert id=\"insertBatch\"", "</insert>");
        for (String col : COLS) {
            assertFalse(insertBatch.contains(col), col);
        }
        // timestamptz 列读写走 timestamptz TypeHandler：resultMap 条目与 updateResultSnapshot 的 SET 行都须带
        // （resultMap 条目跨行，从 column 属性切到 "/>"；updateResultSnapshot 的 SET 单行成行）
        String snapshot = section(xml, "<update id=\"updateResultSnapshot\"", "</update>");
        assertTrue(section(resultMap, "column=\"zero_response_minute\"", "/>").contains(TYPE_HANDLER),
            "resultMap 的 zero_response_minute 须走 timestamptz TypeHandler");
        assertTrue(lineContaining(snapshot, "zero_response_minute =").contains(TYPE_HANDLER),
            "updateResultSnapshot 的 zero_response_minute SET 行须带 timestamptz TypeHandler");
        // device_value_minute 同形钉死（四处 handler 摆位）：resultMap 条目、insert VALUES 行、
        // update SET 行、updateResultSnapshot SET 行——任何一处丢 TypeHandler 都会让 timestamptz 读写错型
        assertTrue(section(resultMap, "column=\"device_value_minute\"", "/>").contains(TYPE_HANDLER),
            "resultMap 的 device_value_minute 须走 timestamptz TypeHandler");
        assertTrue(lineContaining(insert, "#{deviceValueMinute,").contains(TYPE_HANDLER),
            "insert 的 device_value_minute 值行须带 timestamptz TypeHandler");
        assertTrue(lineContaining(update, "#{deviceValueMinute,").contains(TYPE_HANDLER),
            "update 的 device_value_minute SET 行须带 timestamptz TypeHandler");
        assertTrue(lineContaining(snapshot, "#{deviceValueMinute,").contains(TYPE_HANDLER),
            "updateResultSnapshot 的 device_value_minute SET 行须带 timestamptz TypeHandler");
    }

    private static String read(Path path) throws Exception {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    /** 取 start 首次出现到其后第一个 end 的片段（限定后续断言的作用域，防止别处同名列让断言空转）。 */
    private static String section(String xml, String start, String end) {
        int begin = xml.indexOf(start);
        assertTrue(begin >= 0, "XML 段缺失: " + start);
        int stop = xml.indexOf(end, begin + start.length());
        assertTrue(stop > begin, "XML 段未闭合: " + start);
        return xml.substring(begin, stop + end.length());
    }

    /** 取包含 marker 的首行（限定断言作用域；找不到即断言失败）。 */
    private static String lineContaining(String text, String marker) {
        for (String line : text.split("\n")) {
            if (line.contains(marker)) {
                return line;
            }
        }
        throw new AssertionError("未找到含 " + marker + " 的行");
    }
}
