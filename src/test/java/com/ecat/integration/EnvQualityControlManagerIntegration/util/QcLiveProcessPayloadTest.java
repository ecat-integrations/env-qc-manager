package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.integration.EnvAirDeviceManagerIntegration.EnvAirDeviceManagerIntegration;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.AdmParamKind;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.AirDeviceDataSdk;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.SdkParamKey;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.SdkParamMeta;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.SdkSampleRow;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 过程展示解析载荷用例（数据源全量改走 ADM SDK，方案二 v2）：SDK 消费链 + 响应契约关键风险点——
 * 多通道 series（NOx 三通道 isMain 判定）/ 仅执行中生成曲线 / CO↔其余目标单位 full key 构造 /
 * 单位全 key→短名转换 / ADM 未加载与目录零参数的 reason 通道 / markLine 单位换算。
 * 严格模式：SDK 拿不到必须 reason 显式说明，不静默兜底。
 *
 * @author coffee
 */
class QcLiveProcessPayloadTest {

    private static final String ADM_COORDINATE = "com.ecat:integration-env-air-device-manager";

    /** 执行中 NOx 记录全链：目录 → queryLatest 快照 + queryRawSeries 多通道曲线 + markLine 一次读齐。 */
    @Test
    @SuppressWarnings("unchecked")
    void runningNoxRecord_multiChannelSeriesAndAttrs() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        // NOx 仪目录：no/no2/nox 三 MONITOR 通道 + sample_flow 状态参数（ADM 域权威分类）
        when(sdk.listStatParams()).thenReturn(Arrays.asList(
                meta("logicdevice.nox", "no", "一氧化氮浓度", AdmParamKind.MONITOR),
                meta("logicdevice.nox", "no2", "二氧化氮浓度", AdmParamKind.MONITOR),
                meta("logicdevice.nox", "nox", "氮氧化物浓度", AdmParamKind.MONITOR),
                meta("logicdevice.nox", "sample_flow", "采样流量", AdmParamKind.STATUS)));
        // 最新行：no/nox 有值；no2 缺席（无行=如实 null 值行）；sample_flow 是 L/min 全 key
        when(sdk.queryLatest(anyList(), eq("AirVolumeUnit.PPB"))).thenReturn(Arrays.asList(
                sample("no", Instant.ofEpochMilli(1_700_000_000_000L), 15.5, "AirVolumeUnit.PPB",
                        Collections.singletonList("NORMAL")),
                sample("nox", Instant.ofEpochMilli(1_700_000_000_000L), 21.0, "AirVolumeUnit.PPB",
                        Collections.singletonList("NORMAL")),
                sample("sample_flow", Instant.ofEpochMilli(1_700_000_000_000L), 0.65,
                        "LiterFlowUnit.L_PER_MINUTE", Collections.singletonList("NORMAL"))));
        // 秒级序列：三 MONITOR 通道各 2 点（升序）；STATUS 参数不得进曲线
        when(sdk.queryRawSeries(anyList(), any(Instant.class), any(Instant.class), eq("AirVolumeUnit.PPB")))
                .thenReturn(Arrays.asList(
                        sample("no", Instant.ofEpochMilli(1_700_000_000_000L), 14.9, "AirVolumeUnit.PPB", null),
                        sample("no", Instant.ofEpochMilli(1_700_000_100_000L), 15.5, "AirVolumeUnit.PPB", null),
                        sample("no2", Instant.ofEpochMilli(1_700_000_000_000L), 2.1, "AirVolumeUnit.PPB", null),
                        sample("nox", Instant.ofEpochMilli(1_700_000_100_000L), 21.0, "AirVolumeUnit.PPB", null)));

        Instant taskStart = Instant.now().minus(Duration.ofMinutes(10));
        QcmRecord record = baseRecord("2", "1"); // NO2 质控落在 NOx 分析仪
        record.setStartTime(taskStart);
        record.setStandardValue(new BigDecimal("400.0"));
        EcatCore core = coreWithSdk(sdk);

        Map<String, Object> payload = QcLiveProcessPayload.build(core, record);

