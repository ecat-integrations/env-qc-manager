package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordKeyParam;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPhase;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPoint;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.CylinderArchiveSupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.LogicDeviceReportSupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordKeyParamMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPhaseMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ResultSnapshotWriter.KeyParamSnapshot;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ResultSnapshotWriter.PhaseSnapshot;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ResultSnapshotWriter.SpanZeroSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import com.ecat.core.Device.DeviceBase;
import com.ecat.core.Device.DeviceRegistry;
import com.ecat.core.EcatCore;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mockStatic;

/**
 * 完成时快照冻结写入器用例（§4.0）：判定标量 → qcm_record 强类型列逐字段映射；
 * 缺失键如实 null（严格模式）；多点序列 → qcm_record_point 行数与 seq 对齐。
 *
 * @author coffee
 */
class ResultSnapshotWriterTest {

    private QcmRecordMapper recordMapper;
    private QcmRecordPhaseMapper phaseMapper;
    private QcmRecordKeyParamMapper keyParamMapper;
    private QcmRecordPointMapper pointMapper;
    private EcatCore core;
    private ResultSnapshotWriter writer;

    @BeforeEach
    void setUp() {
        recordMapper = mock(QcmRecordMapper.class);
        phaseMapper = mock(QcmRecordPhaseMapper.class);
        keyParamMapper = mock(QcmRecordKeyParamMapper.class);
        pointMapper = mock(QcmRecordPointMapper.class);
        when(recordMapper.updateResultSnapshot(any(QcmRecord.class))).thenReturn(1);
        when(phaseMapper.insertBatch(anyList())).thenReturn(1);
        when(keyParamMapper.insertBatch(anyList())).thenReturn(1);
        when(pointMapper.insertBatch(anyList())).thenReturn(1);
        core = mock(EcatCore.class);
        writer = new ResultSnapshotWriter(recordMapper, phaseMapper, keyParamMapper, pointMapper, core);
    }

