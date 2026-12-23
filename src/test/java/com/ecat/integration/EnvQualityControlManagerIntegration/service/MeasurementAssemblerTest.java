package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvCalibrationComposerIntegration.QcGas;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcNumericRules;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AccuracyMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AuditSpanMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ConversionMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiPointMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.PrecisionMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkCoefficient;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDeviceCoefficient;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDriftFormula;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkGasChannel;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkGasKind;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkLimitKind;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkPhaseStatus;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcType;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStability;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStabilityOutcome;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStandardGas;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTimedQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkUnreadableReason;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkZeroDriftSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SpanCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPoint;
import com.ecat.core.State.Unit.AirVolumeUnit;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * measurement 装配测试（设计语义手算期望，不抄输出）：CO 同源（旧扁平字段=落库 ppb 原值、
 * measurement=ppm 修约值）、日志优先/列兜底翻转、哨兵读数、存量缺键、复测适用门、精密度轮
 * 分组与分钟、配对零点组、系数原值 modified、平局修约、稳定度结局三值。
 *
 * @author coffee
 */
class MeasurementAssemblerTest {

    // ===== CO 零点同源（旧扁平字段原值 vs measurement 换算修约）=====

    @Test
    void coZeroCheck_flatFieldsKeepStoredPpbWhileMeasurementReadsPpm() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        String log = executionLog(
                "\"result\": {\"stdValue\": 0.0, \"deviceValue\": 25000.0, \"resultValue\": 25000.0,"
                        + " \"checkPassLimit\": 10.0, \"checkCalibLimit\": 20.0}");
        SdkMeasurement m = MeasurementAssembler.assemble(record, SdkQcType.ZERO_CHECK,
                Collections.emptyList(), log, snapshot(), null);