        assertEquals(1, payload.get("executionStatus"));
        Map<String, Object> analyzer = (Map<String, Object>) payload.get("analyzer");
        assertEquals("logicdevice.nox", analyzer.get("uniqueId"), "uniqueId 即 ADM 深链 indicator 词汇");
        assertNull(analyzer.get("name"), "执行中未冻结 instrument_name，如实 null（前端回退本地映射）");
        assertNull(analyzer.get("sn"));
        assertNull(payload.get("analyzerReason"));
        assertEquals("ppb", payload.get("curveUnit"));

        List<Map<String, Object>> series = (List<Map<String, Object>>) payload.get("series");
        assertEquals(3, series.size(), "MONITOR 通道全拉：no/no2/nox 三条");
        Map<String, Object> noSeries = series.stream()
                .filter(s -> "no".equals(s.get("attrId"))).findFirst().orElseThrow(AssertionError::new);
        assertTrue((Boolean) noSeries.get("isMain"), "主通道 = composer 采集键 no（NO2 质控读 NO 通道）");
        assertEquals("一氧化氮浓度", noSeries.get("name"));
        assertEquals("ppb", noSeries.get("unit"), "SDK 全 key 经 UnitInfoFactory 反解为短名");
        List<Map<String, Object>> points = (List<Map<String, Object>>) noSeries.get("points");
        assertEquals(2, points.size());
        assertEquals(Long.valueOf(1_700_000_000_000L), points.get(0).get("t"), "points.t = epochMillis");
        assertEquals(14.9, (Double) points.get(0).get("v"), 1e-9, "points.v 与 attrs.value 同型（number）");
        Map<String, Object> no2Series = series.stream()
                .filter(s -> "no2".equals(s.get("attrId"))).findFirst().orElseThrow(AssertionError::new);
        assertFalse((Boolean) no2Series.get("isMain"));
        Map<String, Object> flowSeries = null;
        for (Map<String, Object> s : series) {
            if ("sample_flow".equals(s.get("attrId"))) {
                flowSeries = s;
            }
        }
        assertNull(flowSeries, "STATUS 参数不进曲线（queryRawSeries 只喂 MONITOR）");

        Map<String, Object> window = (Map<String, Object>) payload.get("seriesWindow");
        assertEquals(taskStart.minus(Duration.ofMinutes(5)).toEpochMilli(),
                ((Number) window.get("start")).longValue(), "窗口起 = 任务开始 −5min 基线段");
        assertTrue(((Number) window.get("end")).longValue() >= taskStart.toEpochMilli());

        // 曲线查询键只含 MONITOR 参数（sample_flow 不得进 batch）
        ArgumentCaptor<List<SdkParamKey>> keysCaptor = ArgumentCaptor.forClass((Class) List.class);
        verify(sdk).queryRawSeries(keysCaptor.capture(), any(Instant.class), any(Instant.class), eq("AirVolumeUnit.PPB"));
        assertEquals(3, keysCaptor.getValue().size());

        List<Map<String, Object>> attrs = (List<Map<String, Object>>) payload.get("attrs");
        assertEquals(4, attrs.size(), "attrs = 全目录参数（MONITOR+STATUS）");
        Map<String, Object> noRow = attrs.stream()
                .filter(r -> "no".equals(r.get("id"))).findFirst().orElseThrow(AssertionError::new);
        assertEquals("MONITOR", noRow.get("kind"));
        assertTrue((Boolean) noRow.get("isMain"));
        assertEquals(15.5, (Double) noRow.get("value"), 1e-9, "value = SDK valueNum 数字直出");
        assertEquals("ppb", noRow.get("unit"));
        assertEquals(Collections.singletonList("NORMAL"), noRow.get("statuses"), "标记数组原样透传");
        assertEquals(Long.valueOf(1_700_000_000_000L), noRow.get("updateTime"));
        Map<String, Object> no2Row = attrs.stream()
                .filter(r -> "no2".equals(r.get("id"))).findFirst().orElseThrow(AssertionError::new);
        assertNull(no2Row.get("value"), "无最新行的参数如实 null 值行（不猜默认值）");
        assertNull(no2Row.get("statuses"));
        Map<String, Object> flowRow = attrs.stream()
                .filter(r -> "sample_flow".equals(r.get("id"))).findFirst().orElseThrow(AssertionError::new);
        assertEquals("STATUS", flowRow.get("kind"));
        assertEquals("L/min", flowRow.get("unit"), "非气态参数单位全 key 反解短名（LiterFlowUnit.L_PER_MINUTE）");
        assertFalse((Boolean) flowRow.get("isMain"));
        assertNull(payload.get("attrsReason"));

