package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.core.Utils.DateTimeUtils;
import com.ecat.integration.EnvCalibrationComposerIntegration.CheckResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.ComposerContext;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ZeroRecordPairingService.ZeroPairing;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 零点配对服务用例：配对窗口（同站点业务自然日、严格早于触发时刻）、执行成功过滤、
 * 零点族落库码由枚举派生、校准过的零点取复测值、失败语义三分（查不了=抛 / 没配到=empty /
 * 成功却无读数=硬抛）与词汇常量同值锁。跨日/他气种/失败记录的行为级断言由查询条件承担，
 * SQL 执行语义由 e2e 造数用例钉住，单测侧锁查询窗口参数与 SQL 字符串形态。
 * 平台时区显式钉住为东八区，断言不依赖运行机器时区。
 *
 * @author coffee
 */
class ZeroRecordPairingServiceTest {

    private static final ZoneId PLATFORM_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Instant BEFORE = Instant.parse("2026-12-07T01:00:00Z");   // 09:00 CST

    private QcmRecordMapper mapper;
    private ZeroRecordPairingService service;

    @BeforeEach
    void setUp() {
        DateTimeUtils.setZone(PLATFORM_ZONE);
        mapper = mock(QcmRecordMapper.class);
        service = new ZeroRecordPairingService(mapper);
    }

    @AfterEach
    void restorePlatformZone() {
        DateTimeUtils.setZone(ZoneId.systemDefault());
    }

    @Test
    void sameDayEarlierCheckOnlyZero_pairedWithDeviceValue() {           // AC5-02 例 1
        when(mapper.selectLatestZeroFamilySuccessBefore(eq("1"), anyList(), any(), any()))
                .thenReturn(Collections.singletonList(zeroRow(101L, "8", log("deviceValue", 0.35f, "deviceValueMinute", "2026-12-07T00:05:00Z"), true)));
        Optional<ZeroPairing> p = service.findZeroBefore("1", BEFORE);
        assertTrue(p.isPresent());
        assertEquals(101L, p.get().getRecordId());
        assertEquals(0.35f, p.get().getZeroResponsePpb(), 0f);
        assertEquals(Instant.parse("2026-12-07T00:05:00Z"), p.get().getValueMinute());
        assertFalse(p.get().isCalibrated());
        assertTrue(p.get().isPassed());
    }