        ZeroCheckMeasurement zero = (ZeroCheckMeasurement) m;
        // 落库原值面（ppb 原值，CO 亦然——设计稿 §1.3 旧扁平字段语义不变）
        assertEquals(new BigDecimal("25000.0"), record.getMonitoringData());
        // measurement=ppm 修约值（手算：25000 ppb × 0.001 = 25 ppm，HALF_EVEN 3 位 = 25.000）
        SdkTimedQuantity reading = zero.getReading();
        assertEquals(new BigDecimal("25.000"), reading.getValue().getValue());
        assertEquals("ppm", reading.getValue().getUnitName());
        assertEquals("AirVolumeUnit.PPM", reading.getValue().getUnit());
        assertEquals(3, reading.getValue().getDecimals());
        // 标气 0 ppb → 0.000 ppm
        assertEquals(new BigDecimal("0.000"), zero.getStandardConcentration().getValue());
        // 零点漂移 = resultValue（25000 ppb → 25.000 ppm）
        assertEquals(new BigDecimal("25.000"), zero.getZeroDrift().getValue());
        // 判定限对称区间（classify(|drift|, limit) 语义）：零点族形状 SYMMETRIC，限值 ±10 ppb → 0.010 ppm
        assertEquals(SdkLimitKind.SYMMETRIC, zero.getPassLimit().getKind());
        assertEquals(new BigDecimal("0.010"), zero.getPassLimit().getValue().getValue());
        assertEquals(3, zero.getPassLimit().getValue().getDecimals());
        // 校准限 ±20 ppb → 0.020 ppm
        assertEquals(SdkLimitKind.SYMMETRIC, zero.getCalibLimit().getKind());
        assertEquals(new BigDecimal("0.020"), zero.getCalibLimit().getValue().getValue());
        // 报告文本规则：去尾零 + 空格 + 单位（与报告域同口径，详见 SdkQuantityDisplayTest 逐字对锁）
        assertEquals("25 ppm", reading.getValue().display());
    }

    /** SO₂ 浓度走 ppb 2 位（HALF_EVEN 平局五成双：0.125 ppb → 0.12；25000 → 25000.00）。 */
    @Test
    void so2ZeroCheck_concentrationStaysPpbTwoDecimals() {
        QcmRecord record = coRecord();
        record.setParameter("1");
        record.setMonitoringData(null);
        record.setQualityControlType("0");
        String log = executionLog("\"result\": {\"deviceValue\": 1.25}");
        ZeroCheckMeasurement zero = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), log, snapshot(), null);
        assertEquals(new BigDecimal("1.25"), zero.getReading().getValue().getValue());
        assertEquals("ppb", zero.getReading().getValue().getUnitName());
        assertEquals("AirVolumeUnit.PPB", zero.getReading().getValue().getUnit());
        assertEquals(2, zero.getReading().getValue().getDecimals());
    }

    // ===== 取数规则（读侧唯一入口定案）：执行日志优先、无日志才回落记录列 =====

    /** log 与列不一致时 log 赢（log 是 flow 权威产物）；去掉 log（人工录入形态）列兜底同值入量。 */
    @Test
    void logWinsOverColumn_whenBothPresent_columnFallbackWithoutLog() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        record.setMonitoringData(new BigDecimal("99999.0"));
        String log = executionLog("\"result\": {\"deviceValue\": 25000.0}");
        ZeroCheckMeasurement fromLog = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), log, snapshot(), null);
        assertEquals(new BigDecimal("25.000"), fromLog.getReading().getValue().getValue(),
                "log 与列并存时 measurement 取 log（flow 权威产物）");

        // 无日志（REST 人工录入/legacy）：列兜底，99999 ppb → 99.999 ppm
        ZeroCheckMeasurement fromColumn = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), executionLog(""), snapshot(), null);
        assertEquals(new BigDecimal("99.999"), fromColumn.getReading().getValue().getValue());
    }

    /** 判定读数带取值分钟：log deviceValueMinute 优先，列兜底（同一次完成冻结、两处同值）。 */
    @Test
    void readingMinute_fromLogWithColumnFallback() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        String log = executionLog(
                "\"result\": {\"deviceValue\": 25000.0, \"deviceValueMinute\": \"2026-12-23T08:30:00Z\"}");
        ZeroCheckMeasurement fromLog = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), log, snapshot(), null);
        assertEquals(Instant.parse("2026-12-23T08:30:00Z"), fromLog.getReading().getMinute());

        ZeroCheckMeasurement fromColumn = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), executionLog(""), snapshot(), null);
        assertNull(fromColumn.getReading().getMinute(), "log 与列都无分钟 → null（存量缺键），不猜");
    }

    // ===== 复测与稳定度 =====

    @Test
    void verificationAndStability_assembledFromLogTrace() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        // 校准相位已完成（复测适用门通过）+ 复测 12345.6 ppb → 12.3456 → HALF_EVEN 3 位 = 12.346 ppm；
        // 窗口值 300 ppb → 0.300 ppm
        String log = executionLog(
                "\"qcPhaseTimelines\": [{\"phaseCode\": \"calibration\", \"phaseName\": \"自动校准（按需）\","
                        + " \"phaseStatus\": \"COMPLETED\", \"endTimeMillis\": 1798014731037}],"
                        + " \"result\": {\"verificationValue\": 12345.6, \"verificationMinute\": \"2026-12-23T08:30:00Z\","
                        + " \"deviceStability\": {\"outcome\": \"STABLE\", \"elapsedSeconds\": 95,"
                        + " \"evaluations\": [{\"atMinute\": \"2026-12-23T08:28:00Z\","
                        + " \"windowValues\": [100.5, 300.0], \"p\": 0.5, \"stable\": true}]}}");
        ZeroCheckMeasurement zero = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), log, snapshot(), null);

        SdkTimedQuantity verification = zero.getVerification();
        assertEquals(Instant.parse("2026-12-23T08:30:00Z"), verification.getMinute());
        assertEquals(new BigDecimal("12.346"), verification.getValue().getValue());
        // 稳定度：末次评估承载波动/取值分钟/窗口；结局枚举 STABLE
        SdkStability stability = zero.getStability();
        assertEquals(SdkStabilityOutcome.STABLE, stability.getOutcome());
        assertEquals(95L, stability.getElapsed().getSeconds());
        assertEquals(Instant.parse("2026-12-23T08:28:00Z"), stability.getSamplingMinute());
        assertEquals(2, stability.getWindow().size());
        // 不变量：窗口非空时 samplingMinute == 窗口末条 minute
        assertEquals(stability.getSamplingMinute(),
                stability.getWindow().get(stability.getWindow().size() - 1).getMinute());
        // 窗口第 i 值分钟 = atMinute−(n−1−i) 分钟：首位 08:27（等待 1 分钟）、末位 08:28
        assertEquals(Instant.parse("2026-12-23T08:27:00Z"), stability.getWindow().get(0).getMinute());
        // 100.5 ppb → 0.1005 ppm → HALF_EVEN 3 位平局五成双 → 0.100（真平局保持，HALF_EVEN 五成双语义）
        assertEquals(new BigDecimal("0.100"), stability.getWindow().get(0).getValue().getValue());
        assertEquals(new BigDecimal("0.300"), stability.getWindow().get(1).getValue().getValue());
        // 波动 P=0.5 ppb → 0.0005 ppm → HALF_EVEN 3 位平局五成双 → 0.000
        assertEquals(new BigDecimal("0.000"), stability.getFluctuation().getValue());
    }

    /** 复测适用门：自动校准相位未完成（SKIPPED/未到达/无时间线）→ 复测如实 null，不适用≠没读数。 */
    @Test
    void verification_gateRequiresCompletedCalibrationPhase() {
        // 相位 SKIPPED（按需跳过）——即便 log 里带了复测键也不出值
        QcmRecord skipped = coRecord();
        skipped.setQualityControlType("0");
        String skippedLog = executionLog(
                "\"qcPhaseTimelines\": [{\"phaseCode\": \"calibration\", \"phaseStatus\": \"SKIPPED\","
                        + " \"endTimeMillis\": 1798014731037}],"
                        + " \"result\": {\"verificationValue\": 12345.6, \"verificationMinute\": \"2026-12-23T08:30:00Z\"}}");
        ZeroCheckMeasurement skippedZero = (ZeroCheckMeasurement) MeasurementAssembler.assemble(skipped,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), skippedLog, snapshot(), null);
        assertNull(skippedZero.getVerification());

        // calibration 行无结束时间（未完成）同门
        QcmRecord pending = coRecord();
        pending.setQualityControlType("0");
        String pendingLog = executionLog(
                "\"qcPhaseTimelines\": [{\"phaseCode\": \"calibration\", \"phaseStatus\": \"ACTIVE\"}],"
                        + " \"result\": {\"verificationValue\": 12345.6}}");
        ZeroCheckMeasurement pendingZero = (ZeroCheckMeasurement) MeasurementAssembler.assemble(pending,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), pendingLog, snapshot(), null);
        assertNull(pendingZero.getVerification());

        // 无时间线（存量）同门
        QcmRecord legacy = coRecord();
        legacy.setQualityControlType("0");
        String legacyLog = executionLog("\"result\": {\"verificationValue\": 12345.6}}");
        ZeroCheckMeasurement legacyZero = (ZeroCheckMeasurement) MeasurementAssembler.assemble(legacy,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), legacyLog, snapshot(), null);
        assertNull(legacyZero.getVerification());
    }

    /** 结局折叠四形态：有评估按原词（TIMEOUT→UNSTABLE）；无评估时 TIMEOUT→TIMEOUT、STABLE→NOT_EVALUABLE；
     *  轨迹整体缺失 → stability 如实 null（不走折叠）。 */
    @Test
    void stabilityOutcome_foldingForms() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        // 形态一：TIMEOUT + 有评估 → UNSTABLE（到时取值，窗口在）
        String timeoutEvaluatedLog = executionLog(
                "\"result\": {\"deviceStability\": {\"outcome\": \"TIMEOUT\", \"elapsedSeconds\": 200,"
                        + " \"evaluations\": [{\"atMinute\": \"2026-12-23T08:30:00Z\","
                        + " \"windowValues\": [400.0], \"p\": 1.5, \"stable\": false}]}}");
        ZeroCheckMeasurement timedOut = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), timeoutEvaluatedLog, snapshot(), null);
        assertEquals(SdkStabilityOutcome.UNSTABLE, timedOut.getStability().getOutcome());
        assertEquals(1, timedOut.getStability().getWindow().size());

        // 形态二：TIMEOUT + 无评估 → TIMEOUT（超时收尾但无任何评估，与无可评估窗口分立）
        String timeoutNoEvalLog = executionLog(
                "\"result\": {\"deviceStability\": {\"outcome\": \"TIMEOUT\", \"evaluations\": []}}");
        ZeroCheckMeasurement timeoutNoEval = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), timeoutNoEvalLog, snapshot(), null);
        assertEquals(SdkStabilityOutcome.TIMEOUT, timeoutNoEval.getStability().getOutcome());
        assertTrue(timeoutNoEval.getStability().getWindow().isEmpty());
        assertNull(timeoutNoEval.getStability().getSamplingMinute());

        // 形态三：STABLE + 无评估 → NOT_EVALUABLE（无可评估窗口）
        String stableNoEvalLog = executionLog(
                "\"result\": {\"deviceStability\": {\"outcome\": \"STABLE\", \"evaluations\": []}}");
        ZeroCheckMeasurement stableNoEval = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), stableNoEvalLog, snapshot(), null);
        assertEquals(SdkStabilityOutcome.NOT_EVALUABLE, stableNoEval.getStability().getOutcome());
        assertTrue(stableNoEval.getStability().getWindow().isEmpty());
        assertNull(stableNoEval.getStability().getFluctuation());

        // 形态外：轨迹整体缺失 → stability 如实 null（存量缺键不折叠）
        ZeroCheckMeasurement noTrace = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), executionLog(""), snapshot(), null);
        assertNull(noTrace.getStability());
    }

    /** 复测读数的稳定度轨迹：与复测值同一适用门（校准相位完成才有），轨迹键缺失 null。 */
    @Test
    void verificationStability_gatedWithVerification() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        String calibratedPrefix = "\"qcPhaseTimelines\": [{\"phaseCode\": \"calibration\","
                + " \"phaseStatus\": \"COMPLETED\", \"endTimeMillis\": 1798014731037}],";
        // 门通过 + verificationStability 在 → 出轨迹
        String withTrace = executionLog(calibratedPrefix
                + " \"result\": {\"verificationValue\": 12345.6, \"verificationMinute\": \"2026-12-23T08:30:00Z\","
                + " \"verificationStability\": {\"outcome\": \"STABLE\", \"elapsedSeconds\": 60,"
                + " \"evaluations\": [{\"atMinute\": \"2026-12-23T08:29:00Z\","
                + " \"windowValues\": [12000.0, 12300.0], \"p\": 150.0, \"stable\": true}]}}");
        ZeroCheckMeasurement gated = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), withTrace, snapshot(), null);
        assertNotNull(gated.getVerificationStability());
        assertEquals(SdkStabilityOutcome.STABLE, gated.getVerificationStability().getOutcome());
        assertEquals(Instant.parse("2026-12-23T08:29:00Z"),
                gated.getVerificationStability().getSamplingMinute());

        // 门未过（校准 SKIPPED）→ 无复测 → 轨迹同 null（键在也不给）
        String skippedLog = executionLog("\"qcPhaseTimelines\": [{\"phaseCode\": \"calibration\","
                + " \"phaseStatus\": \"SKIPPED\", \"endTimeMillis\": 1798014731037}],"
                + " \"result\": {\"verificationStability\": {\"outcome\": \"STABLE\", \"evaluations\": []}}}}");
        ZeroCheckMeasurement skipped = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), skippedLog, snapshot(), null);
        assertNull(skipped.getVerification());

        // 门通过但轨迹键缺失 → null（存量缺键）
        String noTrace = executionLog(calibratedPrefix
                + " \"result\": {\"verificationValue\": 12345.6, \"verificationMinute\": \"2026-12-23T08:30:00Z\"}}");
        ZeroCheckMeasurement legacy = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), noTrace, snapshot(), null);
        assertNotNull(legacy.getVerification());
        assertNull(legacy.getVerificationStability());
    }

    /** 未知稳定度结局原词（词汇漂移）→ 折叠入口先验 IAE 带原值，不猜。 */
    @Test
    void stabilityOutcome_unknownVocabularyThrows() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        String log = executionLog(
                "\"result\": {\"deviceStability\": {\"outcome\": \"MAYBE\", \"evaluations\": []}}");
        try {
            MeasurementAssembler.assemble(record, SdkQcType.ZERO_CHECK,
                    Collections.emptyList(), log, snapshot(), null);
            throw new AssertionError("期望 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("MAYBE"));
        }
    }

    // ===== 哨兵读数（哨兵保条）：value null、minute 照给、条目不丢 =====

    @Test
    void sentinelReadings_keepMinuteAndSlotWithoutDroppingEntries() {
        QcmRecord record = coRecord();
        record.setParameter("2");
        record.setQualityControlType("5");
        // jsonSafeMetricTree 落库形态：NaN 已净化为 null；缺监测仪哨兵分钟 null 与有值分钟混排
        String log = executionLog(
                "\"result\": {\"origNoDatas\": [123.4, null, 500.0],"
                        + " \"origNoMinutes\": [\"2026-12-23T09:00:00Z\", null, \"2026-12-23T09:02:00Z\"],"
                        + " \"origNoxDatas\": [1.0, 2.0, null],"
                        + " \"origNoxMinutes\": [\"2026-12-23T09:00:00Z\", \"2026-12-23T09:01:00Z\", \"2026-12-23T09:02:00Z\"],"
                        + " \"origNoAvg\": 311.7, \"origNoxAvg\": 1.5, \"remNoDatas\": [], \"remNoxDatas\": [],"
                        + " \"efficiency\": 96.25}");
        ConversionMeasurement conversion = (ConversionMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.CONVERSION_CHECK, Collections.emptyList(), log, snapshot(), null);

        List<SdkTimedQuantity> noReadings = conversion.getOrig().getNoReadings();
        assertEquals(3, noReadings.size());
        assertNull(noReadings.get(1).getValue().getValue());
        assertNull(noReadings.get(1).getMinute());
        // 有值位照常（NO 通道：NO₂/NOx 走 NO 通道 → ppb 2 位；123.4 → 123.40）
        assertEquals(new BigDecimal("123.40"), noReadings.get(0).getValue().getValue());
        assertEquals(new BigDecimal("500.00"), noReadings.get(2).getValue().getValue());
        // NOx 序列等长对齐、哨兵位保形
        assertEquals(3, conversion.getOrig().getNoxReadings().size());
        assertNull(conversion.getOrig().getNoxReadings().get(2).getValue().getValue());
        assertEquals(Instant.parse("2026-12-23T09:02:00Z"), conversion.getOrig().getNoxReadings().get(2).getMinute());
        // 哨兵槽位单位三元 == composer 统一配置源该气种规则口径（concentrationUnit/concentrationDecimals，不造量）
        QcNumericRules rules = QcNumericRules.rules();
        SdkQuantity sentinel = conversion.getOrig().getNoxReadings().get(2).getValue();
        assertEquals(rules.concentrationUnit(QcGas.NO).getFullUnitString(), sentinel.getUnit());
        assertEquals(rules.concentrationUnit(QcGas.NO).getName(), sentinel.getUnitName());
        assertEquals(rules.concentrationDecimals(QcGas.NO), sentinel.getDecimals());
        // 效率 2 位（转换效率位数规则 2 位）；遗留键 conversionEfficiency 兜底见下一用例
        assertEquals(new BigDecimal("96.25"), conversion.getEfficiency().getValue());
        assertEquals("%", conversion.getEfficiency().getUnitName());
    }

    /** 效率遗留键兜底集中装配一处（遗留键兜底集中）：无现行键 efficiency 时回落 legacy 键 conversionEfficiency。 */
    @Test
    void conversion_efficiencyLegacyKeyFallback() {
        QcmRecord record = coRecord();
        record.setParameter("2");
        record.setQualityControlType("5");
        String log = executionLog(
                "\"result\": {\"origNoDatas\": [100.0], \"remNoDatas\": [20.0],"
                        + " \"conversionEfficiency\": 80.0}");
        ConversionMeasurement conversion = (ConversionMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.CONVERSION_CHECK, Collections.emptyList(), log, snapshot(), null);
        assertEquals(new BigDecimal("80.00"), conversion.getEfficiency().getValue());
    }

    // ===== 存量缺键：null 不抛不伪造 =====

    @Test
    void legacyLogMissingKeys_yieldNullFieldsWithoutThrowing() {
        QcmRecord record = coRecord();
        record.setMonitoringData(null);
        record.setQualityControlType("0");
        ZeroCheckMeasurement zero = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), executionLog(""), snapshot(), null);
        assertNull(zero.getReading());
        assertNull(zero.getStandardConcentration());
        assertNull(zero.getZeroDrift());
        assertNull(zero.getPassLimit());
        assertNull(zero.getVerification());
        assertNull(zero.getStability());
        // 系数快照缺失 → null（不给空列表冒充「有」）
        assertNull(zero.getCoefficients());

        // 整条 execution_log 缺失（运行中纯文本形态）同语义
        ZeroCheckMeasurement bare = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), null, snapshot(), null);
        assertNull(bare.getReading());
    }

    // ===== 多点：log 优先/点表兜底 + 快照 percent + 相位状态枚举 =====

    @Test
    void multiPoint_logFirstWithPointTableFallback() {
        QcmRecord record = coRecord();
        record.setParameter("1");
        record.setQualityControlType("2");
        record.setSlope(new BigDecimal("0.9951"));
        record.setIntercept(new BigDecimal("12.3456"));
        record.setCorrelation(new BigDecimal("0.99991"));
        // log 序列与点表值故意不同（99.0/999.0）：log 赢（子表是列的派生序列面）
        String log = executionLog(
                "\"qcPhaseTimelines\": [{\"phaseCode\": \"point_0\", \"phaseStatus\": \"COMPLETED\","
                        + " \"phaseName\": \"浓度点 1\"},"
                        + " {\"phaseCode\": \"point_1\", \"phaseName\": \"浓度点 2\"}],"
                        + " \"result\": {\"stdValues\": [0, 400], \"deviceValues\": [5.0, 402.5],"
                        + " \"deviceValueMinutes\": [\"2026-12-23T10:00:00Z\", \"2026-12-23T10:05:00Z\"],"
                        + " \"stabilities\": []}}");
        List<QcmRecordPoint> points = new ArrayList<>();
        points.add(point(0, new BigDecimal("0"), new BigDecimal("99.0")));
        points.add(point(1, new BigDecimal("888"), new BigDecimal("999.0")));
        Map<String, Object> snapshot = snapshot();
        snapshot.put("pointPercents", Arrays.asList(0, 0.8));
        MultiPointMeasurement multi = (MultiPointMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.MULTI_CHECK, points, log, snapshot, null);

        assertEquals(2, multi.getPoints().size());
        // 梯度点参数回显：0~1 存储口径 ×100 成百分比量（0.8 → 80 %），不经指标修约
        assertEquals(new BigDecimal("0"), multi.getPoints().get(0).getPercent().getValue());
        assertEquals(new BigDecimal("80"), multi.getPoints().get(1).getPercent().getValue());
        assertEquals("RatioUnit.PERCENT", multi.getPoints().get(1).getPercent().getUnit());
        assertEquals("%", multi.getPoints().get(1).getPercent().getUnitName());
        assertEquals("80 %", multi.getPoints().get(1).getPercent().display());
        // log 序列赢过点表：读数 5.0/402.5（若错取点表会是 99.0/999.0）
        assertEquals(new BigDecimal("0.00"), multi.getPoints().get(0).getStandardConcentration().getValue());
        assertEquals(new BigDecimal("400.00"), multi.getPoints().get(1).getStandardConcentration().getValue());
        assertEquals(Instant.parse("2026-12-23T10:00:00Z"), multi.getPoints().get(0).getReading().getMinute());
        assertEquals(new BigDecimal("5.00"), multi.getPoints().get(0).getReading().getValue().getValue());
        assertEquals(new BigDecimal("402.50"), multi.getPoints().get(1).getReading().getValue().getValue());
        // 相位状态枚举：point_0=COMPLETED、point_1 缺 phaseStatus 键如实 null
        assertEquals(SdkPhaseStatus.COMPLETED, multi.getPoints().get(0).getPhaseStatus());
        assertNull(multi.getPoints().get(1).getPhaseStatus());
        // 拟合三参：斜率 unitless 2 位（0.9951→1.00）、截距 ppb 3 位（12.3456→12.346）、r unitless 3 位
        assertEquals(new BigDecimal("1.00"), multi.getSlope().getValue());
        assertEquals("unitless", multi.getSlope().getUnitName());
        assertEquals(new BigDecimal("12.346"), multi.getIntercept().getValue());
        assertEquals("AirVolumeUnit.PPB", multi.getIntercept().getUnit());
        assertEquals(new BigDecimal("1.000"), multi.getCorrelation().getValue());
    }

    /** 无 log 序列（存量 legacy 行）→ 点表按位兜底（子表是列的派生序列面）。 */
    @Test
    void multiPoint_withoutLogSeries_fallsBackToPointRows() {
        QcmRecord record = coRecord();
        record.setParameter("1");
        record.setQualityControlType("2");
        List<QcmRecordPoint> points = new ArrayList<>();
        points.add(point(0, new BigDecimal("0"), new BigDecimal("5.0")));
        points.add(point(1, new BigDecimal("400"), new BigDecimal("402.5")));
        MultiPointMeasurement multi = (MultiPointMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.MULTI_CHECK, points, executionLog(""), snapshot(), null);
        assertEquals(new BigDecimal("5.00"), multi.getPoints().get(0).getReading().getValue().getValue());
        assertEquals(new BigDecimal("402.50"), multi.getPoints().get(1).getReading().getValue().getValue());
        assertNull(multi.getPoints().get(0).getReading().getMinute(), "存量无分钟如实 null");
        assertNull(multi.getPoints().get(0).getPercent(), "存量无快照 percent 如实 null");
    }

    /** 子表空（存量无行）+ log 序列在：points 由日志序列按位构造，内容不丢。 */
    @Test
    void multiPoint_emptyPointTable_builtFromLogSeries() {
        QcmRecord record = coRecord();
        record.setParameter("1");
        record.setQualityControlType("2");
        String log = executionLog(
                "\"result\": {\"stdValues\": [0, 400], \"deviceValues\": [5.0, 402.5],"
                        + " \"deviceValueMinutes\": [\"2026-12-23T10:00:00Z\", \"2026-12-23T10:05:00Z\"],"
                        + " \"stabilities\": []}}");
        MultiPointMeasurement multi = (MultiPointMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.MULTI_CHECK, Collections.emptyList(), log, snapshot(), null);
        assertEquals(2, multi.getPoints().size());
        assertEquals(new BigDecimal("0.00"), multi.getPoints().get(0).getStandardConcentration().getValue());
        assertEquals(new BigDecimal("400.00"), multi.getPoints().get(1).getStandardConcentration().getValue());
        assertEquals(new BigDecimal("5.00"), multi.getPoints().get(0).getReading().getValue().getValue());
        assertEquals(Instant.parse("2026-12-23T10:00:00Z"), multi.getPoints().get(0).getReading().getMinute());
        // log 序列在而快照缺 → percent 如实 null
        assertNull(multi.getPoints().get(0).getPercent());
    }

    /** 相位状态词汇外值（数据破坏）→ IAE 带原值。 */
    @Test
    void multiPoint_unknownPhaseStatusThrows() {
        QcmRecord record = coRecord();
        record.setParameter("1");
        record.setQualityControlType("2");
        String log = executionLog(
                "\"qcPhaseTimelines\": [{\"phaseCode\": \"point_0\", \"phaseStatus\": \"DONE\"}],"
                        + " \"result\": {}}");
        List<QcmRecordPoint> points = new ArrayList<>();
        points.add(point(0, new BigDecimal("0"), new BigDecimal("5.0")));
        try {
            MeasurementAssembler.assemble(record, SdkQcType.MULTI_CHECK, points, log, snapshot(), null);
            throw new AssertionError("期望 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("DONE"));
        }
    }

    // ===== 精密度：轮分组边界 + 逐次读数带分钟（composer 已落逐次分钟）+ 逐轮标气浓度（判定键 deviceStdGas）=====

    @Test
    void precision_roundsCarryMinutesAndStdGas() {
        QcmRecord record = coRecord();
        record.setParameter("1");
        record.setQualityControlType("3");
        String log = executionLog(
                "\"result\": {\"mean\": 400.0, \"standardDeviation\": 1.5, \"precision\": 0.375,"
                        + " \"checkRsd20Max\": 5.0, \"deviceStdGas\": 400.0,"
                        + " \"deviceValues\": [400.0, 401.0],"
                        + " \"deviceValueMinutes\": [\"2026-12-23T10:00:00Z\", \"2026-12-23T10:05:00Z\"],"
                        + " \"stabilities\": [{\"outcome\": \"STABLE\", \"evaluations\": []},"
                        + " {\"outcome\": \"STABLE\", \"evaluations\": []}]}}");
        List<QcmRecordPoint> points = new ArrayList<>();
        points.add(point(0, null, new BigDecimal("400.0")));
        points.add(point(1, null, new BigDecimal("401.0")));
        Map<String, Object> snapshot = snapshot();
        snapshot.put("durationOverrides", Collections.singletonMap("precisionRounds", 2));
        PrecisionMeasurement precision = (PrecisionMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.PRECISION_CHECK, points, log, snapshot, null);

        assertEquals(2, precision.getRounds().size());
        // 轮气种角色：现行 composer 每轮落标气读数 → STANDARD_GAS
        assertEquals(SdkGasKind.STANDARD_GAS, precision.getRounds().get(0).getGasKind());
        // 逐轮标气浓度（判定键 deviceStdGas）：400 ppb → 400.00
        assertEquals(new BigDecimal("400.00"), precision.getRounds().get(0).getStandardConcentration().getValue());
        // 逐次读数带分钟（composer 已落逐次分钟）：400.0 → 400.00 @10:00；401.0 → 401.00 @10:05
        SdkTimedQuantity round0Reading = precision.getRounds().get(0).getReadings().get(0);
        assertEquals(Instant.parse("2026-12-23T10:00:00Z"), round0Reading.getMinute());
        assertEquals(new BigDecimal("400.00"), round0Reading.getValue().getValue());
        assertEquals(Instant.parse("2026-12-23T10:05:00Z"),
                precision.getRounds().get(1).getReadings().get(0).getMinute());
        // 轮均值=该条读数（composer 每轮恰一次取值）
        assertEquals(new BigDecimal("400.00"), precision.getRounds().get(0).getMean().getValue());
        // 全量统计：均值 ppb 2 位、RSD % 1 位（0.375 HALF_EVEN → 0.4）、限 5.0 % 单边上界
        assertEquals(new BigDecimal("400.00"), precision.getMean().getValue());
        assertEquals(new BigDecimal("0.4"), precision.getRsd().getValue());
        assertEquals("%", precision.getRsd().getUnitName());
        assertEquals(SdkLimitKind.UPPER_ONLY, precision.getPassLimit().getKind());
        assertEquals(new BigDecimal("5.0"), precision.getPassLimit().getValue().getValue());
    }

    @Test
    void precision_roundsUndeterminable_flatReadingsFallback() {
        QcmRecord record = coRecord();
        record.setParameter("1");
        record.setQualityControlType("3");
        String log = executionLog(
                "\"result\": {\"mean\": 400.0, \"stabilities\": [{\"outcome\": \"STABLE\", \"evaluations\": []}]}}");
        List<QcmRecordPoint> points = new ArrayList<>();
        points.add(point(0, null, new BigDecimal("400.0")));
        points.add(point(1, null, new BigDecimal("401.0")));
        // 快照带轮数 3 但读数只有 2 条（轮数与读数条数不符即分不了组）——
        // 不猜：rounds 如实 null、全量读数平铺 readings（内容不丢），两字段互斥
        Map<String, Object> snapshot = snapshot();
        snapshot.put("durationOverrides", Collections.singletonMap("precisionRounds", 3));
        PrecisionMeasurement mismatched = (PrecisionMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.PRECISION_CHECK, points, log, snapshot, null);
        assertNull(mismatched.getRounds());
        assertEquals(2, mismatched.getReadings().size());
        assertEquals(new BigDecimal("400.00"), mismatched.getReadings().get(0).getValue().getValue());
        assertEquals(new BigDecimal("401.00"), mismatched.getReadings().get(1).getValue().getValue());

        // 轮数可定 → 数据只在 rounds 一处，readings 为 null（互斥）
        List<QcmRecordPoint> single = new ArrayList<>();
        single.add(point(0, null, new BigDecimal("400.0")));
        PrecisionMeasurement legacy = (PrecisionMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.PRECISION_CHECK, single, log, snapshot(), null);
        assertEquals(1, legacy.getRounds().size());
        assertNull(legacy.getReadings(), "rounds 非空时 readings 必为 null（互斥）");
        assertEquals(1, legacy.getRounds().get(0).getReadings().size());
        assertEquals(new BigDecimal("400.00"), legacy.getRounds().get(0).getMean().getValue());

        // 全无数据（无 log 无点表）→ rounds null、readings 空列表（形态仍互斥，不冒充 null 缺键）
        PrecisionMeasurement bare = (PrecisionMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.PRECISION_CHECK, Collections.emptyList(), executionLog(""), snapshot(), null);
        assertNull(bare.getRounds());
        assertTrue(bare.getReadings().isEmpty());
    }

    // ===== 系数：before/after 成组 + 原值 modified（按原值防修约假相等）+ 通道/原因枚举 =====

    @Test
    void coefficients_groupedCurvePairs_modifiedByRawValue() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        String log = executionLog("\"result\": {\"deviceValue\": 1.0}");
        // 斜率前后 1.00001→1.00002：修约后同为 1.00（修约假相等），原值不等 → modified=true（按原值防修约假相等）
        List<SdkDeviceCoefficient> coeffs = Arrays.asList(
                SdkDeviceCoefficient.builder()
                        .channel("CO").slopeBefore(1.00001f).interceptBefore(250.0f)
                        .slopeAfter(1.00002f).interceptAfter(300.0f)
                        .build(),
                SdkDeviceCoefficient.builder()
                        .channel("NOX").slopeBefore(0.9f).interceptBefore(10.0f)
                        .reason("missing")
                        .build(),
                SdkDeviceCoefficient.builder()
                        .channel("SO2").slopeBefore(0.99f).interceptBefore(1.0f)
                        .slopeAfter(0.99f).interceptAfter(1.0f)
                        .build());
        ZeroCheckMeasurement zero = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), log, snapshot(), coeffs);

        assertEquals(3, zero.getCoefficients().size());
        SdkCoefficient co = zero.getCoefficients().get(0);
        assertEquals(SdkGasChannel.CO, co.getChannel());
        // 修约假相等防：原值不等 → modified=true（若按修约量判会得 false）
        assertTrue(co.isModified());
        assertEquals(new BigDecimal("1.00"), co.getBefore().getSlope().getValue());
        // CO 通道截距=设备原值只修约（分析仪原生 ppm 口径）：300 → 300.000 ppm 3 位
        assertEquals(new BigDecimal("300.000"), co.getAfter().getIntercept().getValue());
        assertEquals("ppm", co.getAfter().getIntercept().getUnitName());
        assertEquals(new BigDecimal("250.000"), co.getBefore().getIntercept().getValue());
        // NOX 通道：独立分析仪通道，量化归 NO 气种规则 → 截距 ppb 3 位
        SdkCoefficient nox = zero.getCoefficients().get(1);
        assertEquals(SdkGasChannel.NOX, nox.getChannel());
        assertEquals("ppb", nox.getBefore().getIntercept().getUnitName());
        // 未回填校准后（未触发校准语义）→ modified=false 不伪造「已修改」；不可读原因枚举化
        assertFalse(nox.isModified());
        assertEquals(SdkUnreadableReason.MISSING, nox.getUnreadableReason());
        assertNull(nox.getAfter().getSlope());
        // 前后原值逐对相等 → modified=false
        assertFalse(zero.getCoefficients().get(2).isModified());
        assertNull(zero.getCoefficients().get(2).getUnreadableReason());
    }

    /** 只检查记录（码 8/9）校准后系数缺失属「未发生校准」：装配面推导 after:=before、modified=false，
     * display 与 5.2.0 记录详情「值（未修改）」同值；校准类记录（码 0/1）after 真缺（不可读）不推导。 */
    @Test
    void coefficients_checkOnlyDerivesAfterFromBefore_calibrationStaysNull() {
        // 只检查记录（码 8）：快照只有校准前值
        QcmRecord checkOnly = coRecord();
        checkOnly.setQualityControlType("8");
        String log = executionLog("\"result\": {\"deviceValue\": 1.0}");
        List<SdkDeviceCoefficient> snapshot = Collections.singletonList(
                SdkDeviceCoefficient.builder()
                        .channel("SO2").slopeBefore(1.023f).interceptBefore(0.4f)
                        .slopeAfter(null).interceptAfter(null)
                        .build());
        ZeroCheckMeasurement derived = (ZeroCheckMeasurement) MeasurementAssembler.assemble(checkOnly,
                SdkQcType.ZERO_CHECK_ONLY, Collections.emptyList(), log, snapshot(), snapshot);
        SdkCoefficient co = derived.getCoefficients().get(0);
        // after := before（经同一工厂修约：1.023 → 1.02 unitless、0.4 → 0.400 ppb）
        assertEquals(new BigDecimal("1.02"), co.getAfter().getSlope().getValue());
        assertEquals(new BigDecimal("0.400"), co.getAfter().getIntercept().getValue());
        assertEquals(co.getBefore().getSlope(), co.getAfter().getSlope());
        assertEquals(co.getBefore().getIntercept(), co.getAfter().getIntercept());
        // modified=false → 报告/详情渲染「数值（未修改）」；数值文本与 5.2.0 详情同值
        assertFalse(co.isModified());
        assertEquals("1.02 unitless", co.getAfter().getSlope().display());

        // 校准类记录（码 0）：after 真缺=快照缺失/不可读，如实 null 不推导
        QcmRecord calib = coRecord();
        calib.setQualityControlType("0");
        ZeroCheckMeasurement notDerived = (ZeroCheckMeasurement) MeasurementAssembler.assemble(calib,
                SdkQcType.ZERO_CHECK, Collections.emptyList(), log, snapshot(), snapshot);
        SdkCoefficient raw = notDerived.getCoefficients().get(0);
        assertNull(raw.getAfter().getSlope());
        assertNull(raw.getAfter().getIntercept());
        assertFalse(raw.isModified());
    }

    /** 两面漂移锁：同一快照，装配面 typed 推导与记录详情列读出面 map 推导（DeviceCoefficientDisplaySupport）
     *  逐键同值（列读出值按详情位数修约后比较）——只检查族推导规则两形态不许漂移。 */
    @Test
    void coefficients_checkOnlyDerivation_matchesColumnReadoutFace() {
        QcmRecord record = coRecord();
        record.setQualityControlType("8");
        record.setDeviceCoeffs("[{\"channel\":\"SO2\",\"slopeBefore\":1.023,\"interceptBefore\":0.4,"
                + "\"slopeAfter\":null,\"interceptAfter\":null,\"reason\":null}]");
        String log = executionLog("\"result\": {\"deviceValue\": 1.0}");
        ZeroCheckMeasurement m = (ZeroCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.ZERO_CHECK_ONLY, Collections.emptyList(), log, snapshot(),
                MeasurementAssembler.parseDeviceCoefficients(record.getDeviceCoeffs(), record.getId()));

        List<Map<String, Object>> mapFace = DeviceCoefficientDisplaySupport.forDisplay(record);
        assertEquals(1, mapFace.size());
        // 列读出值按详情位数修约（斜率 2 位）后与装配面同值（JSON 解析数值为 Integer/Double 形态）
        Number mapSlopeRaw = (Number) mapFace.get(0).get("slopeAfter");
        BigDecimal mapSlopeAfter = new BigDecimal(String.valueOf(mapSlopeRaw)).setScale(2, RoundingMode.HALF_EVEN);
        assertEquals(m.getCoefficients().get(0).getAfter().getSlope().getValue(), mapSlopeAfter);
        Number mapInterceptRaw = (Number) mapFace.get(0).get("interceptAfter");
        BigDecimal mapInterceptAfter = new BigDecimal(String.valueOf(mapInterceptRaw)).setScale(3, RoundingMode.HALF_EVEN);
        assertEquals(m.getCoefficients().get(0).getAfter().getIntercept().getValue(), mapInterceptAfter);
    }

    /** 系数通道/不可读原因词汇外值（数据破坏）→ IAE 带原值。 */
    @Test
    void coefficients_unknownChannelOrReasonThrows() {
        QcmRecord record = coRecord();
        record.setQualityControlType("0");
        String log = executionLog("\"result\": {\"deviceValue\": 1.0}");
        List<SdkDeviceCoefficient> badChannel = Collections.singletonList(
                SdkDeviceCoefficient.builder().channel("PM10").build());
        try {
            MeasurementAssembler.assemble(record, SdkQcType.ZERO_CHECK,
                    Collections.emptyList(), log, snapshot(), badChannel);
            throw new AssertionError("期望 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("PM10"));
        }
        List<SdkDeviceCoefficient> badReason = Collections.singletonList(
                SdkDeviceCoefficient.builder().channel("CO").reason("broken").build());
        try {
            MeasurementAssembler.assemble(record, SdkQcType.ZERO_CHECK,
                    Collections.emptyList(), log, snapshot(), badReason);
            throw new AssertionError("期望 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("broken"));
        }
    }

    // ===== 人工核查：列兜底（人工录入无日志）/ log 全条目 checks / 设定浓度分列 =====

    /** 人工录入路径（add/edit 直写列、无 execution_log）：列兜底为单条目 checks，时刻未知如实 null。 */
    @Test
    void auditSpan_manualEntry_columnFallbackAsSingleCheck() {
        QcmRecord record = coRecord();
        record.setQualityControlType("6");
        record.setStandardValue(new BigDecimal("40000.0"));
        record.setMonitoringData(new BigDecimal("45000.0"));
        record.setZeroResponsePpb(new BigDecimal("12.5"));
        record.setCalculatedValue(new BigDecimal("2.5"));
        record.setCheckPassLimit(new BigDecimal("5.0"));
        AuditSpanMeasurement audit = (AuditSpanMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.AUDIT_SPAN_CHECK, Collections.emptyList(), executionLog(""), snapshot(), null);
        // 剥壳同源：旧 deviceValue=落库 ppb 45000.0；measurement=of(CO, 45000, PPB)=45.000 ppm
        assertEquals(new BigDecimal("45000.0"), record.getMonitoringData());
        assertEquals(1, audit.getChecks().size());
        assertNull(audit.getChecks().get(0).getReading().getMinute(), "人工录入无时刻如实 null");
        assertEquals(new BigDecimal("45.000"), audit.getChecks().get(0).getReading().getValue().getValue());
        assertEquals(new BigDecimal("40.000"), audit.getStandardConcentration().getValue());
        assertEquals(new BigDecimal("0.012"), audit.getZeroDrift().getValue()); // 12.5 ppb → 0.0125 平局五成双 → 0.012
        assertEquals(new BigDecimal("2.5"), audit.getSpanDrift().getValue());   // 列值 % 1 位 HALF_EVEN 同值
        assertEquals("%", audit.getSpanDrift().getUnitName());
        // 核查通过限单边上界（百分比族）
        assertEquals(SdkLimitKind.UPPER_ONLY, audit.getPassLimit().getKind());
        assertEquals(new BigDecimal("5.0"), audit.getPassLimit().getValue().getValue());
        // 人工录入无任务参数 → 设定浓度 null
        assertNull(audit.getSettingConcentration());
    }

    /** composer 核查链（有 log）：result 全条目 checks（result 列表全条目）+ 任务设定浓度分列（G4）。 */
    @Test
    void auditSpan_composerChain_logChecksAllEntriesAndSettingConcentration() {
        QcmRecord record = coRecord();
        record.setMonitoringData(null);
        record.setQualityControlType("6");
        String log = executionLog(
                "\"params\": {\"genGasConc\": 4.0, \"concentrationPpb\": 4000.0},"
                        + " \"result\": [{\"checkData\": 4500.0, \"checkTime\": \"2026-12-23 09:00:00\"},"
                        + " {\"checkData\": 4600.0, \"checkTime\": \"2026-12-23 09:05:00\"}]}");
        AuditSpanMeasurement audit = (AuditSpanMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.AUDIT_SPAN_CHECK, Collections.emptyList(), log, snapshot(), null);
        // 逐次核查项全量（此前只取首条）
        assertEquals(2, audit.getChecks().size());
        // checkTime=composer UTC 墙钟串 → UTC 时刻（并槽在 reading.minute，同一事实只有读数一个槽）
        assertEquals(Instant.parse("2026-12-23T09:00:00Z"), audit.getChecks().get(0).getReading().getMinute());
        assertEquals(Instant.parse("2026-12-23T09:05:00Z"), audit.getChecks().get(1).getReading().getMinute());
        // 标气 4000 ppb → 4.000 ppm；读数 4500/4600 → 4.500/4.600 ppm
        assertEquals(new BigDecimal("4.000"), audit.getStandardConcentration().getValue());
        assertEquals(new BigDecimal("4.500"), audit.getChecks().get(0).getReading().getValue().getValue());
        assertEquals(new BigDecimal("4.600"), audit.getChecks().get(1).getReading().getValue().getValue());
        // 任务设定浓度（与标气浓度分列）：genGasConc 4.0 ppm 设定值 → 4.000 ppm（CO 目标=PPM 只修约）
        assertEquals(new BigDecimal("4.000"), audit.getSettingConcentration().getValue());
        // composer 核查链不产漂移/判定限（列 null、log 无键）→ 恒 null
        assertNull(audit.getZeroDrift());
        assertNull(audit.getSpanDrift());
        assertNull(audit.getPassLimit());
    }

    @Test
    void auditSpan_bothSourcesEmptyYieldsNullsWithoutThrowing() {
        QcmRecord record = coRecord();
        record.setMonitoringData(null);
        record.setQualityControlType("6");
        AuditSpanMeasurement audit = (AuditSpanMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.AUDIT_SPAN_CHECK, Collections.emptyList(), executionLog(""), snapshot(), null);
        assertNull(audit.getZeroDrift());
        assertNull(audit.getStandardConcentration());
        assertNull(audit.getChecks());
        assertNull(audit.getSpanDrift());
        assertNull(audit.getPassLimit());
    }

    /** 核查时刻非法串（数据破坏）→ IAE 带原值。 */
    @Test
    void auditSpan_illegalCheckTimeThrows() {
        QcmRecord record = coRecord();
        record.setMonitoringData(null);
        record.setQualityControlType("6");
        String log = executionLog(
                "\"params\": {}, \"result\": [{\"checkData\": 4500.0, \"checkTime\": \"yesterday\"}]}");
        try {
            MeasurementAssembler.assemble(record, SdkQcType.AUDIT_SPAN_CHECK,
                    Collections.emptyList(), log, snapshot(), null);
            throw new AssertionError("期望 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("yesterday"));
        }
    }

    // ===== 跨度族：配对零点组 + 漂移公式枚举 + 单边限 =====

    @Test
    void spanCheck_pairedZeroGroupFromFrozenColumns() {
        QcmRecord record = coRecord();
        record.setMonitoringData(null);
        record.setQualityControlType("1");
        record.setZeroRecordId(101L);
        record.setZeroResponseSource("PAIRED");
        record.setDriftFormula("SPAN_MINUS_ZERO");
        record.setZeroResponsePpb(new BigDecimal("12.5"));
        record.setIsPass(Boolean.TRUE);
        // 配对零点记录查询面（判定事实只在零点记录行上）
        Map<Long, QcmRecord> pairedStore = new LinkedHashMap<>();
        QcmRecord paired = new QcmRecord();
        paired.setId(101L);
        paired.setIsPass(Boolean.FALSE); // 零点不合格（报告注记「零点检查不合格」的数据源）
        pairedStore.put(101L, paired);
        String log = executionLog(
                "\"result\": {\"stdValue\": 40000.0, \"deviceValue\": 40100.0,"
                        + " \"resultValue\": 0.25, \"checkPassLimit\": 5.0, \"checkCalibLimit\": 10.0}");
        SpanCheckMeasurement span = (SpanCheckMeasurement) MeasurementAssembler.assemble(record,
                SdkQcType.SPAN_CHECK, Collections.emptyList(), log, snapshot(),
                null, pairedStore::get);

        // 配对零点组（冻结列唯一真相）
        assertEquals(Long.valueOf(101L), span.getPairedZeroRecordId());
        assertEquals(SdkZeroDriftSource.PAIRED, span.getPairedZeroSource());
        assertEquals(SdkDriftFormula.SPAN_MINUS_ZERO, span.getDriftFormula());
        assertEquals(new BigDecimal("0.012"), span.getPairedZeroDrift().getValue()); // 12.5 ppb → 0.0125 → 0.012
        assertEquals(Boolean.FALSE, span.getPairedZeroPass(), "配对零点记录的判定结论经查询面取得");
        // 判定读数带分钟（log 无分钟 → 列无 → null）
        assertEquals(new BigDecimal("40.100"), span.getReading().getValue().getValue()); // 40100 ppb → 40.100 ppm
        // 跨度漂移 0.25 % → 1 位 HALF_EVEN = 0.2（0.25 五成双 → 0.2）
        assertEquals(new BigDecimal("0.2"), span.getSpanDrift().getValue());
        // 百分比族判定限单边上界
        assertEquals(SdkLimitKind.UPPER_ONLY, span.getPassLimit().getKind());
        assertEquals(new BigDecimal("5.0"), span.getPassLimit().getValue().getValue());
        assertEquals(new BigDecimal("10.0"), span.getCalibLimit().getValue().getValue());
    }

    /** 配对查询面缺席/配对记录已删/人工录入 → pairedZeroPass 如实 null，不查不猜。 */
    @Test
    void spanCheck_pairedZeroPassNullCases() {
        QcmRecord paired = new QcmRecord();
        paired.setId(101L);
        paired.setIsPass(Boolean.TRUE);
        AtomicInteger lookups = new AtomicInteger();

        QcmRecord deletedPair = coRecord();
        deletedPair.setQualityControlType("1");
        deletedPair.setZeroRecordId(101L);
        deletedPair.setZeroResponseSource("PAIRED");
        SpanCheckMeasurement deleted = (SpanCheckMeasurement) MeasurementAssembler.assemble(deletedPair,
                SdkQcType.SPAN_CHECK, Collections.emptyList(), executionLog(""), snapshot(),
                null, id -> {
                    lookups.incrementAndGet();
                    return null; // 配对零点记录已被删
                });
        assertNull(deleted.getPairedZeroPass());
        assertEquals(1, lookups.get());

        QcmRecord manual = coRecord();
        manual.setQualityControlType("1");
        manual.setZeroRecordId(null);
        manual.setZeroResponseSource("MANUAL");
        SpanCheckMeasurement manualSpan = (SpanCheckMeasurement) MeasurementAssembler.assemble(manual,
                SdkQcType.SPAN_CHECK, Collections.emptyList(), executionLog(""), snapshot(),
                null, id -> {
                    lookups.incrementAndGet();
                    return paired;
                });
        assertNull(manualSpan.getPairedZeroPass());
        assertNull(manualSpan.getPairedZeroRecordId());
        assertEquals(SdkZeroDriftSource.MANUAL, manualSpan.getPairedZeroSource());
        assertEquals(1, lookups.get(), "人工录入不触发配对查询");

        // 无查询面（六参重载）：pairedZeroPass 如实 null
        SpanCheckMeasurement noLookup = (SpanCheckMeasurement) MeasurementAssembler.assemble(deletedPair,
                SdkQcType.SPAN_CHECK, Collections.emptyList(), executionLog(""), snapshot(), null);
        assertNull(noLookup.getPairedZeroPass());
    }

    /** 零点漂移来源/漂移公式词汇外值（数据破坏）→ IAE 带原值。 */
    @Test
    void spanCheck_unknownVocabularyThrows() {
        QcmRecord record = coRecord();
        record.setQualityControlType("1");
        record.setZeroResponseSource("MAGIC");
        try {
            MeasurementAssembler.assemble(record, SdkQcType.SPAN_CHECK,
                    Collections.emptyList(), executionLog(""), snapshot(), null);
            throw new AssertionError("期望 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("MAGIC"));
        }
        QcmRecord badFormula = coRecord();
        badFormula.setQualityControlType("1");
        badFormula.setDriftFormula("FORMULA_X");
        try {
            MeasurementAssembler.assemble(badFormula, SdkQcType.SPAN_CHECK,
                    Collections.emptyList(), executionLog(""), snapshot(), null);
            throw new AssertionError("期望 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("FORMULA_X"));
        }
    }

    // ===== 头部结构化量（standardGas/fullScaleQuantity 出层面）=====

    @Test
    void headerQuantities_standardGasAndFullScaleFromFrozenColumns() {
        QcmRecord record = coRecord();
        record.setGasSource("国家标准物质研究所");
        record.setGasNo("GBW-E-050123");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppm");
        record.setFullScale(new BigDecimal("50000"));
        SdkStandardGas gas = MeasurementAssembler.standardGasOf(record);
        assertEquals("国家标准物质研究所", gas.getSource());
        assertEquals("GBW-E-050123", gas.getNo());
        // 钢瓶档案原值原单位（不换算）：400 ppm → 400 ppm；unit=单位体系完整串
        assertEquals(new BigDecimal("400"), gas.getConcentration().getValue());
        assertEquals("ppm", gas.getConcentration().getUnitName());
        assertEquals("AirVolumeUnit.PPM", gas.getConcentration().getUnit());
        // 满量程列统一 ppb 落列 → 结构化量附 ppb 成量
        SdkQuantity fullScale = MeasurementAssembler.fullScaleQuantityOf(record);
        assertEquals(new BigDecimal("50000"), fullScale.getValue());
        assertEquals("ppb", fullScale.getUnitName());
        assertEquals("AirVolumeUnit.PPB", fullScale.getUnit());

        // 未录入（O₃ 无钢瓶）：值/单位缺 → 浓度不成量；全空整量 null
        QcmRecord empty = new QcmRecord();
        assertNull(MeasurementAssembler.standardGasOf(empty));
        QcmRecord valueOnly = new QcmRecord();
        valueOnly.setGasConcentration(new BigDecimal("400"));
        assertNull(MeasurementAssembler.standardGasOf(valueOnly).getConcentration(),
                "浓度值缺单位列不成量（不伪造单位）");
        assertNull(MeasurementAssembler.fullScaleQuantityOf(empty));
    }

    // ===== qcType 与分型不符 → IAE =====

    @Test
    void unknownGasParameterThrowsIaeWithOriginalValue() {
        QcmRecord record = coRecord();
        record.setParameter("5");
        record.setQualityControlType("0");
        String log = executionLog("\"result\": {\"deviceValue\": 1.0}");
        IllegalArgumentException ex = assertThrowsIllegalArgumentException(() ->
                MeasurementAssembler.assemble(record, SdkQcType.ZERO_CHECK,
                        Collections.emptyList(), log, snapshot(), null));
        assertTrue(ex.getMessage().contains("5"));
    }

    private static IllegalArgumentException assertThrowsIllegalArgumentException(Runnable r) {
        try {
            r.run();
        } catch (IllegalArgumentException e) {
            return e;
        }
        throw new AssertionError("期望 IllegalArgumentException");
    }

    // ===== 造数 =====

    private static QcmRecord coRecord() {
        QcmRecord record = new QcmRecord();
        record.setId(61L);
        record.setParameter("4");
        record.setExecutionStatus(2);
        record.setMonitoringData(new BigDecimal("25000.0"));
        return record;
    }

    private static QcmRecordPoint point(int seq, BigDecimal std, BigDecimal device) {
        QcmRecordPoint row = new QcmRecordPoint();
        row.setSeq(seq);
        row.setStdValue(std);
        row.setDeviceValue(device);
        return row;
    }

    private static Map<String, Object> snapshot() {
        return new LinkedHashMap<>();
    }

    /** execution_log 根形态：固定 statusMap，result 片段由调用方拼。 */
    private static String executionLog(String body) {
        if (body == null || body.trim().isEmpty()) {
            return "{}";
        }
        return "{" + body + ", \"statusMap\": {\"isPass\": true}}";
    }
}
