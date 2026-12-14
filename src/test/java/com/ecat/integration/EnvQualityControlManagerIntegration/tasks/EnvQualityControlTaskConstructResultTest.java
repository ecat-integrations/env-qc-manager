package com.ecat.integration.EnvQualityControlManagerIntegration.tasks;

import com.ecat.core.EcatCore;
import com.ecat.core.State.AttrState;
import com.ecat.core.State.AttributeBase;
import com.ecat.core.State.UnitInfo;
import com.ecat.integration.EnvCalibrationComposerIntegration.AccuracyResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.CheckResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.CheckStatus;
import com.ecat.integration.EnvCalibrationComposerIntegration.ConversionResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.DeviceCoefficient;
import com.ecat.integration.EnvCalibrationComposerIntegration.MissingDevice;
import com.ecat.integration.EnvCalibrationComposerIntegration.MultiResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.PrecisionResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.StabilityTrace;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.LogicDeviceReportSupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import com.ecat.integration.logicdevice.LogicDevice.LogicDevice;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * 校验 {@link EnvQualityControlTask#constructResult} 各质控类型分支互不串数据。
 *
 * @author coffee
 */
class EnvQualityControlTaskConstructResultTest {

    private static class ExposedTask extends EnvQualityControlTask {
        ExposedTask() {
            super();
        }

        String build(EcatCore core, Map<String, Object> params,
                     com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorResultBase result, String qcCode) {
            return constructResult(core, params, result, qcCode, -1L);
        }

        String buildWithRecordId(EcatCore core, Map<String, Object> params,
                                 com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorResultBase result,
                                 String qcCode, long recordId) {
            return constructResult(core, params, result, qcCode, recordId);
        }
    }

    @Test
    void accuracyBranch_doesNotContainEfficiency() {
        ExposedTask t = new ExposedTask();
        AccuracyResult ar = new AccuracyResult();
        ar.setSlope(1f);
        ar.setIntercept(0f);
        ar.setCorrelation(1f);
        ar.setRelativeError(0.1f);
        ar.setPass(true);
        Map<String, Object> p = new HashMap<>();
        p.put("parameter", "SO2");
        String json = t.build(null, p, ar, QualityControlTypeEnum.ACCURACY_CHECK.getCode());
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
        @SuppressWarnings("unchecked")
        Map<String, Object> res = (Map<String, Object>) root.get("result");
        assertTrue(res.containsKey("slope"));
        assertTrue(res.containsKey("relativeError"));
        assertFalse(res.containsKey("efficiency"));
    }

    @Test
    void accuracyBranch_persistsZeroPointsSkipped() {
        // 准确度允许零点梯度：零点不参与示值误差 D 求和（分母不计该点），落库记录须带上被跳过的
        // 零点数——客户手算 D 时分母才对得上，e2e 也能逐项断言（2026-12-14 客户补充缺陷的产出物面）
        ExposedTask t = new ExposedTask();
        AccuracyResult ar = new AccuracyResult();
        ar.setSlope(1f);
        ar.setIntercept(0f);
        ar.setCorrelation(1f);
        ar.setRelativeError(0.1f);
        ar.setZeroPointsSkipped(1);
        ar.setPass(true);
        String json = t.build(null, new HashMap<>(), ar, QualityControlTypeEnum.ACCURACY_CHECK.getCode());
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
        @SuppressWarnings("unchecked")
        Map<String, Object> res = (Map<String, Object>) root.get("result");
        assertEquals(1, ((Number) res.get("zeroPointsSkipped")).intValue());
    }

    @Test
    void conversionBranch_containsEfficiency_notSlope() {
        ExposedTask t = new ExposedTask();
        ConversionResult cr = new ConversionResult(true, 95f, "");
        cr.setPass(true);
        Map<String, Object> p = new HashMap<>();
        p.put("parameter", "2");
        String json = t.build(null, p, cr, QualityControlTypeEnum.CONVERSION_CHECK.getCode());
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
        @SuppressWarnings("unchecked")
        Map<String, Object> res = (Map<String, Object>) root.get("result");
        assertTrue(res.containsKey("efficiency"));
        assertFalse(res.containsKey("slope"));
    }

    /**
     * 回归锁（bugs/bug-record-20260902-161500）：多点检查的 composer 实际载荷是 MultiResult
     * （MultiPointCheckFlow L109），历史上重复条件的 CheckResult 分支抢先命中会 ClassCastException。
     */
    @Test
    void multiCheckBranch_acceptsMultiResult_noCastCrash() {
        ExposedTask t = new ExposedTask();
        MultiResult mr = new MultiResult(1.002f, 1.3f, 0.9996f);
        mr.setDeviceValues(java.util.Arrays.asList(80f, 160f, 240f));
        mr.setStdValues(java.util.Arrays.asList(80f, 160f, 240f));
        mr.setCheck_r_min(0.999f);
        mr.setCheck_a_min(0.95f);
        mr.setCheck_a_max(1.05f);
        mr.setCheck_b_scope(5f);
        mr.setPass(true);
        Map<String, Object> p = new HashMap<>();
        p.put("parameter", "SO2");
        String json = t.build(null, p, mr, QualityControlTypeEnum.MULTI_CHECK.getCode());
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
        @SuppressWarnings("unchecked")
        Map<String, Object> res = (Map<String, Object>) root.get("result");
        assertEquals(1.002f, ((Number) res.get("slope")).floatValue(), 1e-5);
        assertEquals(0.9996f, ((Number) res.get("correlation")).floatValue(), 1e-5);
        assertTrue(res.containsKey("check_r_min"));
        assertTrue(res.containsKey("deviceValues"));
        assertFalse(res.containsKey("checkPassLimit"), "多点检查不应再落单值限值字段");
    }

    /**
     * 缺监测仪降级运行（qcm 侧端到端）：NO_DATA + NaN 哨兵读数 → execution_log 指标落 null
     * （非法 JSON 数值令牌不落库）、statusMap 暴露 missingDevices 标记（备注拼装/详情据此解释）。
     */
    @Test
    void zeroCheckDegraded_nanSentinelBecomesNullAndMarkerExposed() {
        ExposedTask t = new ExposedTask();
        CheckResult cr = new CheckResult(CheckStatus.NO_DATA, Float.NaN);
        cr.setStdValue(0f);
        cr.setDeviceValue(Float.NaN);
        cr.setCheckPassLimit(2f);
        cr.setCheckCalibLimit(10f);
        cr.setPass(false);
        cr.setResultMessage("监测仪器未配置，监测数据无效");
        cr.setMissingDevices(java.util.Collections.singletonList(MissingDevice.TARGET_ANALYZER));
        Map<String, Object> p = new HashMap<>();
        p.put("parameter", "SO2");
        String json = t.build(null, p, cr, QualityControlTypeEnum.ZERO_CHECK.getCode());

        assertFalse(json.contains("NaN"), "NaN 不得以任何形态进 execution_log JSON");
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
        @SuppressWarnings("unchecked")
        Map<String, Object> res = (Map<String, Object>) root.get("result");
        assertNull(res.get("deviceValue"), "缺监测仪读数哨兵落 null");
        assertNull(res.get("resultValue"), "NaN 漂移计算值落 null");
        assertEquals(0f, ((Number) res.get("stdValue")).floatValue(), 1e-5);
        assertEquals(Boolean.FALSE, res.get("isPass"));
        @SuppressWarnings("unchecked")
        Map<String, Object> sm = (Map<String, Object>) root.get("statusMap");
        assertEquals(java.util.Collections.singletonList("TARGET_ANALYZER"), sm.get("missingDevices"));
        assertEquals("监测仪器未配置，监测数据无效", sm.get("resultMessage"));
    }

    /**
     * 一本账 2026-09-18 定案：execution_log 停写浓度键（浓度在受理时定格入 qcm_record 表列，
     * 唯一真相源）——即使钢瓶档案链此刻可读到成对值，JSON 也不再落 stdGas 两键。
     */
    @Test
    void stdGasKeys_neverWrittenEvenWhenArchiveReadable() {
        ExposedTask t = new ExposedTask();
        EcatCore core = mock(EcatCore.class);
        LogicDevice cyl = mock(LogicDevice.class);
        Map<String, AttributeBase<?>> attrs = new HashMap<>();
        AttributeBase<?> conc = mock(AttributeBase.class);
        AttrState<?> concState = mock(AttrState.class);
        doReturn(Double.valueOf(50.0)).when(concState).getValue();
        UnitInfo ppm = mock(UnitInfo.class);
        when(ppm.getName()).thenReturn("ppm");
        doReturn(ppm).when(concState).getDisplayUnit();
        doReturn(concState).when(conc).getState();
        attrs.put("gas_concentration", conc);
        when(cyl.getAttrs()).thenReturn(attrs);

        try (MockedStatic<LogicDeviceReportSupport> support = mockStatic(LogicDeviceReportSupport.class)) {
            // 钢瓶档案链可读（airstation standard_gas 槽设备在线、浓度+单位都有值）
            support.when(() -> LogicDeviceReportSupport.airstationDevice(
                            eq(core), eq("logicdevice_station.standard_gas.so2")))
                    .thenReturn(cyl);

            CheckResult cr = new CheckResult();
            cr.setResult(1.5f);
            cr.setStdValue(400f);
            cr.setDeviceValue(395f);
            cr.setCheckPassLimit(5f);
            cr.setCheckCalibLimit(10f);
            cr.setPass(true);
            Map<String, Object> p = new HashMap<>();
            p.put("parameter", "SO2");
            String json = t.buildWithRecordId(core, p, cr, QualityControlTypeEnum.ZERO_CHECK.getCode(), 7L);

            Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
            assertFalse(root.containsKey(QualityControlExecutionLogHelper.STD_GAS_CONCENTRATION_KEY),
                    "JSON 浓度键已停写：表列受理定格为唯一真相源");
            assertFalse(root.containsKey(QualityControlExecutionLogHelper.STD_GAS_CONCENTRATION_UNIT_KEY));
        }
    }

    @Test
    void zeroCheckBranch_persistsVerificationValue() {
        ExposedTask t = new ExposedTask();
        CheckResult cr = new CheckResult();
        cr.setResult(1.5f);
        cr.setStdValue(0f);
        cr.setDeviceValue(-7.5f);
        cr.setCheckPassLimit(1000f);
        cr.setCheckCalibLimit(2500f);
        cr.setVerificationValue(12.5f);
        cr.setPass(true);
        Map<String, Object> p = new HashMap<>();
        p.put("parameter", "SO2");
        String json = t.build(null, p, cr, QualityControlTypeEnum.ZERO_CHECK.getCode());
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
        @SuppressWarnings("unchecked")
        Map<String, Object> res = (Map<String, Object>) root.get("result");
        assertEquals(12.5f, ((Number) res.get("verificationValue")).floatValue(), 1e-5);
        assertFalse(root.containsKey(QualityControlExecutionLogHelper.STD_GAS_CONCENTRATION_KEY));
    }

    @Test
    void spanCheckBranch_omitsVerificationValueWhenNull() {
        ExposedTask t = new ExposedTask();
        CheckResult cr = new CheckResult();
        cr.setResult(1.1f);
        cr.setStdValue(400f);
        cr.setDeviceValue(395f);
        cr.setCheckPassLimit(5f);
        cr.setCheckCalibLimit(10f);
        cr.setPass(true);
        Map<String, Object> p = new HashMap<>();
        p.put("parameter", "SO2");
        String json = t.build(null, p, cr, QualityControlTypeEnum.SPAN_CHECK.getCode());
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
        @SuppressWarnings("unchecked")
        Map<String, Object> res = (Map<String, Object>) root.get("result");
        assertFalse(res.containsKey("verificationValue"));
        assertEquals(400f, ((Number) res.get("stdValue")).floatValue(), 1e-5);
    }

    /**
     * 只检查记录码走 CheckResult 分支：零点/跨度只检查的台账行载荷与检查及校准同构
     * （记录侧按落库码取族，多仪器两类型的行落单气零点码，故码 8/9 即覆盖全部只检查行）；
     * 多仪器自身码 "10" 不出现在记录列，与未知码同走显式失败（现状严格语义，不静默错值）。
     */
    @Test
    void constructResult_code8And9_takeCheckResultBranch_noUnsupported() {
        ExposedTask t = new ExposedTask();
        CheckResult cr = new CheckResult(CheckStatus.NEED_CALIBRATION, 0.35f);
        cr.setStdValue(0f);
        cr.setDeviceValue(0.35f);
        cr.setCheckPassLimit(5f);
        cr.setCheckCalibLimit(10f);
        for (String code : new String[]{"8", "9"}) {
            String json = t.build(null, Collections.emptyMap(), cr, code);
            Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(json);
            @SuppressWarnings("unchecked")
            Map<String, Object> res = (Map<String, Object>) root.get("result");
            assertEquals(0.35f, ((Number) res.get("resultValue")).floatValue(), 1e-5);
            assertEquals(false, res.get("isPass"));
            assertFalse(res.containsKey("verificationValue"), "只检查无复测值");
        }
        assertThrows(UnsupportedOperationException.class,
                () -> t.build(null, Collections.emptyMap(), cr, "10"));
    }

    /** execution_log JSON → result 指标 Map（报告与冻结读到的同一视图）。 */
    private static Map<String, Object> resultOf(String executionLogJson) {
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(executionLogJson);
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) root.get("result");
        return result;
    }

    /** DeviceCoefficient 无全参构造（composer 5.0.0 @Getter @Setter 六字段），夹具逐字段装配。 */
    private static DeviceCoefficient coeff(String channel, Float slopeBefore, Float interceptBefore,
                                           Float slopeAfter, Float interceptAfter, String reason) {
        DeviceCoefficient c = new DeviceCoefficient();
        c.setChannel(channel);
        c.setSlopeBefore(slopeBefore);
        c.setInterceptBefore(interceptBefore);
        c.setSlopeAfter(slopeAfter);
        c.setInterceptAfter(interceptAfter);
        c.setReason(reason);
        return c;
    }

    @Test
    void constructResult_spanFamily_writesDriftFormulaZeroResponseAndCoefficients() {
        ExposedTask t = new ExposedTask();
        CheckResult cr = new CheckResult(CheckStatus.PASS, -0.39625f);
        cr.setStdValue(400f);
        cr.setDeviceValue(398.765f);
        cr.setCheckPassLimit(5f);
        cr.setCheckCalibLimit(10f);
        cr.setZeroResponsePpb(0.35f);
        cr.setDriftFormula(CheckResult.DRIFT_FORMULA_SPAN_MINUS_ZERO);
        cr.setDeviceCoefficients(Collections.singletonList(coeff("SO2", 1.023f, 0.4f, 1.031f, 0.2f, null)));
        Map<String, Object> result = resultOf(t.build(null, Collections.emptyMap(), cr,
                QualityControlTypeEnum.SPAN_CHECK.getCode()));
        assertEquals("SPAN_MINUS_ZERO", result.get("driftFormula"));
        assertEquals(0.35f, ((Number) result.get("zeroResponsePpb")).floatValue(), 1e-6);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> coeffs = (List<Map<String, Object>>) result.get("deviceCoefficients");
        Map<String, Object> c = coeffs.get(0);
        assertEquals("SO2", c.get("channel"));
        assertEquals(1.023f, ((Number) c.get("slopeBefore")).floatValue(), 1e-6);
        assertEquals(1.031f, ((Number) c.get("slopeAfter")).floatValue(), 1e-6);
        assertEquals(0.2f, ((Number) c.get("interceptAfter")).floatValue(), 1e-6);
        assertEquals(0.4f, ((Number) c.get("interceptBefore")).floatValue(), 1e-6);
        assertNull(c.get("reason"));
    }

    /**
     * 校准没发生就没有校准后：只检查（不触发校准）行的系数校准后两字段如实 null，
     * 不拿校准前值冒充；公式/零点响应未产生判定事实不落键；系数空列表与缺省同义不落键。
     */
    @Test
    void constructResult_checkOnlyPass_noAfterValuesAreInvented_andEmptyCoefficientsGiveNoKey() {
        ExposedTask t = new ExposedTask();
        CheckResult cr = new CheckResult(CheckStatus.NEED_CALIBRATION, 0.35f);
        cr.setStdValue(0f);
        cr.setDeviceValue(0.35f);
        cr.setCheckPassLimit(5f);
        cr.setCheckCalibLimit(10f);
        cr.setDeviceCoefficients(Collections.singletonList(coeff("SO2", 1.023f, 0.4f, null, null, null)));
        Map<String, Object> result = resultOf(t.build(null, Collections.emptyMap(), cr,
                QualityControlTypeEnum.ZERO_CHECK_ONLY.getCode()));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> coeffs = (List<Map<String, Object>>) result.get("deviceCoefficients");
        Map<String, Object> c = coeffs.get(0);
        assertNull(c.get("slopeAfter"));
        assertNull(c.get("interceptAfter"));
        assertFalse(result.containsKey("driftFormula"));
        assertFalse(result.containsKey("zeroResponsePpb"));
        cr.setDeviceCoefficients(Collections.emptyList());
        assertFalse(resultOf(t.build(null, Collections.emptyMap(), cr,
                QualityControlTypeEnum.ZERO_CHECK_ONLY.getCode())).containsKey("deviceCoefficients"));
    }

    /**
     * 判定读数改分钟均值后的留痕（AC3-05）：单点分支把取值分钟（ISO-8601 串）与稳定度轨迹
     * （StabilityTraceLog 产物）落进 result；未触发校准无复测分钟，不落 null 占位键。
     */
    @Test
    void constructResult_writesDeviceValueMinuteAndStabilityTrace() {
        ExposedTask t = new ExposedTask();
        CheckResult cr = new CheckResult(CheckStatus.PASS, 0.35f);
        cr.setStdValue(0f);
        cr.setDeviceValue(0.35f);
        cr.setCheckPassLimit(5f);
        cr.setCheckCalibLimit(10f);
        cr.setDeviceValueMinute(Instant.parse("2026-12-07T00:05:00Z"));
        cr.setDeviceStability(trace(StabilityTrace.Outcome.TIMEOUT, 1280, 22));
        Map<String, Object> result = resultOf(t.build(null, Collections.emptyMap(), cr,
                QualityControlTypeEnum.ZERO_CHECK.getCode()));
        assertEquals("2026-12-07T00:05:00Z", result.get("deviceValueMinute"));
        @SuppressWarnings("unchecked")
        Map<String, Object> stability = (Map<String, Object>) result.get("deviceStability");
        assertEquals("TIMEOUT", stability.get("outcome"));
        // JSON 往返后整数按 Jackson 缺省回落 Integer，数值语义按 Number 断言
        assertEquals(1280L, ((Number) stability.get("elapsedSeconds")).longValue());
        assertFalse(result.containsKey("verificationMinute"), "未触发校准无复测分钟，不落 null 占位");
    }

    /**
     * 列分支的分钟与轨迹逐类型落键：多点/精密度/准确度各一组（deviceValueMinutes ISO 串列表
     * 与 stabilities 轨迹列表，与 deviceValues 按下标对齐）；转换率四组分钟与四组轨迹各一条。
     */
    @Test
    void constructResult_multiValueBranches_writeAlignedMinuteLists() {
        ExposedTask t = new ExposedTask();
        List<Instant> threeMinutes = Arrays.asList(Instant.parse("2026-12-07T00:05:00Z"),
                Instant.parse("2026-12-07T00:15:00Z"), Instant.parse("2026-12-07T00:25:00Z"));
        List<StabilityTrace> threeTraces = Arrays.asList(
                trace(StabilityTrace.Outcome.STABLE, 300, 1),
                trace(StabilityTrace.Outcome.TIMEOUT, 1280, 22),
                trace(StabilityTrace.Outcome.STABLE, 360, 2));

        MultiResult mr = new MultiResult();
        mr.setDeviceValues(Arrays.asList(80.1f, 160.2f, 240f));
        mr.setDeviceValueMinutes(threeMinutes);
        mr.setStabilities(threeTraces);
        Map<String, Object> multi = resultOf(t.build(null, Collections.emptyMap(), mr,
                QualityControlTypeEnum.MULTI_CHECK.getCode()));
        assertEquals(Arrays.asList("2026-12-07T00:05:00Z", "2026-12-07T00:15:00Z", "2026-12-07T00:25:00Z"),
                multi.get("deviceValueMinutes"));
        assertEquals(3, ((List<?>) multi.get("stabilities")).size());

        PrecisionResult pr = new PrecisionResult();
        pr.setDeviceValues(Arrays.asList(80.1f, 160.2f));
        pr.setDeviceValueMinutes(threeMinutes.subList(0, 2));
        pr.setStabilities(threeTraces.subList(0, 2));
        Map<String, Object> precision = resultOf(t.build(null, Collections.emptyMap(), pr,
                QualityControlTypeEnum.PRECISION_CHECK.getCode()));
        assertEquals(Arrays.asList("2026-12-07T00:05:00Z", "2026-12-07T00:15:00Z"),
                precision.get("deviceValueMinutes"));
        assertEquals(2, ((List<?>) precision.get("stabilities")).size());

        AccuracyResult ar = new AccuracyResult();
        ar.setDeviceValues(Arrays.asList(80.1f, 160.2f, 240f));
        ar.setDeviceValueMinutes(threeMinutes);
        ar.setStabilities(threeTraces);
        Map<String, Object> accuracy = resultOf(t.build(null, Collections.emptyMap(), ar,
                QualityControlTypeEnum.ACCURACY_CHECK.getCode()));
        assertEquals(Arrays.asList("2026-12-07T00:05:00Z", "2026-12-07T00:15:00Z", "2026-12-07T00:25:00Z"),
                accuracy.get("deviceValueMinutes"));
        assertEquals(3, ((List<?>) accuracy.get("stabilities")).size());

        ConversionResult vr = new ConversionResult(true, 95f, "");
        vr.setOrigNoDatas(Arrays.asList(400f, 410f));
        vr.setOrigNoxDatas(Arrays.asList(40f, 41f));
        vr.setRemNoDatas(Arrays.asList(20f, 21f));
        vr.setRemNoxDatas(Arrays.asList(2f, 2.1f));
        vr.setOrigNoMinutes(threeMinutes.subList(0, 2));
        vr.setOrigNoxMinutes(threeMinutes.subList(0, 2));
        vr.setRemNoMinutes(threeMinutes.subList(0, 2));
        vr.setRemNoxMinutes(threeMinutes.subList(0, 2));
        vr.setOrigNoStabilities(threeTraces.subList(0, 2));
        vr.setOrigNoxStabilities(threeTraces.subList(0, 2));
        vr.setRemNoStabilities(threeTraces.subList(0, 2));
        vr.setRemNoxStabilities(threeTraces.subList(0, 2));
        Map<String, Object> conversion = resultOf(t.build(null, Collections.emptyMap(), vr,
                QualityControlTypeEnum.CONVERSION_CHECK.getCode()));
        assertEquals(Arrays.asList("2026-12-07T00:05:00Z", "2026-12-07T00:15:00Z"),
                conversion.get("origNoMinutes"));
        assertEquals(Arrays.asList("2026-12-07T00:05:00Z", "2026-12-07T00:15:00Z"),
                conversion.get("origNoxMinutes"));
        assertEquals(Arrays.asList("2026-12-07T00:05:00Z", "2026-12-07T00:15:00Z"),
                conversion.get("remNoMinutes"));
        assertEquals(Arrays.asList("2026-12-07T00:05:00Z", "2026-12-07T00:15:00Z"),
                conversion.get("remNoxMinutes"));
        assertEquals(2, ((List<?>) conversion.get("origNoStabilities")).size());
        assertEquals(2, ((List<?>) conversion.get("origNoxStabilities")).size());
        assertEquals(2, ((List<?>) conversion.get("remNoStabilities")).size());
        assertEquals(2, ((List<?>) conversion.get("remNoxStabilities")).size());
    }

    /**
     * 轨迹夹具：outcome/耗时秒/评估条数按用例需要生成，评估内容本身对日志键断言无关。
     */
    private static StabilityTrace trace(StabilityTrace.Outcome outcome, long elapsedSeconds, int evaluations) {
        List<StabilityTrace.Evaluation> evals = new ArrayList<>(evaluations);
        for (int i = 0; i < evaluations; i++) {
            evals.add(new StabilityTrace.Evaluation(
                    Instant.parse("2026-12-07T00:05:00Z").plusSeconds(60L * i),
                    Collections.singletonList(398f), 0.05f,
                    outcome == StabilityTrace.Outcome.STABLE, "NORMAL", true));
        }
        return new StabilityTrace(outcome, Duration.ofSeconds(elapsedSeconds), evals, evaluations);
    }
}