    @Test
    void queryWindow_isSameNaturalDayInPlatformZone_successOnly_zeroFamilyCodes() throws Exception {   // AC5-02：跨日/失败/他气种由查询语义承担
        service.findZeroBefore("1", BEFORE);
        ArgumentCaptor<Instant> dayStart = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> before = ArgumentCaptor.forClass(Instant.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> codes = ArgumentCaptor.forClass((Class) List.class);
        verify(mapper).selectLatestZeroFamilySuccessBefore(eq("1"), codes.capture(), dayStart.capture(), before.capture());
        assertEquals(Instant.parse("2026-12-06T16:00:00Z"), dayStart.getValue(), "窗起=所在自然日 00:00（Asia/Shanghai）");
        assertEquals(BEFORE, before.getValue());
        assertTrue(codes.getValue().containsAll(Arrays.asList("0", "8")), "零点族落库码由枚举派生，不在 SQL 写死");
        String xml = read("src/main/resources/mapper/quality_control/QcmRecordMapper.xml");
        String body = section(xml, "<select id=\"selectLatestZeroFamilySuccessBefore\"", "</select>");
        assertTrue(body.contains("execution_status = 2"), "只取执行成功的记录");
        assertTrue(body.contains("start_time &gt;= #{dayStart") && body.contains("start_time &lt; #{before"), "同日且严格早于触发时刻");
        assertTrue(body.contains("order by start_time desc") && body.contains("limit 1"), "取最近一条");
        assertTrue(body.contains("parameter = #{parameter}"));
    }

    @Test
    void calibratedZero_takesVerificationValueAndMinute() {               // AC5-02 例 7 / 设计 5 R3
        when(mapper.selectLatestZeroFamilySuccessBefore(any(), anyList(), any(), any()))
                .thenReturn(Collections.singletonList(zeroRow(102L, "0",
                        log("deviceValue", 0.5f, "verificationValue", 0.12f,
                            "deviceValueMinute", "2026-12-07T00:05:00Z", "verificationMinute", "2026-12-07T00:11:00Z"), true)));
        ZeroPairing p = service.findZeroBefore("1", BEFORE).get();
        assertEquals(0.12f, p.getZeroResponsePpb(), 0f, "做过校准取校准后复测值——再减校前读数会重复扣除");
        assertEquals(Instant.parse("2026-12-07T00:11:00Z"), p.getValueMinute());
        assertTrue(p.isCalibrated());
    }

    @Test
    void unqualifiedZeroCheck_stillPaired_withPassedFalse() {             // 例 7 passed=false 变体：不合格（核查判定未通过）零点照常配对、照常减
        when(mapper.selectLatestZeroFamilySuccessBefore(any(), anyList(), any(), any()))
                .thenReturn(Collections.singletonList(zeroRow(103L, "8",
                        log("deviceValue", 0.35f, "deviceValueMinute", "2026-12-07T00:05:00Z"), false)));
        Optional<ZeroPairing> p = service.findZeroBefore("1", BEFORE);
        assertTrue(p.isPresent(), "不合格零点照常配对（未校准形态）");
        assertFalse(p.get().isPassed(), "passed 如实为 false");

        when(mapper.selectLatestZeroFamilySuccessBefore(any(), anyList(), any(), any()))
                .thenReturn(Collections.singletonList(zeroRow(104L, "0",
                        log("deviceValue", 0.5f, "verificationValue", 0.12f,
                            "deviceValueMinute", "2026-12-07T00:05:00Z", "verificationMinute", "2026-12-07T00:11:00Z"), false)));
        ZeroPairing calibrated = service.findZeroBefore("1", BEFORE).get();
        assertTrue(calibrated.isCalibrated());
        assertFalse(calibrated.isPassed(), "不合格零点照常配对（已校准形态）");
    }

    @Test
    void executionFailedZero_isNotCandidate_andEmptyQueryGivesEmpty() {   // 执行失败的记录被查询条件（execution_status=2）排除
        when(mapper.selectLatestZeroFamilySuccessBefore(any(), anyList(), any(), any())).thenReturn(Collections.emptyList());
        assertFalse(service.findZeroBefore("1", BEFORE).isPresent(), "没配到=没有，不抛");
    }

    @Test
    void queryException_propagatesUntouched() {
        // 配对查询异常必须原样抛给编排器走整批失败留痕：吞成 Optional.empty 会把「查不了」
        // 伪装成「没有」，跨度漂移退化成 SPAN_ONLY，零点该扣的没扣
        when(mapper.selectLatestZeroFamilySuccessBefore(any(), anyList(), any(), any())).thenThrow(new IllegalStateException("db down"));
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> service.findZeroBefore("1", BEFORE));
        assertEquals("db down", ex.getMessage());
    }