        Map<String, Object> markLine = (Map<String, Object>) payload.get("markLine");
        assertEquals(400.0, (Double) markLine.get("value"), 1e-6, "非 CO 标气 400ppb 原值画线");
        assertEquals("ppb", markLine.get("unit"));
        assertNull(payload.get("markLineNote"));
    }

    /** 完成时冻结的仪器识别列直通 analyzer.name/sn；已完成记录 series=null（不回查历史）。 */
    @Test
    @SuppressWarnings("unchecked")
    void completedRecord_usesFrozenColumnsAndSkipsSeries() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.singletonList(
                meta("logicdevice.so2", "so2", "SO2浓度", AdmParamKind.MONITOR)));
        when(sdk.queryLatest(anyList(), any())).thenReturn(Collections.singletonList(
                sample("so2", Instant.ofEpochMilli(1_700_000_000_000L), 101.2, "AirVolumeUnit.PPB",
                        Collections.singletonList("NORMAL"))));

        QcmRecord record = baseRecord("1", "1");
        record.setExecutionStatus(2);
        record.setStartTime(Instant.now().minus(Duration.ofMinutes(30)));
        record.setInstrumentName("SO2分析仪");
        record.setInstrumentNo("SN-SO2-001");

        Map<String, Object> payload = QcLiveProcessPayload.build(coreWithSdk(sdk), record);

        Map<String, Object> analyzer = (Map<String, Object>) payload.get("analyzer");
        assertEquals("SO2分析仪", analyzer.get("name"), "name = 冻结列 instrument_name");
        assertEquals("SN-SO2-001", analyzer.get("sn"));
        assertNull(payload.get("series"), "已完成记录 series=null（契约冻结）");
        assertNull(payload.get("seriesWindow"));
        List<Map<String, Object>> attrs = (List<Map<String, Object>>) payload.get("attrs");
        assertEquals(1, attrs.size());
        verify(sdk, org.mockito.Mockito.never())
                .queryRawSeries(anyList(), any(Instant.class), any(Instant.class), any());
    }

    /** CO 曲线单位 ppm：SDK 目标单位 full key 与响应短名都切 ppm；markLine 40000ppb→40ppm。 */
    @Test
    @SuppressWarnings("unchecked")
    void coParameterUsesPpmTargetUnit() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.singletonList(
                meta("logicdevice.co", "co", "CO浓度", AdmParamKind.MONITOR)));
        when(sdk.queryLatest(anyList(), eq("AirVolumeUnit.PPM"))).thenReturn(Collections.singletonList(
                sample("co", Instant.ofEpochMilli(1_700_000_000_000L), 40.1, "AirVolumeUnit.PPM",
                        Collections.singletonList("NORMAL"))));
        when(sdk.queryRawSeries(anyList(), any(Instant.class), any(Instant.class), eq("AirVolumeUnit.PPM")))
                .thenReturn(Collections.singletonList(
                        sample("co", Instant.ofEpochMilli(1_700_000_000_000L), 40.1, "AirVolumeUnit.PPM", null)));

        QcmRecord record = baseRecord("4", "1");
        record.setStartTime(Instant.now().minus(Duration.ofMinutes(10)));
        record.setStandardValue(new BigDecimal("40000"));
        Map<String, Object> payload = QcLiveProcessPayload.build(coreWithSdk(sdk), record);

        assertEquals("ppm", payload.get("curveUnit"));
        List<Map<String, Object>> attrs = (List<Map<String, Object>>) payload.get("attrs");
        assertEquals("ppm", attrs.get(0).get("unit"));
        Map<String, Object> markLine = (Map<String, Object>) payload.get("markLine");
        assertEquals(40.0, (Double) markLine.get("value"), 1e-6, "标气 40000ppb 须换算为 40ppm 再画线");
        assertEquals("ppm", markLine.get("unit"));
    }

    /** 异常久未结束的执行：窗口截断到 SDK 24h 上限（seriesWindow 如实反映截断后的窗）。 */
    @Test
    @SuppressWarnings("unchecked")
    void longRunningRecord_windowClampedToSdkCap() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.singletonList(
                meta("logicdevice.so2", "so2", "SO2浓度", AdmParamKind.MONITOR)));
        when(sdk.queryLatest(anyList(), any())).thenReturn(Collections.emptyList());
        when(sdk.queryRawSeries(anyList(), any(Instant.class), any(Instant.class), any()))
                .thenReturn(Collections.emptyList());

        Instant before = Instant.now();
        QcmRecord record = baseRecord("1", "0"); // 等待中同样属于「执行中」两态
        record.setStartTime(before.minus(Duration.ofHours(30)));
        Map<String, Object> payload = QcLiveProcessPayload.build(coreWithSdk(sdk), record);

        Map<String, Object> window = (Map<String, Object>) payload.get("seriesWindow");
        assertNotNull(window, "30h 执行不能不画曲线");
        long start = ((Number) window.get("start")).longValue();
        long end = ((Number) window.get("end")).longValue();
        assertTrue(start > record.getStartTime().toEpochMilli() + Duration.ofMinutes(5).toMillis(),
                "起点被截断（不再是任务开始−5min）");
        assertTrue(start >= before.minus(Duration.ofHours(24)).toEpochMilli() - 2_000,
                "截断后窗长 ≤ SDK 24h 上限（容许断言期秒级时钟滑移）");
        assertTrue(end - start <= Duration.ofHours(24).toMillis() + 2_000);
    }

    /** ADM 集成未注册：analyzerReason 显式提示 + attrs 空表 + attrsReason，markLine 仍可算（只依赖 record）。 */
    @Test
    @SuppressWarnings("unchecked")
    void admNotLoaded_returnsExplicitReason() {
        EcatCore core = mock(EcatCore.class);
        IntegrationRegistry integrations = mock(IntegrationRegistry.class);
        when(core.getIntegrationRegistry()).thenReturn(integrations);
        when(integrations.getIntegration(ADM_COORDINATE)).thenReturn(null);

        QcmRecord record = baseRecord("1", "0");
        record.setStartTime(Instant.now());
        Map<String, Object> payload = QcLiveProcessPayload.build(core, record);

        Map<String, Object> analyzer = (Map<String, Object>) payload.get("analyzer");
        assertEquals("logicdevice.so2", analyzer.get("uniqueId"), "analyzer 本体仍解析（indicator 来自参数）");
        String reason = String.valueOf(payload.get("analyzerReason"));
        assertTrue(reason.contains("ADM") && reason.contains(ADM_COORDINATE), "reason=" + reason);
        assertNull(payload.get("series"));
        assertTrue(((List<?>) payload.get("attrs")).isEmpty());
        assertTrue(String.valueOf(payload.get("attrsReason")).contains("不可用"));
        Map<String, Object> markLine = (Map<String, Object>) payload.get("markLine");
        assertNotNull(markLine, "markLine 只依赖 record（零点=0），不受 ADM 缺席影响");
        assertEquals(0.0, (Double) markLine.get("value"), 1e-6);
        // 回放态前端直调 ADM 历史接口仍可达（attrs 空表只退化实时面板）：浓度修约规则须随载荷带出
        assertEquals(2, payload.get("concentrationDecimals"), "ADM 缺席早退路径也须带出浓度位数");
        assertEquals("HALF_EVEN", payload.get("roundingMode"));
    }

    /** 目录中无该分析仪参数（STORAGE 行未 provision）：attrsReason 点名 indicator，attrs 空表。 */
    @Test
    @SuppressWarnings("unchecked")
    void emptyCatalog_returnsAttrsReason() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.singletonList(
                meta("logicdevice.meteo", "wind_speed", "风速", AdmParamKind.MONITOR)));

        QcmRecord record = baseRecord("1", "1");
        record.setStartTime(Instant.now());
        Map<String, Object> payload = QcLiveProcessPayload.build(coreWithSdk(sdk), record);

        assertNull(payload.get("analyzerReason"));
        assertTrue(((List<?>) payload.get("attrs")).isEmpty());
        String reason = String.valueOf(payload.get("attrsReason"));
        assertTrue(reason.contains("logicdevice.so2"), "reason 点名 indicator=" + reason);
        assertNull(payload.get("series"));
        assertEquals(2, payload.get("concentrationDecimals"), "目录为空早退路径也须带出浓度位数");
        assertEquals("HALF_EVEN", payload.get("roundingMode"));
    }

    /** 未知参数代码：analyzer null + reason，attrs 空表（不猜默认分析仪）。 */
    @Test
    @SuppressWarnings("unchecked")
    void resolveFails_unknownParameterCode() {
        EcatCore core = mock(EcatCore.class);
        Map<String, Object> payload = QcLiveProcessPayload.build(core, baseRecord("99", "1"));
        assertNull(payload.get("analyzer"));
        assertTrue(String.valueOf(payload.get("analyzerReason")).contains("无法识别"),
                "reason=" + payload.get("analyzerReason"));
        assertTrue(((List<?>) payload.get("attrs")).isEmpty());
        assertNull(payload.get("series"));
    }

    /** PM 参数无气态质控执行通道（composer 不支持）：显式 reason 而非异常。 */
    @Test
    void resolveFails_pmParameterHasNoGasChannel() {
        EcatCore core = mock(EcatCore.class);
        Map<String, Object> payload = QcLiveProcessPayload.build(core, baseRecord("5", "1"));
        assertNull(payload.get("analyzer"));
        assertTrue(String.valueOf(payload.get("analyzerReason")).contains("无气态质控执行通道"),
                "reason=" + payload.get("analyzerReason"));
    }

    /** markLine：零点=0；跨度运行中未冻结 standardValue 时回落 execution_log.params.concentrationPpb。 */
    @Test
    @SuppressWarnings("unchecked")
    void markLineZeroAndRunningConcentrationFallback() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.singletonList(
                meta("logicdevice.so2", "so2", "SO2浓度", AdmParamKind.MONITOR)));
        when(sdk.queryLatest(anyList(), any())).thenReturn(Collections.emptyList());
        EcatCore core = coreWithSdk(sdk);

        QcmRecord zero = baseRecord("1", "0");
        Map<String, Object> markZero = (Map<String, Object>) QcLiveProcessPayload.build(core, zero).get("markLine");
        assertEquals(0.0, (Double) markZero.get("value"), 1e-6);

        QcmRecord spanRunning = baseRecord("1", "1");
        spanRunning.setExecutionLog("{\"params\":{\"concentrationPpb\":400}}");
        Map<String, Object> markSpan = (Map<String, Object>) QcLiveProcessPayload.build(core, spanRunning).get("markLine");
        assertEquals(400.0, (Double) markSpan.get("value"), 1e-6, "运行中未冻结，回落任务参数标气浓度");

        // 运行早期 execution_log 未落 params（完成时才写）→ 回落受理快照浓度：曲线打开即有目标线
        QcmRecord spanEarly = baseRecord("1", "1");
        spanEarly.setRecordSnapshot("{\"qcType\":\"span_check\",\"concentrationPpb\":400}");
        Map<String, Object> markSnapshot = (Map<String, Object>) QcLiveProcessPayload
                .build(core, spanEarly).get("markLine");
        assertEquals(400.0, (Double) markSnapshot.get("value"), 1e-6, "无冻结无任务参数时，回落受理快照标气浓度");
        // 快照浓度也缺（无浓度质控源）→ 如实不画线
        QcmRecord spanNoSnapshot = baseRecord("1", "1");
        Map<String, Object> markNone = (Map<String, Object>) QcLiveProcessPayload.build(core, spanNoSnapshot).get("markLine");
        assertNull(markNone, "三级全缺时 markLine=null 走 note 说明");
    }

    /** markLine 末级回落受理快照：计划已删的跨度记录（planId 悬空），目标线取受理时冻结的
     *  record_snapshot.concentrationPpb——记录快照自足（受理时冻结实际执行参数），不依赖计划表存活。 */
    @Test
    @SuppressWarnings("unchecked")
    void markLineFallsBackToRecordSnapshot_whenPlanDeleted() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.singletonList(
                meta("logicdevice.so2", "so2", "SO2浓度", AdmParamKind.MONITOR)));
        when(sdk.queryLatest(anyList(), any())).thenReturn(Collections.emptyList());
        EcatCore core = coreWithSdk(sdk);

        // 复刻缺陷样本形态：planId 指向已删计划、standardValue 未冻结（运行中）、
        // execution_log 无 params，受理快照带浓度——目标线必须仍能画
        QcmRecord running = baseRecord("1", "1");
        running.setPlanId(242L);
        running.setRecordSnapshot("{\"qcType\":\"span_check\",\"planName\":\"某已删计划\","
                + "\"concentrationPpb\":400,\"instruments\":[\"SO2\"]}");
        Map<String, Object> mark = (Map<String, Object>) QcLiveProcessPayload.build(core, running).get("markLine");
        assertNotNull(mark, "快照浓度在，目标线必须画（计划已删不影响记录自足）");
        assertEquals(400.0, (Double) mark.get("value"), 1e-6, "末级回落受理快照浓度");
    }

    /** 多点类质控无单一目标浓度线：markLine null + note 说明（不画不猜）。 */
    @Test
    void markLineAbsentForMultiPointTypes() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.emptyList());
        Map<String, Object> payload = QcLiveProcessPayload.build(coreWithSdk(sdk), baseRecord("1", "2"));
        assertNull(payload.get("markLine"));
        assertTrue(String.valueOf(payload.get("markLineNote")).contains("多点"),
                "note=" + payload.get("markLineNote"));
    }

    /** 只检查记录按族并入目标浓度线（记录码 8/9）：零点只检查=0；跨度只检查=标气浓度；
     * 不得落「多点/序列判定」提示——只检查是单一目标判定，静默丢线=面板错误提示。 */
    @Test
    @SuppressWarnings("unchecked")
    void markLine_zeroCheckOnly_zeroTarget_spanCheckOnly_standardGas() {
        // 沿 admNotLoaded 用例形态（ADM 未注册的 core：markLine 只依赖 record）
        EcatCore core = mock(EcatCore.class);
        IntegrationRegistry integrations = mock(IntegrationRegistry.class);
        when(core.getIntegrationRegistry()).thenReturn(integrations);
        when(integrations.getIntegration(ADM_COORDINATE)).thenReturn(null);

        Map<String, Object> zero = QcLiveProcessPayload.build(core, baseRecord("1", "8")); // SO2，零点检查
        Map<String, Object> zeroLine = (Map<String, Object>) zero.get("markLine");
        assertEquals(0.0d, (Double) zeroLine.get("value"), 1e-6, "只检查零点目标线 = 0");
        assertEquals("ppb", zeroLine.get("unit"));
        assertEquals("零点目标", zeroLine.get("label"));
        assertNull(zero.get("markLineNote"), "不得落「无单一目标浓度线」提示");

        // 标气浓度口径同既有 runningNoxRecord 用例：完成时冻结的 standardValue=400ppb
        QcmRecord spanRecord = baseRecord("1", "9"); // SO2，跨度检查
        spanRecord.setStandardValue(new BigDecimal("400.0"));
        Map<String, Object> span = QcLiveProcessPayload.build(core, spanRecord);
        Map<String, Object> spanLine = (Map<String, Object>) span.get("markLine");
        assertEquals(400.0d, (Double) spanLine.get("value"), 1e-6, "标气浓度 400 ppb");
        assertEquals("ppb", spanLine.get("unit"));
        assertEquals("标气浓度", spanLine.get("label"));
        assertNull(span.get("markLineNote"));
    }

    /** 统一修约守卫：attrs.value 与 points.v 后端单点修约——统一浓度位数（SO₂ 口径 2 位）HALF_EVEN、
     *  与报告机器值同源；样例推导 15.123456789→15.12、14.9345→14.93（45 舍）、14.9355→14.94（55 进）；
     *  契约形态不变（number/null）。 */
    @Test
    @SuppressWarnings("unchecked")
    void valueAndV_roundedByDisplayDecimals() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Arrays.asList(
                meta("logicdevice.nox", "no", "一氧化氮浓度", AdmParamKind.MONITOR),
                meta("logicdevice.nox", "no2", "二氧化氮浓度", AdmParamKind.MONITOR),
                meta("logicdevice.nox", "nox", "氮氧化物浓度", AdmParamKind.MONITOR)));
        when(sdk.queryLatest(anyList(), eq("AirVolumeUnit.PPB"))).thenReturn(Arrays.asList(
                sample("no", Instant.ofEpochMilli(1_700_000_000_000L), 15.123456789, "AirVolumeUnit.PPB", null),
                sample("no2", Instant.ofEpochMilli(1_700_000_000_000L), 14.9345, "AirVolumeUnit.PPB", null),
                sample("nox", Instant.ofEpochMilli(1_700_000_000_000L), 14.9355, "AirVolumeUnit.PPB", null)));
        when(sdk.queryRawSeries(anyList(), any(Instant.class), any(Instant.class), eq("AirVolumeUnit.PPB")))
                .thenReturn(Arrays.asList(
                        sample("no", Instant.ofEpochMilli(1_700_000_000_000L), 15.123456789, "AirVolumeUnit.PPB", null),
                        sample("no", Instant.ofEpochMilli(1_700_000_100_000L), 14.9345, "AirVolumeUnit.PPB", null),
                        sample("no", Instant.ofEpochMilli(1_700_000_200_000L), 14.9355, "AirVolumeUnit.PPB", null)));

        QcmRecord record = baseRecord("2", "1");
        record.setStartTime(Instant.now().minus(Duration.ofMinutes(10)));
        Map<String, Object> payload = QcLiveProcessPayload.build(coreWithSdk(sdk), record);

        List<Map<String, Object>> attrs = (List<Map<String, Object>>) payload.get("attrs");
        Map<String, Object> noRow = attrs.stream()
                .filter(r -> "no".equals(r.get("id"))).findFirst().orElseThrow(AssertionError::new);
        assertEquals(15.12, (Double) noRow.get("value"), 0d, "attrs.value 按统一浓度位数（SO₂ 口径 2 位）修约：15.123456789→15.12");
        Map<String, Object> no2Row = attrs.stream()
                .filter(r -> "no2".equals(r.get("id"))).findFirst().orElseThrow(AssertionError::new);
        assertEquals(14.93, (Double) no2Row.get("value"), 0d, "14.9345 → 2 位 HALF_EVEN 45 舍 → 14.93");
        Map<String, Object> noxRow = attrs.stream()
                .filter(r -> "nox".equals(r.get("id"))).findFirst().orElseThrow(AssertionError::new);
        assertEquals(14.94, (Double) noxRow.get("value"), 0d, "14.9355 → 2 位 HALF_EVEN 55 进 → 14.94");

        List<Map<String, Object>> series = (List<Map<String, Object>>) payload.get("series");
        Map<String, Object> noSeries = series.stream()
                .filter(s -> "no".equals(s.get("attrId"))).findFirst().orElseThrow(AssertionError::new);
        List<Map<String, Object>> points = (List<Map<String, Object>>) noSeries.get("points");
        assertEquals(15.12, (Double) points.get(0).get("v"), 0d, "points.v 同型同修约（SO₂ 口径 2 位）：15.123456789→15.12");
        assertEquals(14.93, (Double) points.get(1).get("v"), 0d, "14.9345→14.93");
        assertEquals(14.94, (Double) points.get(2).get("v"), 0d, "14.9355→14.94");
        assertEquals(2, payload.get("concentrationDecimals"), "NO₂ 记录载荷带出 ppb 2 位（NO₂ 归一为 no）");
    }

    /** CO 的 SDK 值以 ppm 取数，位数须按 CO 契约（ppm 3 位 HALF_EVEN）而非 SO₂ 口径 2 位：
     *  1.23456→1.235（56 进）、0.12345→0.123（45 舍）、0.1245→0.124（真平局五成双，4 为偶；HALF_UP 会得 0.125）。
     *  过程面板与回放曲线不得削掉 CO 的第 3 位小数（统一改 SO₂ 2 位后 CO 面板精度曾倒退）。 */
    @Test
    @SuppressWarnings("unchecked")
    void coValues_roundedByCoDecimals() {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.singletonList(
                meta("logicdevice.co", "co", "CO浓度", AdmParamKind.MONITOR)));
        when(sdk.queryLatest(anyList(), eq("AirVolumeUnit.PPM"))).thenReturn(Collections.singletonList(
                sample("co", Instant.ofEpochMilli(1_700_000_000_000L), 1.23456, "AirVolumeUnit.PPM", null)));
        when(sdk.queryRawSeries(anyList(), any(Instant.class), any(Instant.class), eq("AirVolumeUnit.PPM")))
                .thenReturn(Arrays.asList(
                        sample("co", Instant.ofEpochMilli(1_700_000_000_000L), 1.23456, "AirVolumeUnit.PPM", null),
                        sample("co", Instant.ofEpochMilli(1_700_000_100_000L), 0.12345, "AirVolumeUnit.PPM", null),
                        sample("co", Instant.ofEpochMilli(1_700_000_200_000L), 0.1245, "AirVolumeUnit.PPM", null)));

        QcmRecord record = baseRecord("4", "1");
        record.setStartTime(Instant.now().minus(Duration.ofMinutes(10)));
        Map<String, Object> payload = QcLiveProcessPayload.build(coreWithSdk(sdk), record);

        List<Map<String, Object>> attrs = (List<Map<String, Object>>) payload.get("attrs");
        assertEquals(1.235, (Double) attrs.get(0).get("value"), 0d, "CO attrs.value 按 ppm 3 位修约：1.23456→1.235");
        List<Map<String, Object>> series = (List<Map<String, Object>>) payload.get("series");
        List<Map<String, Object>> points = (List<Map<String, Object>>) series.get(0).get("points");
        assertEquals(1.235, (Double) points.get(0).get("v"), 0d, "points.v 同口径：1.23456→1.235");
        assertEquals(0.123, (Double) points.get(1).get("v"), 0d, "0.12345 → 45 舍 → 0.123");
        assertEquals(0.124, (Double) points.get(2).get("v"), 0d, "0.1245 → 真平局五成双 → 0.124");
        // 回放态前端直调 ADM 历史接口：浓度位数与舍入模式随载荷带出（真相源=composer 统一配置源）
        assertEquals(3, payload.get("concentrationDecimals"), "CO 载荷带出 ppm 3 位");
        assertEquals("HALF_EVEN", payload.get("roundingMode"));
    }

    // ---------- 测试装置（mock ADM SDK 接口 + registry，不 mock ADM 内部实现类） ----------

    private static QcmRecord baseRecord(String parameterCode, String qcTypeCode) {
        QcmRecord r = new QcmRecord();
        r.setId(1L);
        r.setParameter(parameterCode);
        r.setQualityControlType(qcTypeCode);
        r.setExecutionStatus(1);
        return r;
    }

    /** EcatCore → IntegrationRegistry → ADM 集成实例 → getAirDeviceDataSdk（javadoc 既定获取模式）。 */
    private static EcatCore coreWithSdk(AirDeviceDataSdk sdk) {
        EcatCore core = mock(EcatCore.class);
        IntegrationRegistry integrations = mock(IntegrationRegistry.class);
        EnvAirDeviceManagerIntegration adm = mock(EnvAirDeviceManagerIntegration.class);
        when(core.getIntegrationRegistry()).thenReturn(integrations);
        when(integrations.getIntegration(ADM_COORDINATE)).thenReturn(adm);
        when(adm.getAirDeviceDataSdk()).thenReturn(sdk);
        return core;
    }

    private static SdkParamMeta meta(String uid, String attrId, String displayName, AdmParamKind kind) {
        return SdkParamMeta.builder()
                .logicDeviceUniqueId(uid)
                .attrId(attrId)
                .paramDisplayName(displayName)
                .storageUnit("AirVolumeUnit.PPB")
                .applicableGranularityMask(kind == AdmParamKind.STATUS ? 3 : 15)
                .paramKind(kind)
                .build();
    }

    /** SDK 行装置：载荷侧按 attrId 归位（目录 join），uid 只需非空占位。 */
    private static SdkSampleRow sample(String attrId, Instant dataTime, Double valueNum,
                                       String unitFullKey, List<String> statuses) {
        return SdkSampleRow.builder()
                .logicDeviceUniqueId("logicdevice.test")
                .attrId(attrId)
                .paramDisplayName(attrId)
                .dataTime(dataTime)
                .valueNum(valueNum)
                .unit(unitFullKey)
                .statuses(statuses)
                .source("POLL")
                .build();
    }
}