    private static Map<String, Object> fullJudgement() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stdValue", 100.5f);
        m.put("deviceValue", 101.2f);
        m.put("resultValue", 0.7f);
        m.put("checkPassLimit", 2.0f);
        m.put("checkCalibLimit", 10.0f);
        m.put("isPass", Boolean.TRUE);
        m.put("slope", 0.998f);
        m.put("intercept", 0.12f);
        m.put("correlation", 0.9999f);
        return m;
    }

    @Test
    void fullJudgement_mappedToTypedColumns() {
        Instant s0 = Instant.ofEpochMilli(1_700_000_000_000L);
        Instant s1 = Instant.ofEpochMilli(1_700_000_060_000L);
        writer.freezeResultSnapshot(55L, "air.monitor.calibration.zero_check",
                fullJudgement(), Collections.emptyList(), Collections.emptyList(),
                s0, s1, 1_700_000_000_123L, "SO2", null, null);

        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(captor.capture());
        QcmRecord row = captor.getValue();
        assertEquals(55L, row.getId());
        assertEquals(new BigDecimal("100.5"), row.getStandardValue());
        assertEquals(new BigDecimal("101.2"), row.getMonitoringData());
        assertEquals(new BigDecimal("0.7"), row.getCalculatedValue());
        assertEquals(new BigDecimal("2.0"), row.getCheckPassLimit());
        assertEquals(new BigDecimal("10.0"), row.getCheckCalibLimit());
        assertEquals(Boolean.TRUE, row.getIsPass());
        assertEquals(new BigDecimal("0.998"), row.getSlope());
        assertEquals(new BigDecimal("0.12"), row.getIntercept());
        assertEquals(new BigDecimal("0.9999"), row.getCorrelation());
        assertEquals(s0, row.getSamplingStartTime());
        assertEquals(s1, row.getSamplingEndTime());
        assertEquals("air.monitor.calibration.zero_check", row.getFlowType());
        assertEquals("55@1700000000123", row.getFlowExecutionRef());
        assertNotNull(row.getUpdateTime());
        assertEquals("qcm-orchestrator", row.getUpdatedBy());
    }

    /**
     * 终态归属（行内留痕矩阵 §7）：停止行传 displayOperator → 冻结行 updated_by=操作者；
     * 传 null → 维持系统账号惯例（上方用例）。冻结晚于通用 update，归属必须在此层定型。
     */
    @Test
    void terminalActor_stoppedRowCarriesOperator() {
        writer.freezeResultSnapshot(31L, "air.monitor.calibration.span_check",
                Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(),
                null, null, 1L, "SO2", "scada@10.0.0.1:5025", null);
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(captor.capture());
        assertEquals("scada@10.0.0.1:5025", captor.getValue().getUpdatedBy());
    }

    @Test
    void missingKeys_stayNull_noGuessing() {
        writer.freezeResultSnapshot(1L, "air.monitor.calibration.span_check",
                Collections.emptyMap(), null, null, null, null, 42L, null, null, null);
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(captor.capture());
        QcmRecord row = captor.getValue();
        assertNull(row.getStandardValue());
        assertNull(row.getMonitoringData());
        assertNull(row.getCalculatedValue());
        assertNull(row.getCheckPassLimit());
        assertNull(row.getCheckCalibLimit());
        assertNull(row.getIsPass());
        assertNull(row.getSlope());
        assertNull(row.getIntercept());
        assertNull(row.getCorrelation());
        assertNull(row.getSamplingStartTime());
        assertNull(row.getSamplingEndTime());
    }

    @Test
    void phasesAndKeyParams_writtenAsChildRows_seqByListOrder() {
        Instant t0 = Instant.ofEpochMilli(1_700_000_000_000L);
        Instant t1 = Instant.ofEpochMilli(1_700_000_010_000L);
        List<PhaseSnapshot> phases = Arrays.asList(
                new PhaseSnapshot("zero", "零点稳定", 300, t0, t1),
                new PhaseSnapshot("check", "读数", 60, t1, t1.plusSeconds(60)));
        List<KeyParamSnapshot> keyParams = Arrays.asList(
                new KeyParamSnapshot("主浓度", "102.5 ppb", "ppb", "80~120"),
                new KeyParamSnapshot("流量", "1.02 L/min", "L/min", "0.9~1.1"));
        writer.freezeResultSnapshot(7L, "air.monitor.calibration.zero_check",
                Collections.emptyMap(), phases, keyParams, null, null, 1L, "SO2", null, null);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QcmRecordPhase>> phaseCaptor = ArgumentCaptor.forClass((Class) List.class);
        verify(phaseMapper).insertBatch(phaseCaptor.capture());
        List<QcmRecordPhase> phaseRows = phaseCaptor.getValue();
        assertEquals(2, phaseRows.size());
        assertEquals(7L, phaseRows.get(0).getRecordId());
        assertEquals(0, phaseRows.get(0).getSeq());
        assertEquals("zero", phaseRows.get(0).getPhaseCode());
        assertEquals("零点稳定", phaseRows.get(0).getPhaseName());
        assertEquals(Integer.valueOf(300), phaseRows.get(0).getEstimatedSeconds());
        assertEquals(t0, phaseRows.get(0).getStartTime());
        assertEquals(t1, phaseRows.get(0).getEndTime());
        assertEquals(1, phaseRows.get(1).getSeq());
        assertEquals("check", phaseRows.get(1).getPhaseCode());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QcmRecordKeyParam>> keyCaptor = ArgumentCaptor.forClass((Class) List.class);
        verify(keyParamMapper).insertBatch(keyCaptor.capture());
        List<QcmRecordKeyParam> keyRows = keyCaptor.getValue();
        assertEquals(2, keyRows.size());
        assertEquals(0, keyRows.get(0).getSeq());
        assertEquals("主浓度", keyRows.get(0).getName());
        assertEquals("102.5 ppb", keyRows.get(0).getValue());
        assertEquals("ppb", keyRows.get(0).getUnit());
        assertEquals("80~120", keyRows.get(0).getRefRange());
        assertEquals(1, keyRows.get(1).getSeq());
    }

    @Test
    void alignedSeries_writtenAsPoints_seqAligned() {
        Map<String, Object> judgement = new LinkedHashMap<>();
        judgement.put("stdValues", Arrays.asList(0f, 100f, 200f));
        judgement.put("deviceValues", Arrays.asList(0.5f, 101f, 199f));
        writer.freezeResultSnapshot(9L, "air.monitor.calibration.multi_check",
                judgement, Collections.emptyList(), Collections.emptyList(), null, null, 1L, "CO", null, null);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QcmRecordPoint>> captor = ArgumentCaptor.forClass((Class) List.class);
        verify(pointMapper).insertBatch(captor.capture());
        List<QcmRecordPoint> points = captor.getValue();
        assertEquals(3, points.size());
        for (int i = 0; i < 3; i++) {
            assertEquals(9L, points.get(i).getRecordId());
            assertEquals(i, points.get(i).getSeq());
        }
        // float 字面量化后 0f→"0.0"（scale 与 "0" 不同），数值语义断言用 compareTo
        assertEquals(0, new BigDecimal("0").compareTo(points.get(0).getStdValue()));
        assertEquals(new BigDecimal("0.5"), points.get(0).getDeviceValue());
        assertEquals(0, new BigDecimal("200").compareTo(points.get(2).getStdValue()));
        assertEquals(0, new BigDecimal("199").compareTo(points.get(2).getDeviceValue()));
    }

    /** 精密度类只有 deviceValues（无 stdValues）：std 列如实 null，逐点仍落行。 */
    @Test
    void deviceOnlySeries_stdNullPerPoint() {
        Map<String, Object> judgement = new LinkedHashMap<>();
        judgement.put("deviceValues", Arrays.asList(10.1f, 10.2f));
        writer.freezeResultSnapshot(10L, "air.monitor.calibration.precision_check",
                judgement, Collections.emptyList(), Collections.emptyList(), null, null, 1L, "CO", null, null);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QcmRecordPoint>> captor = ArgumentCaptor.forClass((Class) List.class);
        verify(pointMapper).insertBatch(captor.capture());
        List<QcmRecordPoint> points = captor.getValue();
        assertEquals(2, points.size());
        assertNull(points.get(0).getStdValue());
        assertEquals(new BigDecimal("10.1"), points.get(0).getDeviceValue());
    }

    /**
     * 降级运行哨兵的 DB 边界：指标遇 NaN/Infinity 落 null（numeric 列不可存非有限值，
     * BigDecimal 构造对 "NaN" 直接抛 NumberFormatException——语义「没有」而非数值异常）。
     */
    @Test
    void nonFiniteJudgementValues_frozenAsNullColumnsAndPoints() {
        Map<String, Object> judgement = new LinkedHashMap<>();
        judgement.put("stdValue", 100f);
        judgement.put("deviceValue", Float.NaN);
        judgement.put("resultValue", Float.POSITIVE_INFINITY);
        judgement.put("slope", Double.NaN);
        judgement.put("correlation", Double.NEGATIVE_INFINITY);
        judgement.put("isPass", Boolean.FALSE);
        judgement.put("stdValues", Arrays.asList(0f, 100f));
        judgement.put("deviceValues", Arrays.asList(Float.NaN, 101f));
        writer.freezeResultSnapshot(12L, "air.monitor.calibration.multi_check",
                judgement, Collections.emptyList(), Collections.emptyList(), null, null, 1L, "CO", null, null);

        ArgumentCaptor<QcmRecord> rowCaptor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(rowCaptor.capture());
        QcmRecord row = rowCaptor.getValue();
        // float 字面量化后 100f→"100.0"（scale 与 "100" 不同），数值语义断言用 compareTo
        assertEquals(0, new BigDecimal("100").compareTo(row.getStandardValue()));
        assertNull(row.getMonitoringData(), "NaN 读数冻结为 null");
        assertNull(row.getCalculatedValue(), "Infinity 结果冻结为 null");
        assertNull(row.getSlope());
        assertNull(row.getCorrelation());
        assertEquals(Boolean.FALSE, row.getIsPass());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QcmRecordPoint>> captor = ArgumentCaptor.forClass((Class) List.class);
        verify(pointMapper).insertBatch(captor.capture());
        List<QcmRecordPoint> points = captor.getValue();
        assertEquals(2, points.size());
        assertNull(points.get(0).getDeviceValue(), "序列内 NaN 点冻结为 null");
        assertEquals(0, new BigDecimal("0").compareTo(points.get(0).getStdValue()));
        assertEquals(0, new BigDecimal("101").compareTo(points.get(1).getDeviceValue()));
    }

    /** 严格模式：stdValues 与 deviceValues 都在但长度不等 = 数据损坏，硬抛不猜。 */
    @Test
    void mismatchedSeriesLength_throws() {
        Map<String, Object> judgement = new LinkedHashMap<>();
        judgement.put("stdValues", Arrays.asList(0f, 100f));
        judgement.put("deviceValues", Collections.singletonList(1f));
        try {
            writer.freezeResultSnapshot(11L, "x", judgement,
                    Collections.emptyList(), Collections.emptyList(), null, null, 1L, "SO2", null, null);
            throw new AssertionError("长度不等应硬抛");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("stdValues/deviceValues"));
        }
        verify(pointMapper, never()).insertBatch(anyList());
    }

    /**
     * 一本账 2026-09-18 定案：gas 四列在受理时定格（buildRecords + insertBatch），
     * 完成冻结不再读档案、不写 gas 四列（updateResultSnapshot 同步剔列）——
     * 档案链此刻可读也不得覆写受理值（否则完成时 NULL/新值覆盖受理定格）。
     */
    @Test
    void gasLedgerColumns_notTouchedAtCompletion() {
        try (MockedStatic<CylinderArchiveSupport> support = Mockito.mockStatic(CylinderArchiveSupport.class)) {
            support.when(() -> CylinderArchiveSupport.readArchive(any(), any()))
                    .thenReturn(new CylinderArchiveSupport.GasTrace(
                            "国家标准物质研究所", "GBW-E-050123", new BigDecimal("50"), "ppm"));
            writer.freezeResultSnapshot(21L, "air.monitor.calibration.span_check",
                    fullJudgement(), Collections.emptyList(), Collections.emptyList(),
                    null, null, 1L, "1", null, null);
            support.verify(() -> CylinderArchiveSupport.readArchive(any(), any()), Mockito.never());
        }
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(captor.capture());
        QcmRecord row = captor.getValue();
        assertNull(row.getGasSource());
        assertNull(row.getGasNo());
        assertNull(row.getGasConcentration());
        assertNull(row.getGasConcentrationUnit());
    }

    /** @Transactional 必须在（主行 UPDATE + 三子表 INSERT 原子，§4.0 同事务冻结）。 */
    @Test
    void freezeMethod_isTransactional() throws Exception {
        Method m = ResultSnapshotWriter.class.getMethod("freezeResultSnapshot",
                long.class, String.class, Map.class, List.class, List.class,
                Instant.class, Instant.class, long.class, String.class, String.class,
                SpanZeroSnapshot.class);
        Transactional tx = m.getAnnotation(Transactional.class);
        assertNotNull(tx, "freezeResultSnapshot 必须 @Transactional");
    }

    /**
     * 一本账最高优先锁扣（2026-09-18 定案）：updateResultSnapshot 的 SET 子句不得含 gas 四列——
     * gas 值在受理时定格，完成冻结行不携带 gas 值，任何 gas SET 都等于用 null 覆写受理定格。
     */
    @Test
    void updateResultSnapshotSql_neverTouchesGasLedgerColumns() throws Exception {
        String xml = mapperXmlText();
        int begin = xml.indexOf("<update id=\"updateResultSnapshot\"");
        assertTrue(begin >= 0, "updateResultSnapshot 语句存在");
        String block = xml.substring(begin, xml.indexOf("</update>", begin));
        assertFalse(block.contains("gas_source"), "gas_source 不得出现在完成更新 SET 中");
        assertFalse(block.contains("gas_no"), "gas_no 不得出现在完成更新 SET 中");
        assertFalse(block.contains("gas_concentration"), "gas_concentration/单位不得被完成更新覆写");
    }

    private static String mapperXmlText() throws Exception {
        return new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/main/resources/mapper/quality_control/QcmRecordMapper.xml")),
                java.nio.charset.StandardCharsets.UTF_8);
    }
    /** §4.0 仪器识别+满量程冻结：满量程与 Gen 零跨报告同源（CO=50ppm=50000ppb 归一 ppb，其余 500ppb）。 */
    @Test
    void fullScale_frozenPpbNormalized_CO50000Others500() {
        fullScale_frozen_body();
    }

    private void fullScale_frozen_body() {
        writer.freezeResultSnapshot(21L, "air.monitor.calibration.span_check",
                Collections.emptyMap(), null, null, null, null, 1L, "1", null, null); // SO2 code
        ArgumentCaptor<QcmRecord> captor1 = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper, Mockito.times(1)).updateResultSnapshot(captor1.capture());
        assertEquals(new BigDecimal("500"), captor1.getValue().getFullScale());

        writer.freezeResultSnapshot(22L, "air.monitor.calibration.span_check",
                Collections.emptyMap(), null, null, null, null, 1L, "4", null, null); // CO code
        ArgumentCaptor<QcmRecord> captor2 = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper, Mockito.times(2)).updateResultSnapshot(captor2.capture());
        assertEquals(new BigDecimal("50000"), captor2.getValue().getFullScale());

        writer.freezeResultSnapshot(23L, "air.monitor.calibration.span_check",
                Collections.emptyMap(), null, null, null, null, 1L, null, null, null);
        ArgumentCaptor<QcmRecord> captor3 = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper, Mockito.times(3)).updateResultSnapshot(captor3.capture());
        assertNull(captor3.getValue().getFullScale());
    }

    /** §4.0 仪器识别冻结：解析成功 → 设备名/SN 落列（只在冻结时刻读一次设备）。 */
    @Test
    void instrumentIdentity_frozenAtCompletion() {
        DeviceBase analyzer = mock(DeviceBase.class);
        when(analyzer.getName()).thenReturn("SO2分析仪-沙河站");
        when(analyzer.getSn()).thenReturn("XH2000E-001");
        DeviceRegistry registry = mock(DeviceRegistry.class);
        when(core.getDeviceRegistry()).thenReturn(registry);
        when(registry.getDeviceByID("dev-so2-1")).thenReturn(analyzer);

        try (MockedStatic<LogicDeviceReportSupport> support =
                     Mockito.mockStatic(LogicDeviceReportSupport.class)) {
            support.when(() -> LogicDeviceReportSupport.resolveAnalyzerPhysicalDeviceId(core, "SO2"))
                    .thenReturn("dev-so2-1");
            writer.freezeResultSnapshot(31L, "air.monitor.calibration.span_check",
                    Collections.emptyMap(), null, null, null, null, 1L, "1", null, null);
        }
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(captor.capture());
        assertEquals("SO2分析仪-沙河站", captor.getValue().getInstrumentName());
        assertEquals("XH2000E-001", captor.getValue().getInstrumentNo());
    }

    /** §4.0 仪器识别解析失败（无绑定/无 mappings）→ 仪器两列如实 null，快照主体照常写入。 */
    @Test
    void instrumentResolutionMissing_skipsWithoutBreakingSnapshot() {
        try (MockedStatic<LogicDeviceReportSupport> support =
                     Mockito.mockStatic(LogicDeviceReportSupport.class)) {
            support.when(() -> LogicDeviceReportSupport.resolveAnalyzerPhysicalDeviceId(core, "CO"))
                    .thenReturn(null);
            writer.freezeResultSnapshot(32L, "air.monitor.calibration.span_check",
                    Collections.emptyMap(), null, null, null, null, 1L, "4", null, null);
        }
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(captor.capture());
        assertNull(captor.getValue().getInstrumentName());
        assertNull(captor.getValue().getInstrumentNo());
        assertNotNull(captor.getValue().getFullScale());
    }

    /** 捕获最近一次冻结落库的行（一个用例内多次冻结时取最后一张）。 */
    private QcmRecord capturedRow() {
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper, Mockito.atLeastOnce()).updateResultSnapshot(captor.capture());
        List<QcmRecord> rows = captor.getAllValues();
        return rows.get(rows.size() - 1);
    }

    /** deviceCoefficients 判定键元素（execution_log JSON 回读形态 = Map 行），键序按键名契约。 */
    private static Map<String, Object> coeffRow(String channel, Float slopeBefore, Float interceptBefore,
                                                Float slopeAfter, Float interceptAfter, String reason) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("channel", channel);
        row.put("slopeBefore", slopeBefore);
        row.put("interceptBefore", interceptBefore);
        row.put("slopeAfter", slopeAfter);
        row.put("interceptAfter", interceptAfter);
        row.put("reason", reason);
        return row;
    }

    /** 跨度漂移五列成组冻结：零点溯源与判定公式一次落定，不单列漂移（单列漂移会让减零点口径无法溯源）。 */
    @Test
    void spanDriftColumns_frozenAsAGroup_fromSpanZeroSnapshot() {
        SpanZeroSnapshot z = new SpanZeroSnapshot(101L, new BigDecimal("0.35"),
                Instant.parse("2026-12-07T00:05:00Z"), "PAIRED", "SPAN_MINUS_ZERO");
        writer.freezeResultSnapshot(9L, "air.monitor.calibration.span_check", fullJudgement(),
                Collections.emptyList(), Collections.emptyList(), null, null, 1L, "1", null, z);
        QcmRecord row = capturedRow();
        assertEquals(101L, row.getZeroRecordId());
        assertEquals(new BigDecimal("0.35"), row.getZeroResponsePpb());
        assertEquals(Instant.parse("2026-12-07T00:05:00Z"), row.getZeroResponseMinute());
        assertEquals("PAIRED", row.getZeroResponseSource());
        assertEquals("SPAN_MINUS_ZERO", row.getDriftFormula());
    }

    /** 无快照（零点行/未产生判定事实）→ 五列整组不动落 NULL，不 0 化冒充。 */
    @Test
    void spanDriftColumns_allNullWhenNoSnapshot_andForZeroRecords() {
        writer.freezeResultSnapshot(9L, "air.monitor.calibration.zero_check", fullJudgement(),
                Collections.emptyList(), Collections.emptyList(), null, null, 1L, "1", null, null);
        QcmRecord row = capturedRow();
        assertNull(row.getZeroRecordId());
        assertNull(row.getZeroResponsePpb());
        assertNull(row.getZeroResponseMinute());
        assertNull(row.getZeroResponseSource());
        assertNull(row.getDriftFormula());
    }

    /** device_coeffs 原值落 JSON 串（null 如实保留、不修约）：缺键与空列表同义落 NULL，不落 "[]" 占位。 */
    @Test
    void deviceCoeffs_serializedAsJsonArray_missingOrEmptyGivesNull() {
        Map<String, Object> j = fullJudgement();
        j.put("deviceCoefficients", Arrays.asList(
                coeffRow("SO2", 1.023f, 0.4f, null, null, "unsupported"),
                coeffRow("NO", null, null, null, null, "missing")));
        writer.freezeResultSnapshot(9L, "air.monitor.calibration.span_check", j,
                Collections.emptyList(), Collections.emptyList(), null, null, 1L, "1", null, null);
        String json = capturedRow().getDeviceCoeffs();
        assertEquals("[{\"channel\":\"SO2\",\"slopeBefore\":1.023,\"interceptBefore\":0.4,\"slopeAfter\":null,\"interceptAfter\":null,\"reason\":\"unsupported\"},"
                + "{\"channel\":\"NO\",\"slopeBefore\":null,\"interceptBefore\":null,\"slopeAfter\":null,\"interceptAfter\":null,\"reason\":\"missing\"}]", json);
        j.remove("deviceCoefficients");
        writer.freezeResultSnapshot(9L, "air.monitor.calibration.span_check", j,
                Collections.emptyList(), Collections.emptyList(), null, null, 1L, "1", null, null);
        assertNull(capturedRow().getDeviceCoeffs(), "键缺失落 NULL");
        j.put("deviceCoefficients", Collections.emptyList());
        writer.freezeResultSnapshot(9L, "air.monitor.calibration.span_check", j,
                Collections.emptyList(), Collections.emptyList(), null, null, 1L, "1", null, null);
        assertNull(capturedRow().getDeviceCoeffs(), "空列表落 NULL（与缺键同义）");
    }

    /**
     * 取值分钟列只冻结判定事实——判定键为 ISO-8601 时刻串；键缺失如实 NULL（存量形态），
     * 不可解析=数据损坏，硬抛坏行可见。
     */
    @Test
    void deviceValueMinute_frozenFromJudgement_missingKeyGivesNull_badValueThrows() {
        Map<String, Object> j = fullJudgement();
        j.put("deviceValueMinute", "2026-12-07T00:05:00Z");
        writer.freezeResultSnapshot(9L, "air.monitor.calibration.zero_check", j, Collections.emptyList(),
                Collections.emptyList(), null, null, 1L, "1", null, null);
        assertEquals(Instant.parse("2026-12-07T00:05:00Z"), capturedRow().getDeviceValueMinute());

        writer.freezeResultSnapshot(9L, "air.monitor.calibration.zero_check", fullJudgement(),
                Collections.emptyList(), Collections.emptyList(), null, null, 1L, "1", null, null);
        assertNull(capturedRow().getDeviceValueMinute(), "存量形态：键缺失如实 NULL");

        Map<String, Object> bad = fullJudgement();
        bad.put("deviceValueMinute", "不是时刻");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> writer.freezeResultSnapshot(9L, "x", bad, Collections.emptyList(),
                        Collections.emptyList(), null, null, 1L, "1", null, null));
        assertTrue(ex.getMessage().contains("deviceValueMinute"));
    }

    /**
     * 稳定结论列随判定值同事务冻结：从判定键 deviceStability.outcome 读取，只认 STABLE/TIMEOUT；
     * 无轨迹如实 NULL（存量形态），其它取值硬抛坏行可见。
     */
    @Test
    void stabilityOutcome_frozenFromTrace_missingGivesNull_badValueThrows() {
        Map<String, Object> j = fullJudgement();
        j.put("deviceValueMinute", "2026-12-07T00:05:00Z");
        j.put("deviceStability", Collections.singletonMap("outcome", "TIMEOUT"));
        writer.freezeResultSnapshot(9L, "air.monitor.calibration.zero_check", j, Collections.emptyList(),
                Collections.emptyList(), null, null, 1L, "1", null, null);
        assertEquals("TIMEOUT", capturedRow().getStabilityOutcome());

        writer.freezeResultSnapshot(9L, "air.monitor.calibration.zero_check", fullJudgement(),
                Collections.emptyList(), Collections.emptyList(), null, null, 1L, "1", null, null);
        assertNull(capturedRow().getStabilityOutcome(), "存量形态：无轨迹如实 NULL");

        Map<String, Object> bad = fullJudgement();
        bad.put("deviceStability", Collections.singletonMap("outcome", "MAYBE"));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> writer.freezeResultSnapshot(9L, "x", bad, Collections.emptyList(),
                        Collections.emptyList(), null, null, 1L, "1", null, null));
        assertTrue(ex.getMessage().contains("stability_outcome"));
    }
}