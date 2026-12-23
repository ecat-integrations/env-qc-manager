package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiPointMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkPhaseStatus;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SpanCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPhase;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPoint;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordKeyParamMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPhaseMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.core.EcatCore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 「流程写入记录三种存法一致」锁（同源写出定案：三种存法由同一次计算写出，测试锁一致；
 * 「flow 写入的记录 log==列」不变量）。fixture 取自 2026-12-23 16:27 真实流程 run 的信封证据
 * （runs/test-20261223-162758-p3-qcm-record-measurement-envelope：零点 id=1、跨度 id=2——
 * 证据经详情读出塑形，分钟为站点时区展示串，fixture 按落库原形回写 UTC ISO；所取标量在
 * 3 位 HALF_EVEN 展示修约下不变形）。
 *
 * <p>三个锁面：① 写侧——真实 {@code ResultSnapshotWriter} 冻结路径产出的列/点表行 == 判定键
 * （log 的 result 体，解析走报告/装配共用的 {@code metricsForReport}）；② 读侧——同一记录
 * log 优先装配与去 log 列兜底装配的 measurement 同值；③ 跨源——点相位状态在 log
 * qcPhaseTimelines（读）与 qcm_record_phase 子表（写）两面同值且可枚举化。</p>
 *
 * @author coffee
 */
class SdkThreeSourceConsistencyLockTest {