    @Test
    void zeroMinute_absentKeepsNull_nonStringThrows() {
        // 分钟键三分：缺键=已知边界（4.1.0 之前落库的零点记录没有取值分钟键，升级过渡日会被配到），
        // valueMinute 如实 null；键在而非串=数据自洽性破坏，硬抛且消息含键名，不静默 null 掩盖
        when(mapper.selectLatestZeroFamilySuccessBefore(any(), anyList(), any(), any()))
                .thenReturn(Collections.singletonList(zeroRow(105L, "8", log("deviceValue", 0.35f), true)));
        assertNull(service.findZeroBefore("1", BEFORE).get().getValueMinute(), "缺取值分钟键=存量边界，valueMinute 如实 null");

        when(mapper.selectLatestZeroFamilySuccessBefore(any(), anyList(), any(), any()))
                .thenReturn(Collections.singletonList(zeroRow(106L, "8", log("deviceValue", 0.35f, "deviceValueMinute", 123L), true)));
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> service.findZeroBefore("1", BEFORE));
        assertTrue(ex.getMessage().contains("deviceValueMinute"), "异常消息须含键名便于定位");
    }

    @Test
    void constants_equalComposerVocabulary() {
        assertEquals(CheckResult.DRIFT_FORMULA_SPAN_MINUS_ZERO, ZeroRecordPairingService.DRIFT_FORMULA_SPAN_MINUS_ZERO);
        assertEquals(CheckResult.DRIFT_FORMULA_SPAN_ONLY, ZeroRecordPairingService.DRIFT_FORMULA_SPAN_ONLY);
        assertEquals(ComposerContext.ZERO_RESPONSE_SOURCE_PAIRED, ZeroRecordPairingService.SOURCE_PAIRED);
        assertEquals(ComposerContext.ZERO_RESPONSE_SOURCE_MANUAL, ZeroRecordPairingService.SOURCE_MANUAL);
    }

    /** 造零点候选行：parameter 固定 "1"（配对按气种过滤），start_time 定在触发时刻之前的当日。 */
    @SuppressWarnings("unchecked")
    private static QcmRecord zeroRow(long id, String code, String executionLog, boolean pass) {
        Map<String, Object> root = JsonUtils.parseMap(executionLog, String.class, Object.class);
        // 判定结论走日志主通道（readIsPass 优先读 result.isPass），与生产写入形态一致
        ((Map<String, Object>) root.get("result")).put("isPass", pass);
        QcmRecord row = new QcmRecord();
        row.setId(id);
        row.setParameter("1");
        row.setQualityControlType(code);
        row.setStartTime(Instant.parse("2026-12-07T00:05:00Z"));
        row.setExecutionLog(JsonUtils.toJsonString(root));
        return row;
    }

    /**
     * 造 execution_log JSON：kv 对进 result 指标体；出现 verification* 键视为执行过自动校准
     * （复测值只产生于校准相位之后），时间线补一条带 endTimeMillis 的 calibration 相位
     * （判据沿 {@link com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper#hasCompletedCalibrationPhase}）。
     */
    private static String log(Object... kv) {
        Map<String, Object> result = new LinkedHashMap<>();
        boolean calibrated = false;
        for (int i = 0; i + 1 < kv.length; i += 2) {
            String key = String.valueOf(kv[i]);
            result.put(key, kv[i + 1]);
            calibrated |= key.startsWith("verification");
        }
        Map<String, Object> read = new LinkedHashMap<>();
        read.put("phaseCode", "read");
        read.put("startTimeMillis", 1L);
        List<Map<String, Object>> timelines = new ArrayList<>();
        timelines.add(read);
        if (calibrated) {
            Map<String, Object> calib = new LinkedHashMap<>();
            calib.put("phaseCode", "calibration");
            calib.put("endTimeMillis", 2L);
            timelines.add(calib);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("result", result);
        root.put("qcPhaseTimelines", timelines);
        return JsonUtils.toJsonString(root);
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    /** 取 start 首次出现到其后第一个 end 的片段（限定断言作用域，防止别处同文段让断言空转）。 */
    private static String section(String xml, String start, String end) {
        int begin = xml.indexOf(start);
        assertTrue(begin >= 0, "XML 段缺失: " + start);
        int stop = xml.indexOf(end, begin + start.length());
        assertTrue(stop > begin, "XML 段未闭合: " + start);
        return xml.substring(begin, stop + end.length());
    }

    @Test
    void uncalibratedGasRow_withSkippedCalibrationPhase_pairedWithDeviceValue_noThrow() {
        // 2026-12-14 客户缺陷连带：多仪器零点中未校准气体行的 calibration 阶段为 SKIPPED（无 verificationValue）。
        // 旧实现该行共享信封时间线（calibration 带结束时间）被判「已校准」→ 取 verificationValue=null →
        // 抛「零点记录缺少可取读数」→ 同日跨度整批 FAILED。新契约：SKIPPED 不算已校准，取 deviceValue。
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("isPass", true);
        result.put("deviceValue", 0.5f);
        result.put("deviceValueMinute", "2026-12-07T00:05:00Z");
        root.put("result", result);
        Map<String, Object> cal = new LinkedHashMap<>();
        cal.put("phaseCode", "calibration");
        cal.put("phaseName", "自动校准（按需子集）");
        cal.put("phaseStatus", "SKIPPED");
        root.put("qcPhaseTimelines", Collections.singletonList(cal));
        when(mapper.selectLatestZeroFamilySuccessBefore(any(), anyList(), any(), any()))
                .thenReturn(Collections.singletonList(zeroRow(105L, "0", JsonUtils.toJsonString(root), true)));
        ZeroPairing p = service.findZeroBefore("1", BEFORE).get();
        assertEquals(0.5f, p.getZeroResponsePpb(), 0f, "未校准气体行取零点检查读数，不取不存在的复测值");
        assertFalse(p.isCalibrated());
    }
}
