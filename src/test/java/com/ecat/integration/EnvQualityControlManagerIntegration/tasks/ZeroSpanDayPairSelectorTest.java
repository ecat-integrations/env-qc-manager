package com.ecat.integration.EnvQualityControlManagerIntegration.tasks;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ZeroSpanDayPairSelector;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.function.LongFunction;

import static com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum.SPAN_CHECK;
import static com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum.ZERO_CHECK;
import static org.junit.jupiter.api.Assertions.*;
/**
 * @author coffee
 */

class ZeroSpanDayPairSelectorTest {

    @Test
    void bothPass_anyOrder_picksLatestEndSum() {
        QcmRecord z = zero(day(10, 8), true);
        QcmRecord s = span(day(10, 9), true);
        List<QcmRecord> chosen = ZeroSpanDayPairSelector.select(list(z, s));
        assertEquals(2, chosen.size());
        assertSame(z, chosen.get(0));
        assertSame(s, chosen.get(1));
    }

    @Test
    void lastPassingZero_noSpanAfter_usesPriorSpan() {
        QcmRecord sEarly = span(day(10, 6), false);
        QcmRecord zPass = zero(day(10, 10), true);
        List<QcmRecord> chosen = ZeroSpanDayPairSelector.select(list(sEarly, zPass));
        assertEquals(2, chosen.size());
        assertSame(zPass, chosen.get(0));
        assertSame(sEarly, chosen.get(1));
    }

    @Test
    void fallback_maxPassCount() {
        QcmRecord zFail = zero(day(10, 8), false);
        QcmRecord sPass = span(day(10, 9), true);
        List<QcmRecord> chosen = ZeroSpanDayPairSelector.select(list(zFail, sPass));
        assertEquals(2, chosen.size());
    }

    @Test
    void spanOnly_returnsOne() {
        QcmRecord s = span(day(10, 9), true);
        List<QcmRecord> chosen = ZeroSpanDayPairSelector.select(Collections.singletonList(s));
        assertEquals(1, chosen.size());
        assertSame(s, chosen.get(0));
    }

    @Test
    void select_code8ZeroAndCode9Span_pairIntoOneReport() {
        List<QcmRecord> picked = ZeroSpanDayPairSelector.select(Arrays.asList(
                rec("8", day(0, 1), true), rec("9", day(0, 2), true)));
        assertEquals(2, picked.size());
    }

    @Test
    void select_mixedForms_pairAcrossCheckOnlyAndCalibrating() {
        List<QcmRecord> picked = ZeroSpanDayPairSelector.select(Arrays.asList(
                rec("8", day(0, 1), true), rec("1", day(0, 2), true)));
        assertEquals(2, picked.size(), "零点检查 + 跨度检查及校准 两侧形态可不同");
        assertEquals(1, ZeroSpanDayPairSelector.select(Arrays.asList(rec("9", day(0, 2), true))).size());
    }

    // ===== 顺序规则：当日存在带漂移公式的跨度记录时按时间顺序取数，人工录入优先，配对零点按 id 解析 =====

    @Test
    void spanZeroSpan_takesLastZeroBeforeLastSuchSpan() {
        // 跨-零-跨：取最后一个「零点在前、跨度在后」的跨度及其之前的零点
        QcmRecord s1 = span(1L, day(8, 0), "SPAN_ONLY", null), z1 = zero(2L, day(9, 0)),
                s2 = span(3L, day(10, 0), "SPAN_MINUS_ZERO", 2L);
        List<QcmRecord> picked = select(list(s1, z1, s2));
        assertEquals(Arrays.asList(z1, s2), picked);
    }

    @Test
    void spanZeroSpanZero_takesFirstZeroAndSecondSpan() {
        // 带配对来源的跨度按 id 认领自己的零点，不受时间上更近的后续零点干扰
        QcmRecord s1 = span(1L, day(8, 0), "SPAN_ONLY", null), z1 = zero(2L, day(9, 0));
        QcmRecord s2 = span(3L, day(10, 0), "SPAN_MINUS_ZERO", 2L), z2 = zero(4L, day(11, 0));
        assertEquals(Arrays.asList(z1, s2), select(list(s1, z1, s2, z2)));
    }

    @Test
    void onlySpanThenZero_pairedIntoOneReport_zeroAfterSpan() {
        // 只有先跨后零：最后一条跨度与其后最近的零点配成一张
        QcmRecord s = span(1L, day(8, 0), "SPAN_ONLY", null), z = zero(2L, day(9, 0));
        assertEquals(new HashSet<>(Arrays.asList(s, z)), new HashSet<>(select(list(s, z))));
    }

    @Test
    void singleSide_returnsOne() {
        assertEquals(Collections.singletonList(span(1L, day(8, 0), "SPAN_ONLY", null)),
                select(list(span(1L, day(8, 0), "SPAN_ONLY", null))));
    }

    @Test
    void manualSpan_occupiesReport_alone_realZeroNotSubstituted() {
        // 人工录入零点值的跨度独占当日报告：零点行由报告侧按录入值呈现，同日真实零点不进这张报告
        QcmRecord z = zero(2L, day(9, 0)), m = span(3L, day(10, 0), "SPAN_MINUS_ZERO", null),
                s = span(1L, day(8, 0), "SPAN_ONLY", null);
        m.setZeroResponseSource("MANUAL");
        m.setZeroResponsePpb(new BigDecimal("0.5"));
        assertEquals(Collections.singletonList(m), select(list(s, z, m)));
    }