    private QcmRecordMapper recordMapper;
    private QcmRecordPhaseMapper phaseMapper;
    private QcmRecordKeyParamMapper keyParamMapper;
    private QcmRecordPointMapper pointMapper;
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
        writer = new ResultSnapshotWriter(recordMapper, phaseMapper, keyParamMapper, pointMapper,
                mock(EcatCore.class));
    }

    /** 真实零点记录（run 证据 id=1，SO₂ 零点检查）：log 判定键 == 冻结列 == 记录列，读侧两面同值。 */
    @Test
    void realZeroRecord_logEqualsColumns_andMeasurementAgreesBothSources() {
        String log = "{\"params\": {\"qualityControlType\": \"zero_check\", \"parameter\": \"SO2\"},"
                + " \"result\": {\"stdValue\": 0.0, \"deviceValue\": 0.0, \"resultValue\": 0.0,"
                + " \"checkPassLimit\": 10.0, \"checkCalibLimit\": 25.0, \"isPass\": true,"
                + " \"deviceValueMinute\": \"2026-12-23T08:31:00Z\"},"
                + " \"statusMap\": {\"isPass\": true}}";
        QcmRecord record = record(1L, "1", "0");
        record.setStandardValue(new BigDecimal("0.0"));
        record.setMonitoringData(new BigDecimal("0.0"));
        record.setCalculatedValue(new BigDecimal("0.0"));
        record.setCheckPassLimit(new BigDecimal("10.0"));
        record.setCheckCalibLimit(new BigDecimal("25.0"));
        record.setDeviceValueMinute(Instant.parse("2026-12-23T08:31:00Z"));
        record.setExecutionLog(log);

        assertLogEqualsFrozenColumnsEqualsRecord(record,
                pair("stdValue", QcmRecord::getStandardValue, "0.0"),
                pair("deviceValue", QcmRecord::getMonitoringData, "0.0"),
                pair("resultValue", QcmRecord::getCalculatedValue, "0.0"),
                pair("checkPassLimit", QcmRecord::getCheckPassLimit, "10.0"),
                pair("checkCalibLimit", QcmRecord::getCheckCalibLimit, "25.0"));

        ZeroCheckMeasurement fromLog = (ZeroCheckMeasurement) assembleFrom(record, null);
        assertEquals(new BigDecimal("0.00"), fromLog.getReading().getValue().getValue());
        assertEquals(new BigDecimal("0.00"), fromLog.getStandardConcentration().getValue());
        assertEquals(Instant.parse("2026-12-23T08:31:00Z"), fromLog.getReading().getMinute());

        // 读侧：去 log 列兜底装配同值（log==列 的测量面等价性，整对象相等）
        record.setExecutionLog(null);
        ZeroCheckMeasurement fromColumns = (ZeroCheckMeasurement) assembleFrom(record, null);
        assertEquals(fromLog, fromColumns);
    }

    /** 真实跨度记录（run 证据 id=2，NO₂ 跨度只检查）：log 判定键 == 冻结列 == 记录列（含漂移公式），读侧两面同值。 */
    @Test
    void realSpanRecord_logEqualsColumns_andMeasurementAgreesBothSources() {
        String log = "{\"params\": {\"qualityControlType\": \"span_check_only\", \"parameter\": \"NO2\","
                + " \"concentrationPpb\": 400},"
                + " \"result\": {\"resultValue\": 0.0, \"stdValue\": 400.0, \"deviceValue\": 400.0,"
                + " \"checkPassLimit\": 5.0, \"checkCalibLimit\": 10.0, \"isPass\": true,"
                + " \"driftFormula\": \"SPAN_ONLY\", \"deviceValueMinute\": \"2026-12-23T08:36:00Z\"},"
                + " \"statusMap\": {\"isPass\": true}}";
        QcmRecord record = record(2L, "2", "9");
        record.setStandardValue(new BigDecimal("400.0"));
        record.setMonitoringData(new BigDecimal("400.0"));
        record.setCalculatedValue(new BigDecimal("0.0"));
        record.setCheckPassLimit(new BigDecimal("5.0"));
        record.setCheckCalibLimit(new BigDecimal("10.0"));
        record.setDriftFormula("SPAN_ONLY");
        record.setDeviceValueMinute(Instant.parse("2026-12-23T08:36:00Z"));
        record.setExecutionLog(log);

        assertLogEqualsFrozenColumnsEqualsRecord(record,
                pair("stdValue", QcmRecord::getStandardValue, "400.0"),
                pair("deviceValue", QcmRecord::getMonitoringData, "400.0"),
                pair("resultValue", QcmRecord::getCalculatedValue, "0.0"),
                pair("checkPassLimit", QcmRecord::getCheckPassLimit, "5.0"),
                pair("checkCalibLimit", QcmRecord::getCheckCalibLimit, "10.0"));
        // 漂移公式 log==列（成组快照事实）
        assertEquals("SPAN_ONLY", QualityControlExecutionLogHelper
                .metricsForReport(log).get("driftFormula"));

        SpanCheckMeasurement fromLog = (SpanCheckMeasurement) assembleFrom(record, null);
        assertEquals(new BigDecimal("400.00"), fromLog.getReading().getValue().getValue());
        assertEquals(new BigDecimal("400.00"), fromLog.getStandardConcentration().getValue());
        assertEquals(new BigDecimal("0.0"), fromLog.getSpanDrift().getValue());
        assertEquals(Instant.parse("2026-12-23T08:36:00Z"), fromLog.getReading().getMinute());

        // 读侧：去 log 列兜底装配同值（整对象相等）
        record.setExecutionLog(null);
        SpanCheckMeasurement fromColumns = (SpanCheckMeasurement) assembleFrom(record, null);
        assertEquals(fromLog, fromColumns);
    }

    /**
     * 序列面（点表存法）：log result 序列经真实冻结路径写点表行，逐位相等（log==子表）；
     * 冻结产物回灌记录行后，读侧 log 优先装配 == 列/点表兜底装配。
     */
    @Test
    void seriesWrittenByRealFreeze_pointRowsEqualLogSeries_andMeasurementAgrees() {
        String log = "{\"params\": {\"qualityControlType\": \"multi_check\", \"parameter\": \"SO2\"},"
                + " \"result\": {\"stdValues\": [0.0, 400.0], \"deviceValues\": [1.0, 401.0],"
                + " \"slope\": 0.998, \"intercept\": 0.12, \"correlation\": 0.9999, \"isPass\": true},"
                + " \"statusMap\": {\"isPass\": true}}";
        Map<String, Object> metrics = QualityControlExecutionLogHelper.metricsForReport(log);

        writer.freezeResultSnapshot(3L, "air.monitor.calibration.multi_check", metrics,
                Collections.emptyList(), Collections.emptyList(), null, null,
                1_700_000_000_000L, "SO2", null, null);

        // 冻结列 == log 标量
        ArgumentCaptor<QcmRecord> rowCaptor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(rowCaptor.capture());
        QcmRecord row = rowCaptor.getValue();
        assertEquals(new BigDecimal("0.998"), row.getSlope());
        assertEquals(new BigDecimal("0.12"), row.getIntercept());
        assertEquals(new BigDecimal("0.9999"), row.getCorrelation());

        // 点表行 == log 序列（逐位）
        ArgumentCaptor<List<QcmRecordPoint>> pointCaptor = rawListCaptor();
        verify(pointMapper).insertBatch(pointCaptor.capture());
        List<QcmRecordPoint> pointRows = pointCaptor.getValue();
        List<?> logStd = (List<?>) metrics.get("stdValues");
        List<?> logDev = (List<?>) metrics.get("deviceValues");
        assertEquals(logStd.size(), pointRows.size());
        for (int i = 0; i < pointRows.size(); i++) {
            assertEquals(new BigDecimal(String.valueOf(logStd.get(i))), pointRows.get(i).getStdValue(),
                    "点表 stdValue[" + i + "] 必须等于 log 序列值");
            assertEquals(new BigDecimal(String.valueOf(logDev.get(i))), pointRows.get(i).getDeviceValue(),
                    "点表 deviceValue[" + i + "] 必须等于 log 序列值");
        }

        // 读侧：log 优先装配 == 冻结列/点表兜底装配
        QcmRecord record = record(3L, "1", "2");
        record.setSlope(row.getSlope());
        record.setIntercept(row.getIntercept());
        record.setCorrelation(row.getCorrelation());
        record.setExecutionLog(log);
        MultiPointMeasurement fromLog = (MultiPointMeasurement) assembleFrom(record, pointRows);
        record.setExecutionLog(null);
        MultiPointMeasurement fromStored = (MultiPointMeasurement) assembleFrom(record, pointRows);
        assertEquals(fromLog.getPoints().size(), fromStored.getPoints().size());
        for (int i = 0; i < fromLog.getPoints().size(); i++) {
            assertEquals(fromLog.getPoints().get(i).getStandardConcentration(),
                    fromStored.getPoints().get(i).getStandardConcentration(), "点[" + i + "] 标气");
            assertEquals(fromLog.getPoints().get(i).getReading().getValue(),
                    fromStored.getPoints().get(i).getReading().getValue(), "点[" + i + "] 读数");
        }
        assertEquals(fromLog.getSlope(), fromStored.getSlope());
        assertEquals(fromLog.getIntercept(), fromStored.getIntercept());
        assertEquals(fromLog.getCorrelation(), fromStored.getCorrelation());
    }

    /**
     * 点相位状态跨源锁：log qcPhaseTimelines（读面）与 qcm_record_phase 子表行（写面，
     * 同一批行经真实冻结路径落库）两面状态同值，且 measurement 点相位可枚举化对齐。
     */
    @Test
    void pointPhaseStatus_matchesSubtableRowsFrozenFromSameLog() {
        List<Map<String, Object>> timelines = new ArrayList<>();
        timelines.add(phaseRow("check", "零点检查（稳定取分钟均值+判定）", "COMPLETED"));
        timelines.add(phaseRow("point_0", "浓度点 1", "COMPLETED"));
        timelines.add(phaseRow("point_1", "浓度点 2", "FAILED"));
        String logWithTimelines = "{\"qcPhaseTimelines\": " + JsonUtils.toJsonString(timelines) + ","
                + " \"result\": {\"stdValues\": [0.0, 400.0], \"deviceValues\": [1.0, 401.0]},"
                + " \"statusMap\": {}}";

        // 同一批时间线行经真实冻结路径落 qcm_record_phase（编排器从同一 log 解析喂入的形态）
        List<ResultSnapshotWriter.PhaseSnapshot> snapshots = new ArrayList<>();
        for (Map<String, Object> row : timelines) {
            snapshots.add(new ResultSnapshotWriter.PhaseSnapshot(
                    String.valueOf(row.get("phaseCode")), String.valueOf(row.get("phaseName")),
                    null, null, null, String.valueOf(row.get("phaseStatus"))));
        }
        writer.freezeResultSnapshot(4L, "air.monitor.calibration.multi_check",
                QualityControlExecutionLogHelper.metricsForReport(logWithTimelines),
                snapshots, Collections.emptyList(), null, null, 1L, "SO2", null, null);
        ArgumentCaptor<List<QcmRecordPhase>> phaseCaptor = rawListCaptor();
        verify(phaseMapper).insertBatch(phaseCaptor.capture());
        List<QcmRecordPhase> phaseRows = phaseCaptor.getValue();
        assertEquals(3, phaseRows.size());

        // 读面：measurement 点相位（log qcPhaseTimelines 派生）== 子表行状态枚举化
        QcmRecord record = record(4L, "1", "2");
        record.setExecutionLog(logWithTimelines);
        List<QcmRecordPoint> points = Arrays.asList(
                point(0, new BigDecimal("0"), new BigDecimal("1.0")),
                point(1, new BigDecimal("400"), new BigDecimal("401.0")));
        MultiPointMeasurement multi = (MultiPointMeasurement) assembleFrom(record, points);
        for (int i = 0; i < 2; i++) {
            String subtableStatus = phaseRows.get(i + 1).getPhaseStatus(); // +1 跳过 check 行
            assertNotNull(subtableStatus);
            assertEquals(SdkPhaseStatus.fromStored(subtableStatus),
                    multi.getPoints().get(i).getPhaseStatus(),
                    "点[" + i + "] 相位状态在 log 与子表两面必须同值");
        }
        assertEquals(SdkPhaseStatus.COMPLETED, multi.getPoints().get(0).getPhaseStatus());
        assertEquals(SdkPhaseStatus.FAILED, multi.getPoints().get(1).getPhaseStatus());
    }

    // ===== 断言与造数 =====

    /** 写侧锁：log 判定键经真实冻结路径产出的列 == fixture 记录列 == log 原值（三面逐项）。 */
    private void assertLogEqualsFrozenColumnsEqualsRecord(QcmRecord record, ScalarPair... pairs) {
        Map<String, Object> metrics = QualityControlExecutionLogHelper.metricsForReport(record.getExecutionLog());
        writer.freezeResultSnapshot(record.getId(), "air.monitor.calibration.check", metrics,
                Collections.emptyList(), Collections.emptyList(), null, null, 1L,
                record.getParameter(), null, null);
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper).updateResultSnapshot(captor.capture());
        QcmRecord frozen = captor.getValue();
        for (ScalarPair pair : pairs) {
            assertEquals(new BigDecimal(pair.expected), pair.column.apply(frozen),
                    "log 判定键 " + pair.logKey + " 经冻结路径写列必须保持原值");
            assertEquals(new BigDecimal(pair.expected), pair.column.apply(record),
                    "fixture 记录列 " + pair.logKey + " 必须与 log 同值（三种存法一致）");
        }
    }

    private static SdkMeasurement assembleFrom(QcmRecord record, List<QcmRecordPoint> points) {
        return MeasurementAssembler.assembleFromRecord(record, points);
    }

    private static QcmRecord record(long id, String parameter, String qcType) {
        QcmRecord record = new QcmRecord();
        record.setId(id);
        record.setParameter(parameter);
        record.setQualityControlType(qcType);
        record.setExecutionStatus(2);
        return record;
    }

    private static QcmRecordPoint point(int seq, BigDecimal std, BigDecimal device) {
        QcmRecordPoint row = new QcmRecordPoint();
        row.setSeq(seq);
        row.setStdValue(std);
        row.setDeviceValue(device);
        return row;
    }

    private static Map<String, Object> phaseRow(String code, String name, String status) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("phaseCode", code);
        row.put("phaseName", name);
        row.put("phaseStatus", status);
        return row;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> ArgumentCaptor<List<T>> rawListCaptor() {
        return ArgumentCaptor.forClass((Class) List.class);
    }

    private static ScalarPair pair(String logKey, Function<QcmRecord, BigDecimal> column, String expected) {
        return new ScalarPair(logKey, column, expected);
    }

    /** log 判定键 → 记录列的成对断言项（expected=两面的共同原值）。 */
    private static final class ScalarPair {
        final String logKey;
        final Function<QcmRecord, BigDecimal> column;
        final String expected;

        ScalarPair(String logKey, Function<QcmRecord, BigDecimal> column, String expected) {
            this.logKey = logKey;
            this.column = column;
            this.expected = expected;
        }
    }
}