    @Test
    void pairedZeroDeleted_returnsSpanOnly_neverFallsBackToOtherZero() {
        // 配对零点已删：返回单条跨度，不回退按时间另找同日其他零点
        QcmRecord z = zero(2L, day(7, 0)), s = span(3L, day(8, 0), "SPAN_MINUS_ZERO", 99L);
        assertEquals(Collections.singletonList(s), select(list(z, s), id -> null));
    }

    @Test
    void pairedZeroDeleted_withLaterZeroSameDay_stillReturnsSpanOnly() {
        // 配对零点已删：也不与同日更晚的零点配成「先跨后零」——那条跨度的漂移实际减过的是已删零点
        QcmRecord z = zero(4L, day(9, 0)), s = span(3L, day(8, 0), "SPAN_MINUS_ZERO", 99L);
        assertEquals(Collections.singletonList(s), select(list(s, z), id -> null));
    }

    @Test
    void pairedZeroOutsideDayList_isFetchedById() {
        // 生成窗未含配对零点时按 id 取回
        QcmRecord s = span(3L, day(8, 0), "SPAN_MINUS_ZERO", 77L), z77 = zero(77L, day(1, 0));
        assertEquals(Arrays.asList(z77, s), select(list(s), id -> id == 77L ? z77 : null));
    }

    @Test
    void legacyDay_noDriftFormula_keepsCurrentPreference() {
        // 存量日（当日没有任何漂移公式非空的跨度记录）沿现行择优；既有用例的记录均无漂移公式、不改且全绿即同口径证据
        QcmRecord zFail = zero(2L, day(8, 0)), sPass = span(3L, day(9, 0), null, null);
        zFail.setExecutionLog(buildLog(false));
        assertEquals(2, select(list(zFail, sPass)).size());
    }

    @Test
    void legacyDay_newRuleWouldPickDifferently_legacyStillWins() {
        // 有区分性的存量日：全过、无漂移公式。现行择优按双通过端点和取 [z2, s]；
        // 误入顺序规则会取「跨度之前最近的零点」=[z1, s]——两套规则结论不同，钉住存量路由
        QcmRecord z1 = zero(2L, day(9, 0)), s = span(3L, day(12, 0), null, null), z2 = zero(4L, day(13, 0));
        assertEquals(Arrays.asList(z2, s), select(list(z1, s, z2)));
    }

    private static List<QcmRecord> list(QcmRecord... rs) {
        List<QcmRecord> l = new ArrayList<>();
        for (QcmRecord r : rs) {
            l.add(r);
        }
        return l;
    }

    private static QcmRecord zero(Instant start, boolean pass) {
        QcmRecord r = new QcmRecord();
        r.setQualityControlType(ZERO_CHECK.getCode());
        r.setParameter("1");
        r.setStartTime(start);
        r.setEndTime(start.plusSeconds(60));
        r.setExecutionLog(buildLog(pass));
        return r;
    }

    private static QcmRecord span(Instant start, boolean pass) {
        QcmRecord r = new QcmRecord();
        r.setQualityControlType(SPAN_CHECK.getCode());
        r.setParameter("1");
        r.setStartTime(start);
        r.setEndTime(start.plusSeconds(60));
        r.setExecutionLog(buildLog(pass));
        return r;
    }

    /** 带类型码的通用夹具：只检查码（8/9）与检查及校准码（0/1）走同一构造路径，仅类型码不同。 */
    private static QcmRecord rec(String typeCode, Instant start, boolean pass) {
        QcmRecord r = new QcmRecord();
        r.setQualityControlType(typeCode);
        r.setParameter("1");
        r.setStartTime(start);
        r.setEndTime(start.plusSeconds(60));
        r.setExecutionLog(buildLog(pass));
        return r;
    }

    /** 顺序规则用跨度夹具：带漂移公式与配对零点 id（均可空）。 */
    private static QcmRecord span(Long id, Instant start, String driftFormula, Long zeroRecordId) {
        QcmRecord r = rec("1", start, true);
        r.setId(id);
        r.setDriftFormula(driftFormula);
        r.setZeroRecordId(zeroRecordId);
        return r;
    }

    /** 顺序规则用零点夹具：带记录 id，供按 id 解析配对。 */
    private static QcmRecord zero(Long id, Instant start) {
        QcmRecord r = rec("0", start, true);
        r.setId(id);
        return r;
    }

    /** 双参入口的测试缝：默认按 id 查不到（等价单参委托），显式传解析器时按 id 取回。 */
    private static List<QcmRecord> select(List<QcmRecord> sameParamSameDay) {
        return ZeroSpanDayPairSelector.select(sameParamSameDay, id -> null);
    }

    private static List<QcmRecord> select(List<QcmRecord> sameParamSameDay, LongFunction<QcmRecord> recordById) {
        return ZeroSpanDayPairSelector.select(sameParamSameDay, recordById);
    }

    private static String buildLog(boolean pass) {
        return "{\"resultValue\":1,\"stdValue\":0,\"deviceValue\":0,\"checkPassLimit\":1,\"checkCalibLimit\":1,\"isPass\":"
                + pass + "}";
    }

    private static Instant day(int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.FEBRUARY, 10, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.toInstant();
    }
}
