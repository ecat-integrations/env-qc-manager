package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.integration.EnvAirDeviceManagerIntegration.EnvAirDeviceManagerIntegration;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.AirDeviceDataSdk;
import com.ecat.integration.EnvCalibrationComposerIntegration.AbstractCalibrationFlow;
import com.ecat.integration.EnvCalibrationComposerIntegration.CheckResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.CheckStatus;
import com.ecat.integration.EnvCalibrationComposerIntegration.EnvCalibrationComposerIntegration;
import com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorResultBase;
import com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorStoppedException;
import com.ecat.integration.EnvCalibrationComposerIntegration.MissingDevice;
import com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorType;
import com.ecat.integration.EnvCalibrationComposerIntegration.MultiZeroCheckResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.PhaseExecutionRecord;
import com.ecat.integration.EnvCalibrationComposerIntegration.PhaseInfo;
import com.ecat.integration.EnvCalibrationComposerIntegration.ReadingSourceResolver;
import com.ecat.integration.EnvQualityControlManagerIntegration.EnvQualityControlManagerIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmPlan;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmPlanMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordKeyParamMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPhaseMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.QcExecutionRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.StopOutcome;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.CylinderArchiveSupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ExecutionStatusEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.FlowDefaults;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 统一触发编排器确定性用例：mock composer/registry/TaskExecutor，零 sleep——
 * future 用手动完成的 CompletableFuture 驱动回调，同步路径直接断言落库参数。
 *
 * @author coffee
 */
class QcmExecutionOrchestratorTest {

    private IQcmRecordService recordService;
    private QcmPlanMapper planMapper;
    private QcmRecordMapper recordMapper;
    private EcatCore core;
    private IntegrationRegistry registry;
    private EnvCalibrationComposerIntegration composer;
    private EnvQualityControlManagerIntegration entry;
    private QcResultFormatter formatter;
    private ResultSnapshotWriter snapshotWriter;
    private ZeroRecordPairingService pairingService;
    private QcmExecutionOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        recordService = mock(IQcmRecordService.class);
        planMapper = mock(QcmPlanMapper.class);
        recordMapper = mock(QcmRecordMapper.class);
        core = mock(EcatCore.class);
        registry = mock(IntegrationRegistry.class);
        composer = mock(EnvCalibrationComposerIntegration.class);
        entry = new EnvQualityControlManagerIntegration();
        when(core.getIntegrationRegistry()).thenReturn(registry);
        when(registry.getIntegration("integration-env-calibration-composer")).thenReturn(composer);
        when(registry.getIntegration("integration-env-qc-manager")).thenReturn(entry);
        // 触发路径先过「分钟数据源预检」（ComposerExecutionBridge.admReadingSourceResolver）：
        // registry 须能给出 ADM 集成及其数据 SDK，键与生产 QcLiveProcessPayload 同一 coordinate
        EnvAirDeviceManagerIntegration adm = mock(EnvAirDeviceManagerIntegration.class);
        when(adm.getAirDeviceDataSdk()).thenReturn(mock(AirDeviceDataSdk.class));
        when(registry.getIntegration("com.ecat:integration-env-air-device-manager")).thenReturn(adm);
        formatter = mock(QcResultFormatter.class);
        when(formatter.supports(anyString())).thenReturn(true);
        when(formatter.format(any(), any(), any(), anyString(), anyLong()))
                .thenReturn("{}");
        when(formatter.formatStub(any(), any(), any(), anyString(), anyLong()))
                .thenReturn("{}");
        snapshotWriter = mock(ResultSnapshotWriter.class);
        pairingService = mock(ZeroRecordPairingService.class);
        orchestrator = new QcmExecutionOrchestrator(recordService, planMapper, recordMapper, core, snapshotWriter,
                pairingService);
        orchestrator.setFormatters(Collections.singletonList(formatter));
        // 模拟 insertBatch 的 useGeneratedKeys id 回填（生产由 DB 驱动回填）
        when(recordService.insertQcmRecordBatch(any(List.class))).thenAnswer(inv -> {
            List<QcmRecord> inserted = inv.getArgument(0);
            for (int i = 0; i < inserted.size(); i++) {
                inserted.get(i).setId(100L + i);
            }
            return inserted.size();
        });
    }

    private QcExecutionRequest.QcExecutionRequestBuilder singleInstrumentRequest() {
        return QcExecutionRequest.builder()
                .qcType("zero_check")
                .instruments(Collections.singletonList("SO2"));
    }

    /** 跨度触发请求直构（计划快照给空对象）：零点漂移解析用例的最小形状。 */
    private QcExecutionRequest spanReq(String instrument) {
        return QcExecutionRequest.builder()
                .qcType("span_check")
                .instruments(Collections.singletonList(instrument))
                .planSnapshotJson("{}")
                .build();
    }

    private QcExecutionRequest zeroReq(String instrument) {
        return QcExecutionRequest.builder()
                .qcType("zero_check")
                .instruments(Collections.singletonList(instrument))
                .planSnapshotJson("{}")
                .build();
    }

    @SuppressWarnings("unchecked")
    private List<QcmRecord> captureInsertedBatch(int expectedSize) {
        ArgumentCaptor<List<QcmRecord>> captor = ArgumentCaptor.forClass((Class) List.class);
        verify(recordService).insertQcmRecordBatch(captor.capture());
        assertEquals(expectedSize, captor.getValue().size());
        return captor.getValue();
    }

    /** 捕获 formatter.format 入参的任务参数 Map（format 第 2 形参）；用例须已手动完成执行 future 让回调发生。 */
    @SuppressWarnings("unchecked")
    private ArgumentCaptor<Map<String, Object>> captureLogParams() {
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass((Class) Map.class);
        verify(formatter).format(any(), captor.capture(), any(), anyString(), anyLong());
        return captor;
    }

    /** 空闲+执行器在位桩；返回持有的执行 future 供用例手动完成（驱动结果回调同步收敛）。 */
    private CompletableFuture<ExecutorResultBase> stubIdleAndRunningFlow() {
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class)))
                .thenReturn(future);
        return future;
    }

    @Test
    void allSources_convergeToSameEntry() {
        when(composer.isRunning()).thenReturn(true);
        for (TriggerSource source : TriggerSource.values()) {
            BatchResult result = orchestrator.triggerExecution(
                    singleInstrumentRequest().build(), source, "u-" + source.name());
            assertEquals(BatchResult.Status.REJECTED_BUSY_CONFLICT, result.getStatus());
        }
        // 四源（计划/手动/快捷/SDK）各自都到达互斥闸且各自写记录
        verify(composer, times(TriggerSource.values().length)).isRunning();
        verify(recordService, times(TriggerSource.values().length)).insertQcmRecordBatch(any(List.class));
    }

    @Test
    void busyConflict_writesFailedRecordsForAllSources() {
        when(composer.isRunning()).thenReturn(true);
        for (TriggerSource source : TriggerSource.values()) {
            BatchResult result = orchestrator.triggerExecution(
                    singleInstrumentRequest().build(), source, "user");
            assertEquals(BatchResult.Status.REJECTED_BUSY_CONFLICT, result.getStatus());
            assertEquals("EXECUTOR_BUSY_CONFLICT", result.getFailureReason());
            assertEquals(1, result.getRecordIds().size());
        }
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        // 每源 × 1 记录：每条被落终态 FAILED 一次
        verify(recordService, times(TriggerSource.values().length)).updateQcmRecord(captor.capture());
        for (QcmRecord r : captor.getAllValues()) {
            assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), r.getExecutionStatus());
            assertEquals("EXECUTOR_BUSY_CONFLICT", r.getFailureReason());
            assertNotNull(r.getEndTime());
        }
    }

    // ---------- 触发前预检（ADM 分钟数据源不可用=建任何记录之前拒绝） ----------

    @Test
    void trigger_admUnavailable_throwsBeforeAnyRecordIsInserted() {
        when(registry.getIntegration("com.ecat:integration-env-air-device-manager")).thenReturn(null);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.SCHEDULED, "system"));
        assertEquals("分钟数据源不可用：ADM 集成(com.ecat:integration-env-air-device-manager)未加载", ex.getMessage());
        verify(recordService, never()).insertQcmRecordBatch(anyList());
        verify(composer, never()).execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class));
    }

    @Test
    void trigger_passesAdmResolverToComposer() {
        stubIdleAndRunningFlow();
        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.SCHEDULED, "system");
        ArgumentCaptor<ReadingSourceResolver> resolver = ArgumentCaptor.forClass(ReadingSourceResolver.class);
        verify(composer).execute(any(ExecutorType.class), anyString(), any(Map.class), resolver.capture());
        assertTrue(resolver.getValue().resolve("logicdevice.so2") instanceof ComposerExecutionBridge.AdmMinuteStatSourceAdapter,
                "解析器由 ADM 数据 SDK 适配而来，不是测试替身");
    }

    @Test
    void batchInsert_singleTransactionNRecords() {
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("zero_check")
                .instruments(java.util.Arrays.asList("SO2", "NO2", "CO"))
                .planSnapshotJson("{\"planName\":\"p\"}")
                .build();
        stubIdleAndRunningFlow();
        BatchResult result = orchestrator.triggerExecution(req, TriggerSource.MANUAL, "user");
        assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
        List<QcmRecord> inserted = captureInsertedBatch(3);
        for (QcmRecord r : inserted) {
            assertEquals(result.getBatchId(), r.getBatchId());
            // 捕获的是同一对象引用：插入时 WAITING，互斥闸通过后已推进为 RUNNING
            assertEquals(ExecutionStatusEnum.RUNNING.getCode().intValue(), r.getExecutionStatus());
            assertEquals(TriggerSource.MANUAL.getCode(), r.getTaskType());
            assertEquals("user", r.getTriggerUser());
            assertEquals("{\"planName\":\"p\"}", r.getRecordSnapshot());
        }
        // 单仪器 flow 只注册一次，但批次全部行都挂到 executorMap
        assertEquals(3, entry.executorMap.size());
        verify(composer, times(1)).execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class));
    }

    /** RUNNING 受理行 endTime 必须留空：end_time 的列义是「结束时刻」，运行中行没有结束时刻，
     *  受理即写等于拿受理时刻冒充结束时刻（报表结束时刻展示、耗时推算都会失真）；真实结束
     *  时刻由终态回调（bridge 各终态路径 setEndTime）或终止 SQL 回填。 */
    @Test
    void runningAcceptance_endTimeStaysNull() {
        stubIdleAndRunningFlow();
        BatchResult result = orchestrator.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
        assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
        // 捕获的插入对象与 markBatch 更新共用同一引用：受理推进 RUNNING 后 endTime 仍须为空
        QcmRecord inserted = captureInsertedBatch(1).get(0);
        assertEquals(ExecutionStatusEnum.RUNNING.getCode().intValue(), inserted.getExecutionStatus().intValue());
        assertNull(inserted.getEndTime());
    }

    // ---------- 钢瓶气一本账（2026-09-18 定案）：受理定格 gas 四列，qcm_record 为唯一真相源 ----------

    /** 台账全有：受理时（buildRecords）浓度+单位成对与来源/编号定格入列。 */
    @Test
    void acceptance_freezesGasLedgerPairedFromArchive() {
        stubIdleAndRunningFlow();
        try (MockedStatic<CylinderArchiveSupport> support = mockStatic(CylinderArchiveSupport.class)) {
            support.when(() -> CylinderArchiveSupport.readArchive(core, "1"))
                    .thenReturn(new CylinderArchiveSupport.GasTrace(
                            "国家标准物质中心", "GBW-E-050123", new BigDecimal("50"), "ppm"));
            BatchResult result = orchestrator.triggerExecution(
                    singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
            assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
            QcmRecord inserted = captureInsertedBatch(1).get(0);
            assertEquals("国家标准物质中心", inserted.getGasSource());
            assertEquals("GBW-E-050123", inserted.getGasNo());
            assertEquals(new BigDecimal("50"), inserted.getGasConcentration());
            assertEquals("ppm", inserted.getGasConcentrationUnit());
            support.verify(() -> CylinderArchiveSupport.readArchive(core, "1"));
        }
    }

    /** 浓度缺单位：成对完整性——缺一个则两个都写 null（杜绝裸数字被贴默认单位）；来源/编号各自独立有就存。 */
    @Test
    void acceptance_concentrationWithoutUnit_pairBothNull() {
        stubIdleAndRunningFlow();
        try (MockedStatic<CylinderArchiveSupport> support = mockStatic(CylinderArchiveSupport.class)) {
            support.when(() -> CylinderArchiveSupport.readArchive(core, "1"))
                    .thenReturn(new CylinderArchiveSupport.GasTrace(
                            "某气源", "GBW-01", new BigDecimal("50"), null));
            orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
            QcmRecord inserted = captureInsertedBatch(1).get(0);
            assertEquals("某气源", inserted.getGasSource());
            assertEquals("GBW-01", inserted.getGasNo());
            assertNull(inserted.getGasConcentration(), "浓度缺单位则浓度列也留空（成对完整性）");
            assertNull(inserted.getGasConcentrationUnit());
        }
    }

    /** 台账不存在（O3 发生器供气/设备未注册）：四列如实 null，flow 照常受理执行（没有就是没有）。 */
    @Test
    void acceptance_archiveAbsent_allFourNull_composerStillExecutes() {
        stubIdleAndRunningFlow();
        try (MockedStatic<CylinderArchiveSupport> support = mockStatic(CylinderArchiveSupport.class)) {
            support.when(() -> CylinderArchiveSupport.readArchive(core, "3")).thenReturn(null);
            QcExecutionRequest req = QcExecutionRequest.builder()
                    .qcType("zero_check")
                    .instruments(Collections.singletonList("O3"))
                    .build();
            BatchResult result = orchestrator.triggerExecution(req, TriggerSource.SCHEDULED, "system");
            assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
            QcmRecord inserted = captureInsertedBatch(1).get(0);
            assertNull(inserted.getGasSource());
            assertNull(inserted.getGasNo());
            assertNull(inserted.getGasConcentration());
            assertNull(inserted.getGasConcentrationUnit());
            verify(composer, times(1)).execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class));
        }
    }

    /** 档案读取抛异常：吞掉写空，绝不阻塞受理（不阻碍 flow 执行）。 */
    @Test
    void acceptance_archiveReadFailure_swallowed_composerStillExecutes() {
        stubIdleAndRunningFlow();
        try (MockedStatic<CylinderArchiveSupport> support = mockStatic(CylinderArchiveSupport.class)) {
            support.when(() -> CylinderArchiveSupport.readArchive(core, "1"))
                    .thenThrow(new RuntimeException("registry down"));
            BatchResult result = orchestrator.triggerExecution(
                    singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
            assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
            QcmRecord inserted = captureInsertedBatch(1).get(0);
            assertNull(inserted.getGasSource());
            assertNull(inserted.getGasConcentration());
            verify(composer, times(1)).execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class));
        }
    }

    /**
     * SQL 契约锁：insertBatch 固定列须含 gas 四列——受理定格的值必须随行落库，
     * 否则编排器填了字段也不会入库（一本账写入链的 SQL 半边）。
     */
    @Test
    void insertBatchSql_carriesGasLedgerColumns() throws Exception {
        String xml = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/main/resources/mapper/quality_control/QcmRecordMapper.xml")),
                java.nio.charset.StandardCharsets.UTF_8);
        int begin = xml.indexOf("<insert id=\"insertBatch\"");
        assertTrue(begin >= 0, "insertBatch 语句存在");
        String block = xml.substring(begin, xml.indexOf("</insert>", begin));
        assertTrue(block.contains("gas_source"), "insertBatch 须写 gas_source 列");
        assertTrue(block.contains("gas_no"), "insertBatch 须写 gas_no 列");
        assertTrue(block.contains("gas_concentration"), "insertBatch 须写 gas_concentration 列");
        assertTrue(block.contains("gas_concentration_unit"), "insertBatch 须写 gas_concentration_unit 列");
    }

    @Test
    void oncePlan_markedFinishedRegardlessOfOutcome() {
        QcmPlan plan = new QcmPlan();
        plan.setId(9L);
        plan.setScheduleType("ONCE");
        when(planMapper.selectById(9L)).thenReturn(plan);

        // 成功路径
        stubIdleAndRunningFlow();
        orchestrator.triggerExecution(singleInstrumentRequest().planId(9L).build(),
                TriggerSource.SCHEDULED, "system");
        verify(planMapper).updateStatus(9L, "FINISHED", "qcm-orchestrator");

        // 冲突路径
        when(composer.isRunning()).thenReturn(true);
        orchestrator.triggerExecution(singleInstrumentRequest().planId(9L).build(),
                TriggerSource.MANUAL, "user");
        verify(planMapper, times(2)).updateStatus(9L, "FINISHED", "qcm-orchestrator");

        // 启动失败路径
        when(composer.isRunning()).thenReturn(false);
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class)))
                .thenThrow(new IllegalArgumentException("launch failed"));
        orchestrator.triggerExecution(singleInstrumentRequest().planId(9L).build(),
                TriggerSource.REMOTE, "sdk");
        verify(planMapper, times(3)).updateStatus(9L, "FINISHED", "qcm-orchestrator");
    }

    @Test
    void lastFireTimeUpdatedForAllSources() {
        QcmPlan plan = new QcmPlan();
        plan.setId(7L);
        plan.setScheduleType("DAILY");
        when(planMapper.selectById(7L)).thenReturn(plan);
        when(composer.isRunning()).thenReturn(true);
        for (TriggerSource source : TriggerSource.values()) {
            orchestrator.triggerExecution(singleInstrumentRequest().planId(7L).build(), source, "u");
        }
        // 非 ONCE：不动 next_fire_time（用专用语句），所有源都更新 last_fire_time
        verify(planMapper, times(TriggerSource.values().length)).updateLastFireTime(eq(7L), any(Instant.class), anyString());
        verify(planMapper, never()).updateNextFireTime(eq(7L), isNull(), any(Instant.class));
    }

    @Test
    void recordSnapshotPersisted() {
        when(composer.isRunning()).thenReturn(true);
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("span_check")
                .instruments(Collections.singletonList("CO"))
                .planSnapshotJson("{\"planName\":\"计划A\",\"qcType\":\"span_check\",\"instruments\":[\"CO\"]}")
                .build();
        orchestrator.triggerExecution(req, TriggerSource.SCHEDULED, "system");
        QcmRecord inserted = captureInsertedBatch(1).get(0);
        assertTrue(inserted.getRecordSnapshot().contains("计划A"));
        assertTrue(inserted.getRecordSnapshot().contains("span_check"));
        assertTrue(inserted.getRecordSnapshot().contains("CO"));
    }

    @Test
    void futureException_writtenAsFailedTerminalNoThrow() {
        stubIdleAndRunningFlow();
        CompletableFuture<com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorResultBase> future =
                new CompletableFuture<>();
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        BatchResult result = orchestrator.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.REMOTE, "sdk");
        assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
        // 回调异常：落库终态 FAILED，不向 future 再抛（G-BUG-4）
        future.completeExceptionally(new RuntimeException("boom"));
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        // 第一次是启动前 RUNNING 标记，第二次是异常终态
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        QcmRecord terminal = captor.getAllValues().get(1);
        assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), terminal.getExecutionStatus());
        assertNotNull(terminal.getEndTime());
        assertTrue(terminal.getResultEvaluation().contains("校准任务过程异常"));
    }

    @Test
    void launchFailure_persistedAsFailedTerminal() {
        when(composer.isRunning()).thenReturn(false);
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class)))
                .thenThrow(new IllegalArgumentException("Unknown ExecutorType: unknow"));
        orchestrator.triggerExecution(
                singleInstrumentRequest().qcType("span_check")
                        .concentrationPpb(new BigDecimal("400"))
                        .build(), TriggerSource.MANUAL, "user");
        captureInsertedBatch(1);
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        // 第一次是 RUNNING 标记，第二次是启动失败终态
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(),
                captor.getAllValues().get(1).getExecutionStatus());
        assertNotNull(captor.getAllValues().get(1).getEndTime());
    }

    /**
     * D-1：进程内互斥闸——composer 无内建互斥，调度/手动/SDK 并发触发时由编排器串行化，
     * 恰一个 ACCEPTED、一个 REJECTED_BUSY_CONFLICT。确定性：mock isRunning 由首次 execute 置位，
     * 闸内检查→启动原子后第二个触发必然看到 running=true。
     */
    @Test
    void concurrentTrigger_secondBlockedByInProcessMutex() throws Exception {
        AtomicInteger accepted = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        final AtomicInteger started = new AtomicInteger();
        // isRunning 由 execute 调用置位（模拟 composer 真实行为：execute 后 running=true 直到完成）
        when(composer.isRunning()).thenAnswer(inv -> started.get() > 0);
        when(composer.getRunningExecutor()).thenAnswer(inv ->
                started.get() > 0 ? mock(AbstractCalibrationFlow.class) : null);
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenAnswer(inv -> {
            started.incrementAndGet();
            return new CompletableFuture<>();
        });

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch done = new CountDownLatch(2);
        for (int i = 0; i < 2; i++) {
            final String user = "user-" + i;
            new Thread(() -> {
                try {
                    ready.countDown();
                    ready.await();
                    BatchResult r = orchestrator.triggerExecution(
                            singleInstrumentRequest().build(), TriggerSource.MANUAL, user);
                    if (r.getStatus() == BatchResult.Status.ACCEPTED) {
                        accepted.incrementAndGet();
                    } else if (r.getStatus() == BatchResult.Status.REJECTED_BUSY_CONFLICT) {
                        rejected.incrementAndGet();
                    }
                } catch (Throwable t) {
                    failure.set(t);
                } finally {
                    done.countDown();
                }
            }).start();
        }
        assertTrue(done.await(10, TimeUnit.SECONDS), "并发触发应有限时间内完成");
        if (failure.get() != null) {
            throw new AssertionError("并发触发抛异常", failure.get());
        }
        assertEquals(1, accepted.get(), "恰一个触发过闸 ACCEPTED");
        assertEquals(1, rejected.get(), "第二个触发被进程内互斥闸拒 BUSY_CONFLICT");
    }

    /** D-2：裸 ExecutorResultBase（非 CheckResult 子类）异常完成走 stub 落库路径，不走通用异常格式。 */
    @Test
    void bareExecutorResult_stubPathPreserved() {
        ExecutorResultBase bare = new ExecutorResultBase(false, true);
        bare.setErrorMessage("zero check aborted by device");
        bare.setPhaseRecords(Collections.singletonList(
                new PhaseExecutionRecord("p1", "阶段一", Instant.now(), Instant.now(), 10)));
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);

        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.SCHEDULED, "system");
        future.complete(bare);

        // stub 通道被调用（phaseRecords 保留），非裸异常格式通道不被调用
        ArgumentCaptor<ExecutorResultBase> stubCaptor = ArgumentCaptor.forClass(ExecutorResultBase.class);
        verify(formatter, times(1)).formatStub(any(), any(), stubCaptor.capture(), anyString(),
                anyLong());
        verify(formatter, never()).format(any(), any(), any(), anyString(), anyLong());
        assertEquals(1, stubCaptor.getValue().getPhaseRecords().size());

        ArgumentCaptor<QcmRecord> recordCaptor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(2)).updateQcmRecord(recordCaptor.capture());
        QcmRecord terminal = recordCaptor.getAllValues().get(1);
        assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), terminal.getExecutionStatus());
        // execution_log 来自 stub 格式化（mock 返回 "{}"），非「执行异常」通用格式串
        assertEquals("{}", terminal.getExecutionLog());
        assertEquals("zero check aborted by device", terminal.getResultEvaluation());
    }

    // ---------- multi_zero_check 解闸受理 + 逐气分发（composer 已接线 MULTI_ZERO_CHECK） ----------

    @Test
    void multiZeroCheck_acceptedFourGasBatch_executesMultiFlow() {
        stubIdleAndRunningFlow();
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("multi_zero_check")
                .instruments(Arrays.asList("SO2", "NO2", "CO", "O3"))
                .planSnapshotJson("{\"planName\":\"零点质控-全部仪器\"}")
                .build();

        BatchResult result = orchestrator.triggerExecution(req, TriggerSource.SCHEDULED, "system");

        assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
        assertEquals(4, result.getRecordIds().size());
        // 台账形状：N 行零点码（与单气零点同报表配对域）+ multi flow 溯源 + 同 batch + 气种 parameter 代码
        List<QcmRecord> inserted = captureInsertedBatch(4);
        String batchId = inserted.get(0).getBatchId();
        String[] expectedParameters = {"1", "2", "4", "3"};
        for (int i = 0; i < 4; i++) {
            assertEquals("0", inserted.get(i).getQualityControlType(), "multi 台账行落零点码 0");
            assertEquals("air.monitor.calibration.multi_zero_check", inserted.get(i).getFlowType());
            assertEquals(batchId, inserted.get(i).getBatchId());
            assertEquals(expectedParameters[i], inserted.get(i).getParameter());
        }
        // execute 契约：真枚举 MULTI_ZERO_CHECK + 名义首气（设备解析不依赖 gas）+ gas key 列表
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> paramsCaptor = ArgumentCaptor.forClass((Class) Map.class);
        verify(composer).execute(eq(ExecutorType.getEnum("air.monitor.calibration.multi_zero_check")),
                eq("so2"), paramsCaptor.capture(), any(ReadingSourceResolver.class));
        Object instruments = paramsCaptor.getValue().get("instruments");
        assertTrue(instruments instanceof List, "instruments 必须 List<String> 直传，不得 JSON 化");
        assertEquals(Arrays.asList("so2", "no", "co", "o3"), instruments);
        assertEquals(0f, paramsCaptor.getValue().get("spanConcentrationPpb"));
        assertEquals(5f, paramsCaptor.getValue().get("flowRateLpm"));
        assertFalse(paramsCaptor.getValue().containsKey("calibrationPolicy"),
                "null 策略不落键（composer 缺省 STANDARD）");
    }

    @Test
    void multiZeroCheck_oncePlanStillFinishes() {
        QcmPlan plan = new QcmPlan();
        plan.setId(21L);
        plan.setScheduleType("ONCE");
        when(planMapper.selectById(21L)).thenReturn(plan);
        stubIdleAndRunningFlow();
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("multi_zero_check")
                .instruments(Collections.singletonList("SO2"))
                .planId(21L)
                .build();
        BatchResult result = orchestrator.triggerExecution(req, TriggerSource.MANUAL, "user");
        assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
        verify(planMapper).updateStatus(21L, "FINISHED", "qcm-orchestrator");
    }

    @Test
    void multiZeroCheck_idleComposer_unaffected_zeroCheckRegression() {
        // 零点单仪器回归：multi 解闸不扰单仪器类型，zero_check 照常受理
        stubIdleAndRunningFlow();
        BatchResult result = orchestrator.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
        assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
        verify(composer, times(1)).execute(eq(ExecutorType.ZERO_CHECK), anyString(), any(Map.class), any(ReadingSourceResolver.class));
    }

    @Test
    void multiZeroCheck_dispatchMatrix_perGasTerminalStates() {
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("multi_zero_check")
                .instruments(Arrays.asList("SO2", "NO2", "CO", "O3"))
                .build();
        orchestrator.triggerExecution(req, TriggerSource.MANUAL, "user");

        // 信封四气分态：正常通过 / 线级出局（status=null+isException）/ NO_DATA / 判定未通过
        MultiZeroCheckResult envelope = new MultiZeroCheckResult();
        envelope.getGasResults().put("so2", new CheckResult(CheckStatus.PASS, 1.2f));
        CheckResult outLine = new CheckResult();
        outLine.setErrorMessage("NOx 线下发超时");
        envelope.getGasResults().put("no", outLine);
        envelope.getGasResults().put("co", new CheckResult(CheckStatus.NO_DATA, null));
        envelope.getGasResults().put("o3", new CheckResult(CheckStatus.EXCEED_LIMIT, 9.9f));
        List<PhaseExecutionRecord> sharedPhases = Collections.singletonList(
                new PhaseExecutionRecord("p1", "阶段一", Instant.now(), Instant.now(), 10));
        envelope.setPhaseRecords(sharedPhases);
        // composer 链尾逐气分发后每条气线自带时间线（共享阶段原样 + 该气 calibration 行带 status）——夹具按该形态补齐
        for (CheckResult sub : envelope.getGasResults().values()) {
            sub.setPhaseRecords(sharedPhases);
        }
        future.complete(envelope);

        // 出局线走 formatStub、他线走 format，子结果各带逐气时间线
        ArgumentCaptor<ExecutorResultBase> subCaptor = ArgumentCaptor.forClass(ExecutorResultBase.class);
        verify(formatter, times(3)).format(any(), any(), subCaptor.capture(), eq("0"), anyLong());
        verify(formatter, times(1)).formatStub(any(), any(), any(), eq("0"), anyLong());
        for (ExecutorResultBase sub : subCaptor.getAllValues()) {
            assertEquals(1, sub.getPhaseRecords().size(), "子结果须共享信封级 phaseRecords");
        }
        // 每行 logParams 指向本行气种（白名单 parameter/gas 覆盖首气默认值）
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> paramsCaptor = ArgumentCaptor.forClass((Class) Map.class);
        verify(formatter, times(3)).format(any(), paramsCaptor.capture(), any(), eq("0"), anyLong());
        assertEquals(Arrays.asList("SO2", "CO", "O3"), paramsCaptor.getAllValues().stream()
                .map(p -> p.get("parameter")).collect(Collectors.toList()));

        // 4 行受理 RUNNING + 4 行终态；按气种代码核对分态终局
        ArgumentCaptor<QcmRecord> recordCaptor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(8)).updateQcmRecord(recordCaptor.capture());
        Map<String, QcmRecord> byParameter = new LinkedHashMap<>();
        for (QcmRecord r : recordCaptor.getAllValues().subList(4, 8)) {
            byParameter.put(r.getParameter(), r);
        }
        QcmRecord so2 = byParameter.get("1");
        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), so2.getExecutionStatus());
        assertTrue(so2.getResultEvaluation().contains("已通过"), so2.getResultEvaluation());
        QcmRecord no2 = byParameter.get("2");
        assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), no2.getExecutionStatus());
        assertEquals("NOx 线下发超时", no2.getResultEvaluation());
        assertNull(no2.getFailureReason(), "线级出局是执行结局不是结构化拒绝码");
        QcmRecord co = byParameter.get("4");
        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), co.getExecutionStatus());
        assertTrue(co.getResultEvaluation().contains("未通过"), co.getResultEvaluation());
        QcmRecord o3 = byParameter.get("3");
        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), o3.getExecutionStatus());
        assertTrue(o3.getResultEvaluation().contains("未通过"), o3.getResultEvaluation());
        // 批内执行器登记全数清账（停止批次级寻址依赖的登记面）
        assertTrue(entry.executorMap.isEmpty());
    }

    @Test
    void multiZeroCheckOnly_envelopeDispatchesPerGasRow() {
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("multi_zero_check_only")
                .instruments(Arrays.asList("SO2", "CO"))
                .build();
        orchestrator.triggerExecution(req, TriggerSource.MANUAL, "user");

        // composer 对 MULTI_ZERO_CHECK_ONLY 同样返回多仪器信封；只检查不执行校准，两气子结果均为
        // 需校准结论态——信封必须逐气分发，不得被当单气结果（走契约破裂通道整批 FAILED）
        MultiZeroCheckResult envelope = new MultiZeroCheckResult();
        envelope.getGasResults().put("so2", new CheckResult(CheckStatus.NEED_CALIBRATION, 0.35f));
        envelope.getGasResults().put("co", new CheckResult(CheckStatus.NEED_CALIBRATION, 0.45f));
        List<PhaseExecutionRecord> phases = Collections.singletonList(
                new PhaseExecutionRecord("p1", "阶段一", Instant.now(), Instant.now(), 10));
        for (CheckResult sub : envelope.getGasResults().values()) {
            sub.setPhaseRecords(phases);  // composer 链尾逐气分发后的形态
        }
        future.complete(envelope);

        // execution_log 的 result 指标体与 statusMap.isPass 由子结果带入格式化器：两行各以记录码 "8"
        // （多仪器只检查行落单气零点只检查码）收到自己的气子结果，结论 status/isPass = NEED_CALIBRATION/false
        ArgumentCaptor<ExecutorResultBase> subCaptor = ArgumentCaptor.forClass(ExecutorResultBase.class);
        verify(formatter, times(2)).format(any(), any(), subCaptor.capture(), eq("8"), anyLong());
        for (ExecutorResultBase sub : subCaptor.getAllValues()) {
            CheckResult gasSub = (CheckResult) sub;
            assertEquals(CheckStatus.NEED_CALIBRATION, gasSub.getStatus());
            assertFalse(gasSub.isPass());
        }
        verify(formatter, never()).formatStub(any(), any(), any(), anyString(), anyLong());
        // 两行各自独立落终态 SUCCESS（标准质控语义：完成即 SUCCESS，未通过也 SUCCESS），非整批 FAILED
        ArgumentCaptor<QcmRecord> recordCaptor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(4)).updateQcmRecord(recordCaptor.capture());
        for (QcmRecord terminal : recordCaptor.getAllValues().subList(2, 4)) {
            assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminal.getExecutionStatus());
            assertTrue(terminal.getResultEvaluation().contains("未通过"), terminal.getResultEvaluation());
        }
        assertTrue(entry.executorMap.isEmpty());
    }

    // ---------- A7 execution_log 留痕：logParams 白名单含 calibrationPolicy（非空落/null 不落，与 flowParams 同构） ----------

    @Test
    void executionLogParams_carryCalibrationPolicy_whenPresent() {
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        orchestrator.triggerExecution(singleInstrumentRequest()
                .calibrationPolicy("CALIBRATE_LOW_DRIFT").build(), TriggerSource.MANUAL, "user");
        future.complete(new CheckResult(CheckStatus.PASS, 1.2f));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> logCaptor = ArgumentCaptor.forClass((Class) Map.class);
        verify(formatter).format(any(), logCaptor.capture(), any(), anyString(),
                anyLong());
        assertEquals("CALIBRATE_LOW_DRIFT", logCaptor.getValue().get("calibrationPolicy"),
                "A7：策略非空时 execution_log 任务参数须能反推当时策略");
    }

    @Test
    void executionLogParams_noPolicyKey_whenNull() {
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
        future.complete(new CheckResult(CheckStatus.PASS, 1.2f));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> logCaptor = ArgumentCaptor.forClass((Class) Map.class);
        verify(formatter).format(any(), logCaptor.capture(), any(), anyString(),
                anyLong());
        assertFalse(logCaptor.getValue().containsKey("calibrationPolicy"),
                "null 策略不落键（STANDARD 缺省语义，与 flowParams 同构）");
    }

    @Test
    void multiZeroCheck_missingEnvelopeKeyFailsWholeBatchLoudly() {
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        when(flow.getExecutorPhases()).thenReturn(Collections.emptyList());
        when(composer.getRunningExecutor()).thenReturn(flow);
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("multi_zero_check")
                .instruments(Arrays.asList("SO2", "NO2"))
                .build();
        orchestrator.triggerExecution(req, TriggerSource.MANUAL, "user");

        MultiZeroCheckResult envelope = new MultiZeroCheckResult();
        envelope.getGasResults().put("so2", new CheckResult(CheckStatus.PASS, 1.0f));
        future.complete(envelope);

        // 契约破裂（信封缺该气子结果）：先于任何行落库抛出，整批走通用异常通道 FAILED 留因
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(4)).updateQcmRecord(captor.capture());
        for (QcmRecord r : captor.getAllValues().subList(2, 4)) {
            assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), r.getExecutionStatus());
            assertTrue(r.getResultEvaluation().contains("校准任务过程异常"), r.getResultEvaluation());
            assertTrue(r.getResultEvaluation().contains("gasKey=no"),
                    "须点名缺失 gas key 便于定位: " + r.getResultEvaluation());
        }
        assertTrue(entry.executorMap.isEmpty());
    }

    // ---------- buildFlowParams（G-BUG-16：zero/span 丢 durationOverrides） ----------

    @Test
    void buildFlowParamsZeroCheckIncludesDurationOverrides() {
        QcExecutionRequest req = singleInstrumentRequest()
                .durationOverrides(new LinkedHashMap<>())
                .build();
        req.getDurationOverrides().put("stableWindowSize", 20);
        req.getDurationOverrides().put("stableMaxWaitSeconds", 600);
        Map<String, Object> flowParams = QcmExecutionOrchestrator.buildFlowParams(req,
                com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum.ZERO_CHECK);
        assertEquals(0f, flowParams.get("spanConcentrationPpb"));
        assertEquals(20, flowParams.get("stableWindowSize"));
        assertEquals(600, flowParams.get("stableMaxWaitSeconds"));
    }

    @Test
    void buildFlowParamsSpanCheckIncludesDurationOverrides() {
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("span_check")
                .instruments(Collections.singletonList("SO2"))
                .concentrationPpb(BigDecimal.valueOf(400))
                .durationOverrides(new LinkedHashMap<>())
                .build();
        req.getDurationOverrides().put("stableWindowSize", 20);
        req.getDurationOverrides().put("stableMaxWaitSeconds", 600);
        Map<String, Object> flowParams = QcmExecutionOrchestrator.buildFlowParams(req,
                com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum.SPAN_CHECK);
        assertEquals(400f, flowParams.get("spanConcentrationPpb"));
        assertEquals(20, flowParams.get("stableWindowSize"));
        assertEquals(600, flowParams.get("stableMaxWaitSeconds"));
    }

    @Test
    void buildFlowParamsMultiZeroCheckShape() {
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("multi_zero_check")
                .instruments(Arrays.asList("SO2", "NO2"))
                .durationOverrides(new LinkedHashMap<>())
                .build();
        req.getDurationOverrides().put("stableWindowSize", 20);
        Map<String, Object> flowParams = QcmExecutionOrchestrator.buildFlowParams(req,
                QualityControlTypeEnum.MULTI_ZERO_CHECK);
        assertEquals(Arrays.asList("so2", "no"), flowParams.get("instruments"));
        assertEquals(0f, flowParams.get("spanConcentrationPpb"));
        assertEquals(5f, flowParams.get("flowRateLpm"));
        assertEquals(20, flowParams.get("stableWindowSize"));
        assertFalse(flowParams.containsKey("calibrationPolicy"), "null 策略不落键（composer 缺省 STANDARD）");
    }

    @Test
    void buildFlowParamsMultiZeroCheckPolicyAndFlowOverride() {
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("multi_zero_check")
                .instruments(Collections.singletonList("CO"))
                .flowRateLpm(BigDecimal.valueOf(4.5))
                .calibrationPolicy("CALIBRATE_LOW_DRIFT")
                .build();
        Map<String, Object> flowParams = QcmExecutionOrchestrator.buildFlowParams(req,
                QualityControlTypeEnum.MULTI_ZERO_CHECK);
        assertEquals(Collections.singletonList("co"), flowParams.get("instruments"));
        assertEquals(4.5f, flowParams.get("flowRateLpm"));
        assertEquals("CALIBRATE_LOW_DRIFT", flowParams.get("calibrationPolicy"));
    }

    @Test
    void buildFlowParams_passesStableKeys_allTypes() {
        // 稳定度七键经 durationOverrides 原样透传（取值合法性由 PlanParamValidator 前置把关，组装层不校验）
        Map<String, Object> ov = new LinkedHashMap<>();
        ov.put("stableMaxWaitSeconds", 1280);
        ov.put("stableWindowSize", 5);
        ov.put("stableThresholdPpb", 0.5);
        ov.put("verificationMaxWaitSeconds", 300);
        ov.put("verificationWindowSize", 2);
        ov.put("minuteDataPollSeconds", 5);
        ov.put("minuteDataGraceSeconds", 60);
        for (String type : new String[]{"zero_check", "span_check", "multi_zero_check", "multi_check",
                "precision_check", "accuracy_check", "conversion_check", "audit_span_check"}) {
            QcExecutionRequest req = QcExecutionRequest.builder().qcType(type)
                    .instruments("multi_zero_check".equals(type) ? Arrays.asList("SO2", "CO") : Collections.singletonList("SO2"))
                    .concentrationPpb(new BigDecimal("400")).durationOverrides(ov).build();
            Map<String, Object> p = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.valueOf(type.toUpperCase()));
            for (Map.Entry<String, Object> e : ov.entrySet()) {
                assertEquals(e.getValue(), p.get(e.getKey()), type + "/" + e.getKey());
            }
        }
    }

    // ---------- A6：策略三 flow 均生效（zero/span 透传；人工核查不受影响） ----------

    @Test
    void buildFlowParamsZeroCheckPolicyPassedThrough() {
        QcExecutionRequest req = singleInstrumentRequest()
                .calibrationPolicy("CALIBRATE_LOW_DRIFT")
                .build();
        Map<String, Object> flowParams = QcmExecutionOrchestrator.buildFlowParams(req,
                QualityControlTypeEnum.ZERO_CHECK);
        assertEquals("CALIBRATE_LOW_DRIFT", flowParams.get("calibrationPolicy"));
    }

    @Test
    void buildFlowParamsSpanCheckPolicyPassedThrough() {
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("span_check")
                .instruments(Collections.singletonList("SO2"))
                .concentrationPpb(BigDecimal.valueOf(400))
                .calibrationPolicy("CALIBRATE_LOW_DRIFT")
                .build();
        Map<String, Object> flowParams = QcmExecutionOrchestrator.buildFlowParams(req,
                QualityControlTypeEnum.SPAN_CHECK);
        assertEquals("CALIBRATE_LOW_DRIFT", flowParams.get("calibrationPolicy"));
    }

    @Test
    void buildFlowParamsAuditSpanCheckPolicyNotPassedThrough() {
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("audit_span_check")
                .instruments(Collections.singletonList("SO2"))
                .concentrationPpb(BigDecimal.valueOf(400))
                .calibrationPolicy("CALIBRATE_LOW_DRIFT")
                .build();
        Map<String, Object> flowParams = QcmExecutionOrchestrator.buildFlowParams(req,
                QualityControlTypeEnum.AUDIT_SPAN_CHECK);
        assertFalse(flowParams.containsKey("calibrationPolicy"),
                "人工核查 flow 不受校准策略影响（验收 A6）");
    }

    // ---------- §4.0.1 trigger_request_id + §4.0 完成时快照冻结 ----------

    @Test
    void triggerRequestId_generatedReturnedAndPersisted() {
        stubIdleAndRunningFlow();
        BatchResult result = orchestrator.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.REMOTE, "sdk");
        assertEquals(BatchResult.Status.ACCEPTED, result.getStatus());
        assertNotNull(result.getTriggerRequestId());
        List<QcmRecord> inserted = captureInsertedBatch(1);
        assertEquals(result.getTriggerRequestId(), inserted.get(0).getTriggerRequestId());
        // flow_type 受理时即可冻结（ExecutorType className，与 qc_type 正交）
        assertEquals("air.monitor.calibration.zero_check", inserted.get(0).getFlowType());
    }

    @Test
    void successCallback_freezesResultSnapshot() {
        String logJson = "{\"result\":{\"stdValue\":100.5,\"deviceValue\":101.2,\"resultValue\":0.7,"
                + "\"checkPassLimit\":2.0,\"checkCalibLimit\":10.0,\"isPass\":true},"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"zero\",\"phaseName\":\"零点稳定\","
                + "\"estimatedSeconds\":300,\"startTimeMillis\":1700000000000,\"endTimeMillis\":1700000100000}],"
                + "\"keyParametersSnapshot\":[{\"tName\":\"主浓度\",\"tValue\":\"102.5 ppb\",\"tRange\":\"80~120\"}],"
                + "\"keyParametersSamplingWindow\":{\"startTimeMillis\":1700000000000,\"endTimeMillis\":1700000100000}}";
        when(formatter.format(any(), any(), any(), anyString(), anyLong()))
                .thenReturn(logJson);
        ExecutorResultBase pass = new ExecutorResultBase(true, false);
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);

        long before = System.currentTimeMillis();
        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
        future.complete(pass);
        long after = System.currentTimeMillis();

        ArgumentCaptor<Map<String, Object>> judgementCaptor = ArgumentCaptor.forClass((Class) Map.class);
        verify(snapshotWriter).freezeResultSnapshot(eq(100L), eq("air.monitor.calibration.zero_check"),
                judgementCaptor.capture(), any(List.class), any(List.class),
                eq(Instant.ofEpochMilli(1700000000000L)), eq(Instant.ofEpochMilli(1700000100000L)),
                anyLong(), anyString(),
                isNull(), isNull());
        Map<String, Object> judgement = judgementCaptor.getValue();
        assertEquals(100.5, ((Number) judgement.get("stdValue")).doubleValue(), 1e-9);
        assertEquals(Boolean.TRUE, judgement.get("isPass"));
    }

    @Test
    void successCallback_flowExecutionRefUsesTriggerTimeMillis() {
        String logJson = "{\"result\":{},\"statusMap\":{\"isPass\":true}}";
        when(formatter.format(any(), any(), any(), anyString(), anyLong()))
                .thenReturn(logJson);
        ExecutorResultBase pass = new ExecutorResultBase(true, false);
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);

        long before = System.currentTimeMillis();
        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
        future.complete(pass);
        long after = System.currentTimeMillis();

        org.mockito.ArgumentCaptor<Long> millisCaptor = org.mockito.ArgumentCaptor.forClass(Long.class);
        verify(snapshotWriter).freezeResultSnapshot(eq(100L), anyString(), any(Map.class),
                any(List.class), any(List.class), isNull(), isNull(), millisCaptor.capture(),
                anyString(), isNull(), isNull());
        assertTrue(millisCaptor.getValue() >= before && millisCaptor.getValue() <= after,
                "flowStartMillis 应取受理时刻");
    }

    @Test
    void busyConflict_neverFreezesSnapshot() {
        when(composer.isRunning()).thenReturn(true);
        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.SCHEDULED, "system");
        verify(snapshotWriter, never()).freezeResultSnapshot(anyLong(),
                anyString(), any(Map.class), any(List.class), any(List.class),
                isNull(), isNull(), anyLong(),
                org.mockito.ArgumentMatchers.any(), isNull(), isNull());
    }

    // ---------- 结果两步写：快照先行、终态收尾 ----------

    /**
     * 两步写顺序锁：先冻结结果快照（is_pass 等判定列），最后才把记录置终态——
     * 看到「执行成功」的读取方必然同时看得到判定结论。此前先置 SUCCESS 再冻结，
     * 两步之间可读到「成功但 is_pass 为空」的中间态。回调链内复用同一 record 对象
     * （验证期读引用只见终态回写），故按落库/冻结发生时刻记录事件序列判序。
     */
    @Test
    void successCallback_snapshotFrozenBeforeTerminalStatus() {
        when(formatter.format(any(), any(), any(), anyString(), anyLong()))
                .thenReturn("{\"result\":{\"isPass\":true}}");
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        List<String> eventOrder = new ArrayList<>();
        doAnswer(inv -> {
            eventOrder.add("update:status=" + inv.<QcmRecord>getArgument(0).getExecutionStatus());
            return 1;
        }).when(recordService).updateQcmRecord(any());
        doAnswer(inv -> {
            eventOrder.add("freeze");
            return null;
        }).when(snapshotWriter).freezeResultSnapshot(anyLong(), anyString(), any(Map.class),
                any(List.class), any(List.class), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), anyLong(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
        future.complete(new ExecutorResultBase(true, false));

        // 受理 RUNNING 标记 → 快照冻结 → 终态 SUCCESS：终态是最后一笔，看到终态必然已见快照
        assertEquals(Arrays.asList(
                        "update:status=" + ExecutionStatusEnum.RUNNING.getCode().intValue(),
                        "freeze",
                        "update:status=" + ExecutionStatusEnum.SUCCESS.getCode().intValue()),
                eventOrder, "先冻结结果快照、终态收尾（终态之前必有快照）");
    }

    /**
     * 快照冻结失败的兜底顺序：冻结尝试在前，其后紧跟两笔收尾写入——先兜底终态（真实结果日志，
     * 不卡执行中）再 exceptionally 留因（异常未被吞）。回调链内复用同一 record 对象
     * （exceptionally 会改写字段），故按落库时刻取值快照断言状态/日志序列。
     */
    @Test
    void successCallback_snapshotFailureStillSetsTerminalThenRethrows() {
        String logJson = "{\"result\":{\"isPass\":true}}";
        when(formatter.format(any(), any(), any(), anyString(), anyLong())).thenReturn(logJson);
        doThrow(new IllegalStateException("snapshot write broken"))
                .when(snapshotWriter).freezeResultSnapshot(anyLong(), anyString(), any(Map.class),
                        any(List.class), any(List.class), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(), anyLong(), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        List<Integer> statusAtWrite = new ArrayList<>();
        List<String> logAtWrite = new ArrayList<>();
        doAnswer(inv -> {
            QcmRecord r = inv.getArgument(0);
            statusAtWrite.add(r.getExecutionStatus());
            logAtWrite.add(r.getExecutionLog());
            return 1;
        }).when(recordService).updateQcmRecord(any());
        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
        future.complete(new ExecutorResultBase(true, false));

        // 落库序列：RUNNING → 兜底终态 SUCCESS（真实结果日志，非 stub）→ exceptionally 留因 FAILED
        assertEquals(Arrays.asList(ExecutionStatusEnum.RUNNING.getCode().intValue(),
                        ExecutionStatusEnum.SUCCESS.getCode().intValue(),
                        ExecutionStatusEnum.FAILED.getCode().intValue()),
                statusAtWrite, "快照失败也必须先落真实结果终态（不得卡执行中），异常再经 exceptionally 留因");
        assertTrue(String.valueOf(logAtWrite.get(0)).contains("执行中"), "首笔为受理执行中标记");
        assertEquals(logJson, logAtWrite.get(1), "兜底终态携带真实结果日志（非 stub）");
        assertEquals("{}", logAtWrite.get(2), "第三笔为 exceptionally 的 stub 留因");
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(snapshotWriter, recordService);
        inOrder.verify(snapshotWriter).freezeResultSnapshot(eq(100L), anyString(), any(Map.class),
                any(List.class), any(List.class), isNull(), isNull(), anyLong(), anyString(), isNull(), isNull());
        inOrder.verify(recordService, times(2)).updateQcmRecord(any());
    }

    /**
     * 终态收尾是最后一笔写库：停止行的收尾 update 必须署名停止者（快照层同规则），
     * 不得把停止者留痕盖回系统账号——终库 updated_by 以最后一笔为准。
     */
    @Test
    void stopExecution_terminalWriteKeepsStopOperatorAsUpdatedBy() {
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        stubIdleAndRunningFlow();
        when(composer.getRunningExecutor()).thenReturn(flow);
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        BatchResult accepted = orchestrator.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.REMOTE, "sdk");
        List<QcmRecord> inserted = captureInsertedBatch(1);
        long recordId = accepted.getRecordIds().get(0);
        String batchId = inserted.get(0).getBatchId();
        when(recordMapper.selectStopTargetById(recordId)).thenReturn(liteTarget(recordId, batchId,
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds(batchId)).thenReturn(Collections.singletonList(recordId));
        stubStopWrites(batchId, 1);
        doAnswer(inv -> {
            ExecutorResultBase stopped = new ExecutorResultBase(false, true);
            stopped.setErrorMessage(QcmExecutionOrchestrator.COMPOSER_STOP_EVALUATION);
            future.complete(stopped);
            return null;
        }).when(flow).stop();

        orchestrator.stopExecution(recordId, null, null, false, "scada@10.0.0.1:5025");

        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        assertEquals("scada@10.0.0.1:5025", captor.getAllValues().get(1).getUpdatedBy(),
                "收尾 update（终库最后一笔）须署名停止者");
    }

    // ---------- 缺设备降级运行：missingDevices → failure_reason + SUCCESS 终态 ----------
    // （FAILED 行会被报告过滤，降级执行已按完整时序完成，须 SUCCESS 留痕进报告）

    /** 结果回调降级判定终态捕获（第一次是 RUNNING 标记，第二次是终态）。 */
    private QcmRecord completeAndGetTerminal(ExecutorResultBase result) {
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        orchestrator.triggerExecution(singleInstrumentRequest().build(), TriggerSource.MANUAL, "user");
        future.complete(result);
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        return captor.getAllValues().get(1);
    }

    @Test
    void targetAnalyzerMissing_notPassResult_terminalSuccessWithManualInspectionWording() {
        ExecutorResultBase notPass = new ExecutorResultBase(false, false);
        notPass.setResultMessage("监测仪器未配置，监测数据无效");
        notPass.setMissingDevices(Collections.singletonList(MissingDevice.TARGET_ANALYZER));

        QcmRecord terminal = completeAndGetTerminal(notPass);

        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminal.getExecutionStatus());
        assertEquals("TARGET_ANALYZER_MISSING", terminal.getFailureReason());
        // is_pass=false 由结果侧判定（NO_DATA 保底不合格）；评定文案拼人工视检降级说明（非故障语义）
        assertTrue(terminal.getResultEvaluation().contains("校准任务完成，但未通过"));
        assertTrue(terminal.getResultEvaluation().contains("人工视检"));
    }

    @Test
    void calibratorMissing_passResult_terminalSuccessJudgementUntouched() {
        ExecutorResultBase pass = new ExecutorResultBase(true, false);
        pass.setResultMessage("零点核查通过");
        pass.setMissingDevices(Collections.singletonList(MissingDevice.CALIBRATOR));

        QcmRecord terminal = completeAndGetTerminal(pass);

        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminal.getExecutionStatus());
        assertEquals("CALIBRATOR_MISSING", terminal.getFailureReason());
        // 判定照常交给数据：合格文案原样保留，仅追加产气人工操作降级说明
        assertTrue(terminal.getResultEvaluation().contains("校准任务完成，且已通过"));
        assertTrue(terminal.getResultEvaluation().contains("校准仪未配置"));
        assertTrue(terminal.getResultEvaluation().contains("人工操作"));
    }

    @Test
    void bothMissing_targetAnalyzerReasonTakesPrecedence() {
        ExecutorResultBase notPass = new ExecutorResultBase(false, false);
        notPass.setMissingDevices(Arrays.asList(MissingDevice.CALIBRATOR, MissingDevice.TARGET_ANALYZER));

        QcmRecord terminal = completeAndGetTerminal(notPass);

        // 数据无效比产气跳过更根本，原因列单值记 TARGET_ANALYZER_MISSING（闭域枚举不记组合串）
        assertEquals("TARGET_ANALYZER_MISSING", terminal.getFailureReason());
        // 降级说明两段都拼（完整缺失集在 execution_log.statusMap.missingDevices）
        assertTrue(terminal.getResultEvaluation().contains("人工视检"));
        assertTrue(terminal.getResultEvaluation().contains("校准仪未配置"));
    }

    @Test
    void auditSpanNotPass_withCalibratorMissing_degradedTerminalSuccess() {
        // 人工核查未通过本应 FAILED；降级运行执行已完成，按 SUCCESS 留痕进报告（FAILED 行被报告过滤）
        ExecutorResultBase notPass = new ExecutorResultBase(false, false);
        notPass.setMissingDevices(Collections.singletonList(MissingDevice.CALIBRATOR));
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.isRunning()).thenReturn(false);
        when(composer.getRunningExecutor()).thenReturn(mock(AbstractCalibrationFlow.class));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        // 人工核查无时长覆盖/浓度时 flowParams 仅空 Map，同样经四参 execute 携读数解析器下发
        orchestrator.triggerExecution(singleInstrumentRequest().qcType("audit_span_check").build(),
                TriggerSource.MANUAL, "user");
        future.complete(notPass);

        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        QcmRecord terminal = captor.getAllValues().get(1);
        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminal.getExecutionStatus());
        assertEquals("CALIBRATOR_MISSING", terminal.getFailureReason());
    }

    @Test
    void fullyConfiguredResult_failureReasonStaysNull() {
        // 回归锁：全配场景（missingDevices 空集）零行为差异——failure_reason 不落值
        QcmRecord terminal = completeAndGetTerminal(new ExecutorResultBase(true, false));
        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminal.getExecutionStatus());
        assertNull(terminal.getFailureReason());
        assertTrue(terminal.getResultEvaluation().startsWith("校准任务完成，且已通过"));
    }

    // ---------- persistRejectedBatch（行内留痕矩阵：触发前拒绝也建 FAILED 留痕行） ----------

    @Test
    void persistRejectedBatch_writesFailedTraceRowsForWholeBatch() {
        QcExecutionRequest req = QcExecutionRequest.builder()
                .qcType("multi_check")
                .instruments(Arrays.asList("SO2", "NO2"))
                .planSnapshotJson("{\"source\":\"REMOTE_SDK\",\"operator\":{\"name\":\"scada\"}}")
                .build();

        BatchResult result = orchestrator.persistRejectedBatch(req, TriggerSource.REMOTE,
                "scada@10.0.0.1:5025", "INVALID_PARAM", "标气浓度必填");

        assertEquals(BatchResult.Status.REJECTED_PRE_TRIGGER, result.getStatus());
        assertEquals("INVALID_PARAM", result.getFailureReason());
        assertNotNull(result.getBatchId());
        assertNotNull(result.getTriggerRequestId());
        List<QcmRecord> inserted = captureInsertedBatch(2);
        assertEquals(2, result.getRecordIds().size());
        for (QcmRecord record : inserted) {
            assertEquals(result.getBatchId(), record.getBatchId());
            assertEquals(result.getTriggerRequestId(), record.getTriggerRequestId());
            assertEquals(TriggerSource.REMOTE.getCode(), record.getTaskType());
            assertEquals("scada@10.0.0.1:5025", record.getTriggerUser());
            assertEquals("scada@10.0.0.1:5025", record.getUpdatedBy());
            assertEquals(QualityControlTypeEnum.MULTI_CHECK.getCode(), record.getQualityControlType());
            assertEquals("{\"source\":\"REMOTE_SDK\",\"operator\":{\"name\":\"scada\"}}",
                    record.getRecordSnapshot());
        }
        assertEquals(ParameterEnum.SO2.getCode(), inserted.get(0).getParameter());
        assertEquals(ParameterEnum.NO2.getCode(), inserted.get(1).getParameter());

        // 批次立即收敛 FAILED 终态（每行一次落库，逐字段错误进 result_evaluation）
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        for (QcmRecord record : captor.getAllValues()) {
            assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), record.getExecutionStatus());
            assertEquals("INVALID_PARAM", record.getFailureReason());
            assertEquals("标气浓度必填", record.getResultEvaluation());
            assertEquals("标气浓度必填", record.getExecutionLog());
            assertNotNull(record.getEndTime());
        }
    }

    @Test
    void persistRejectedBatch_neverTouchesMutexGateOrComposer() {
        QcExecutionRequest req = singleInstrumentRequest().build();
        orchestrator.persistRejectedBatch(req, TriggerSource.REMOTE, "lims-system",
                "QUEUE_NOT_SUPPORTED", "SDK 触发不支持排队");

        verify(composer, never()).isRunning();
        verify(composer, never()).execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class));
        // 只写库不启动执行：executorMap 不挂 flow，计划推进也不参与（planId=null）
        assertTrue(entry.executorMap.isEmpty());
        verify(planMapper, never()).updateLastFireTime(any(), any(Instant.class), anyString());
        verify(snapshotWriter, never()).freezeResultSnapshot(anyLong(),
                anyString(), any(Map.class), any(List.class), any(List.class),
                isNull(), isNull(), anyLong(),
                org.mockito.ArgumentMatchers.any(), isNull(), isNull());
    }

    @Test
    void persistRejectedBatch_blankIdentityArgsRejectedBeforeAnyWrite() {
        QcExecutionRequest req = singleInstrumentRequest().build();
        assertThrows(IllegalArgumentException.class, () -> orchestrator.persistRejectedBatch(
                null, TriggerSource.REMOTE, "lims-system", "INVALID_PARAM", "m"));
        assertThrows(IllegalArgumentException.class, () -> orchestrator.persistRejectedBatch(
                req, TriggerSource.REMOTE, " ", "INVALID_PARAM", "m"));
        assertThrows(IllegalArgumentException.class, () -> orchestrator.persistRejectedBatch(
                req, TriggerSource.REMOTE, "lims-system", " ", "m"));
        verify(recordService, never()).insertQcmRecordBatch(any(List.class));
        verify(recordService, never()).updateQcmRecord(any());
    }

    // ---------- 统一停止入口（§8 上移；REST/SDK 两面共用） ----------

    /** 中止入口轻量行（selectStopTarget* 三列：id/batch_id/execution_status）。 */
    private QcmRecord liteTarget(long id, String batchId, int executionStatus) {
        QcmRecord target = new QcmRecord();
        target.setId(id);
        target.setBatchId(batchId);
        target.setExecutionStatus(executionStatus);
        return target;
    }

    private void stubStopWrites(String batchId, int markedRows) {
        when(recordMapper.markStopInProgressClearEndTime(anyLong(), anyInt(), any(Instant.class), anyString()))
                .thenReturn(markedRows);
    }

    @Test
    void stopExecution_requiresExactlyOneAddressingKey() {
        StopOutcome empty = orchestrator.stopExecution(null, null, null, false, "tester");
        assertEquals(StopOutcome.Status.INVALID_PARAM, empty.getStatus());
        StopOutcome multi = orchestrator.stopExecution(11L, "batch-1", null, false, "tester");
        assertEquals(StopOutcome.Status.INVALID_PARAM, multi.getStatus());
        // 寻址不合法不触碰任何停止写路径
        verify(recordMapper, never()).markStopInProgressClearEndTime(
                anyLong(), anyInt(), any(Instant.class), anyString());
        verify(recordMapper, never()).terminateByBatchId(anyString(), anyInt(), anyString(), any(Instant.class), anyString());
    }

    @Test
    void stopExecution_blankOperatorRejectedBeforeAnyLookup() {
        assertThrows(IllegalArgumentException.class,
                () -> orchestrator.stopExecution(11L, null, null, false, " "));
        verify(recordMapper, never()).selectStopTargetById(anyLong());
    }

    @Test
    void stopExecution_byRecordId_stopsFlowOnceMarksWholeBatchAndClearsMap() {
        when(recordMapper.selectStopTargetById(11L)).thenReturn(liteTarget(11L, "batch-1",
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds("batch-1")).thenReturn(Arrays.asList(11L, 12L, 13L));
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        // 同批 N 行共享同一 flow，句柄可能只挂在其中一行上
        entry.executorMap.put(12L, flow);
        stubStopWrites("batch-1", 1);

        StopOutcome outcome = orchestrator.stopExecution(11L, null, null, false, "tester");

        assertEquals(StopOutcome.Status.INITIATED, outcome.getStatus());
        assertEquals("质控记录已中止", outcome.getMessage());
        assertEquals("batch-1", outcome.getBatchId());
        assertEquals(Arrays.asList(11L, 12L, 13L), outcome.getRecordIds());
        // flow 恰好停一次；批次全部行置 STOPPING；句柄不残留
        verify(flow, times(1)).stop();
        verify(recordMapper, times(3)).markStopInProgressClearEndTime(anyLong(),
                eq(ExecutionStatusEnum.STOPPING.getCode().intValue()), any(Instant.class), eq("tester"));
        assertTrue(entry.executorMap.isEmpty());
    }

    @Test
    void stopExecution_stopsFlowBeforeClearingExecutorMap_defect2() {
        when(recordMapper.selectStopTargetById(11L)).thenReturn(liteTarget(11L, "batch-1",
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds("batch-1")).thenReturn(Collections.singletonList(11L));
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        entry.executorMap.put(11L, flow);
        stubStopWrites("batch-1", 1);
        // 缺陷#2 根治点：停止回调在 flow.stop() 内从 executorMap 取 flow 解析阶段时间线，
        // 断言 stop 被调用那一刻句柄仍在 map 上（先停后清）——回调拿得到 flow 才有时间线
        AtomicBoolean flowVisibleAtStop = new AtomicBoolean(false);
        doAnswer(inv -> {
            flowVisibleAtStop.set(entry.executorMap.containsKey(11L));
            return null;
        }).when(flow).stop();

        orchestrator.stopExecution(11L, null, null, false, "tester");

        assertTrue(flowVisibleAtStop.get(), "flow.stop() 时执行器句柄必须仍在 map（先停后清）");
        assertTrue(entry.executorMap.isEmpty());
    }

    @Test
    void stopExecution_resolvesBatchAndTriggerRequestHandles() {
        when(recordMapper.selectStopTargetByBatchId("batch-2")).thenReturn(liteTarget(21L, "batch-2",
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectStopTargetByTriggerRequestId("req-3")).thenReturn(liteTarget(31L, "batch-3",
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds(anyString())).thenReturn(Collections.singletonList(21L));
        stubStopWrites("batch-2", 1);
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        entry.executorMap.put(21L, flow);

        assertEquals(StopOutcome.Status.INITIATED,
                orchestrator.stopExecution(null, "batch-2", null, false, "tester").getStatus());
        verify(recordMapper, never()).selectStopTargetById(anyLong());

        // 触发请求句柄寻址：同一受理的 N 行共享 trigger_request_id，任取一行定位批次
        when(recordMapper.selectBatchRowIds("batch-3")).thenReturn(Collections.singletonList(31L));
        entry.executorMap.put(31L, flow);
        StopOutcome byRequest = orchestrator.stopExecution(null, null, "req-3", false, "tester");
        assertEquals(StopOutcome.Status.INITIATED, byRequest.getStatus());
        assertEquals("batch-3", byRequest.getBatchId());
    }

    @Test
    void stopExecution_allRunningStopsCurrentRunningBatch_idleReportsNothingRunning() {
        // 单飞语义：executorMap 非空即当前唯一运行批次，任一行反查定位批次
        when(recordMapper.selectStopTargetById(anyLong())).thenReturn(liteTarget(11L, "batch-1",
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds("batch-1")).thenReturn(Arrays.asList(11L, 12L));
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        entry.executorMap.put(12L, flow);
        stubStopWrites("batch-1", 2);

        StopOutcome allRunning = orchestrator.stopExecution(null, null, null, true, "tester");
        assertEquals(StopOutcome.Status.INITIATED, allRunning.getStatus());
        assertEquals("batch-1", allRunning.getBatchId());

        // 全停且无运行：非故障语义 NOTHING_RUNNING，不触碰任何写路径
        entry.executorMap.clear();
        StopOutcome idle = orchestrator.stopExecution(null, null, null, true, "tester");
        assertEquals(StopOutcome.Status.NOTHING_RUNNING, idle.getStatus());
        assertNull(idle.getBatchId());
        verify(recordMapper, never()).terminateByBatchId(anyString(), anyInt(), anyString(), any(Instant.class), anyString());
    }

    @Test
    void stopExecution_unknownHandleReportsNotFound() {
        when(recordMapper.selectStopTargetById(99L)).thenReturn(null);
        when(recordMapper.selectStopTargetByBatchId("nope")).thenReturn(null);

        StopOutcome byRecord = orchestrator.stopExecution(99L, null, null, false, "tester");
        assertEquals(StopOutcome.Status.NOT_FOUND, byRecord.getStatus());
        assertEquals("质控记录不存在", byRecord.getMessage());
        StopOutcome byBatch = orchestrator.stopExecution(null, "nope", null, false, "tester");
        assertEquals(StopOutcome.Status.NOT_FOUND, byBatch.getStatus());
        assertEquals("批次不存在", byBatch.getMessage());
    }

    /**
     * 停止终态文案带操作者（缺陷 #3），且走 composer 的真实被停通道：
     * composer 把停止异常经 handle 转成 isException 结果对象完成 future（「流程被用户手动终止」原文案），
     * 编排器据此换算「流程被 {displayOperator} 手动终止」；执行失败同通道落库，不得被冒名改写。
     */
    @Test
    void stopExecution_stampsOperatorIntoStoppedTerminalViaComposerResultPath() {
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        stubIdleAndRunningFlow();
        when(composer.getRunningExecutor()).thenReturn(flow);
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        BatchResult accepted = orchestrator.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.REMOTE, "sdk");
        List<QcmRecord> inserted = captureInsertedBatch(1);
        long recordId = accepted.getRecordIds().get(0);
        String batchId = inserted.get(0).getBatchId();
        when(recordMapper.selectStopTargetById(recordId)).thenReturn(liteTarget(recordId, batchId,
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds(batchId)).thenReturn(Collections.singletonList(recordId));
        stubStopWrites(batchId, 1);
        // composer 真实行为：stop() 完成 future；此处让回调在 flow.stop() 内同步触发，
        // 同时验证暂存先于 stop 写入（回调读得到停止者）
        doAnswer(inv -> {
            ExecutorResultBase stopped = new ExecutorResultBase(false, true);
            stopped.setErrorMessage(QcmExecutionOrchestrator.COMPOSER_STOP_EVALUATION);
            stopped.setPhaseRecords(Collections.singletonList(
                    new PhaseExecutionRecord("p1", "阶段一", Instant.now(), Instant.now(), 10)));
            future.complete(stopped);
            return null;
        }).when(flow).stop();

        StopOutcome outcome = orchestrator.stopExecution(recordId, null, null, false, "scada@10.0.0.1:5025");

        assertEquals(StopOutcome.Status.INITIATED, outcome.getStatus());
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        // 第一次是启动前 RUNNING 标记，第二次是被停终态
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        QcmRecord terminal = captor.getAllValues().get(1);
        assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), terminal.getExecutionStatus());
        assertEquals("流程被 scada@10.0.0.1:5025 手动终止", terminal.getResultEvaluation());
        // 行内留痕矩阵 §7：updated_by 同落 displayOperator——创建期旧 updatedBy 不得经回调回写覆盖
        assertEquals("scada@10.0.0.1:5025", terminal.getUpdatedBy());
        // 消费完即清：同一批次无第二次停止者可读
        verify(recordMapper, times(1)).markStopInProgressClearEndTime(
                eq(recordId), anyInt(), any(Instant.class), eq("scada@10.0.0.1:5025"));
    }

    /**
     * 快照冻结晚于通用 update：冻结若仍写系统账号（SNAPSHOT_ACTOR），停止者 updated_by 会在
     * updateQcmRecord 之后被覆写回去（浏览器回归 2026-09-09 实证：result_evaluation 正确带操作者
     * 而 updated_by=qcm-orchestrator）。行内留痕矩阵 §7：停止行终态归属=操作者，须贯通冻结层。
     */
    @Test
    void stopExecution_freezeLayerKeepsStopOperatorAsUpdatedBy() {
        ResultSnapshotWriter realWriter = new ResultSnapshotWriter(recordMapper,
                mock(QcmRecordPhaseMapper.class), mock(QcmRecordKeyParamMapper.class),
                mock(QcmRecordPointMapper.class), core);
        QcmExecutionOrchestrator wired = new QcmExecutionOrchestrator(
                recordService, planMapper, recordMapper, core, realWriter, pairingService);
        wired.setFormatters(Collections.singletonList(formatter));

        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        stubIdleAndRunningFlow();
        when(composer.getRunningExecutor()).thenReturn(flow);
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        BatchResult accepted = wired.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.REMOTE, "sdk");
        List<QcmRecord> inserted = captureInsertedBatch(1);
        long recordId = accepted.getRecordIds().get(0);
        String batchId = inserted.get(0).getBatchId();
        when(recordMapper.selectStopTargetById(recordId)).thenReturn(liteTarget(recordId, batchId,
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds(batchId)).thenReturn(Collections.singletonList(recordId));
        stubStopWrites(batchId, 1);
        doAnswer(inv -> {
            ExecutorResultBase stopped = new ExecutorResultBase(false, true);
            stopped.setErrorMessage(QcmExecutionOrchestrator.COMPOSER_STOP_EVALUATION);
            future.complete(stopped);
            return null;
        }).when(flow).stop();

        wired.stopExecution(recordId, null, null, false, "scada@10.0.0.1:5025");

        ArgumentCaptor<QcmRecord> freezeCaptor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordMapper, times(1)).updateResultSnapshot(freezeCaptor.capture());
        assertEquals("scada@10.0.0.1:5025", freezeCaptor.getValue().getUpdatedBy());
    }

    /** 同通道的普通执行失败（errorMessage 非 composer 停止文案）不得被冒名成「被停」。 */
    @Test
    void stopExecution_genuineFailureNotRenamedByStagedOperator() {
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        stubIdleAndRunningFlow();
        when(composer.getRunningExecutor()).thenReturn(flow);
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        BatchResult accepted = orchestrator.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.REMOTE, "sdk");
        List<QcmRecord> inserted = captureInsertedBatch(1);
        long recordId = accepted.getRecordIds().get(0);
        String batchId = inserted.get(0).getBatchId();
        when(recordMapper.selectStopTargetById(recordId)).thenReturn(liteTarget(recordId, batchId,
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds(batchId)).thenReturn(Collections.singletonList(recordId));
        stubStopWrites(batchId, 1);
        doAnswer(inv -> {
            ExecutorResultBase failure = new ExecutorResultBase(false, true);
            failure.setErrorMessage("zero check aborted by device");
            future.complete(failure);
            return null;
        }).when(flow).stop();

        orchestrator.stopExecution(recordId, null, null, false, "tester");

        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        assertEquals("zero check aborted by device", captor.getAllValues().get(1).getResultEvaluation());
    }

    /**
     * 异常通道（future 以 ExecutorStoppedException 完成）同样带停止者留痕，
     * 且阶段时间线取自仍在 map 上的 flow（缺陷 #2 的回调侧证据）。
     */
    @Test
    void stopExecution_stoppedExceptionCallbackKeepsPhaseTimelineAndOperator() {
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        when(flow.getExecutorPhases()).thenReturn(Collections.singletonList(
                new PhaseInfo("p1", "阶段一", 10)));
        stubIdleAndRunningFlow();
        when(composer.getRunningExecutor()).thenReturn(flow);
        CompletableFuture<ExecutorResultBase> future = new CompletableFuture<>();
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        BatchResult accepted = orchestrator.triggerExecution(
                singleInstrumentRequest().build(), TriggerSource.REMOTE, "sdk");
        List<QcmRecord> inserted = captureInsertedBatch(1);
        long recordId = accepted.getRecordIds().get(0);
        String batchId = inserted.get(0).getBatchId();
        when(recordMapper.selectStopTargetById(recordId)).thenReturn(liteTarget(recordId, batchId,
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        when(recordMapper.selectBatchRowIds(batchId)).thenReturn(Collections.singletonList(recordId));
        stubStopWrites(batchId, 1);
        doAnswer(inv -> {
            future.completeExceptionally(new ExecutorStoppedException("ZeroCheckFlow", "SO2"));
            return null;
        }).when(flow).stop();

        orchestrator.stopExecution(recordId, null, null, false, "tester");

        ArgumentCaptor<ExecutorResultBase> stubCaptor = ArgumentCaptor.forClass(ExecutorResultBase.class);
        verify(formatter, times(1)).formatStub(any(), any(), stubCaptor.capture(), anyString(),
                anyLong());
        assertEquals("流程被 tester 手动终止", stubCaptor.getValue().getErrorMessage());
        assertEquals(1, stubCaptor.getValue().getPhaseRecords().size());
        ArgumentCaptor<QcmRecord> recordCaptor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(2)).updateQcmRecord(recordCaptor.capture());
        assertEquals("流程被 tester 手动终止", recordCaptor.getAllValues().get(1).getResultEvaluation());
        // 行内留痕矩阵 §7：异常通道同样 updated_by 落 displayOperator
        assertEquals("tester", recordCaptor.getAllValues().get(1).getUpdatedBy());
    }

    /** 未受理的停止（守卫 0 行=回调已先行收敛）不残留停止者暂存：后续终态文案不得再被改写。 */
    @Test
    void stopExecution_rejectedStopDoesNotLeaveStagedOperator() {
        when(recordMapper.selectStopTargetById(51L)).thenReturn(liteTarget(51L, "batch-51",
                ExecutionStatusEnum.FAILED.getCode().intValue()));
        when(recordMapper.selectBatchRowIds("batch-51")).thenReturn(Collections.singletonList(51L));
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        entry.executorMap.put(51L, flow);
        stubStopWrites("batch-51", 0);

        StopOutcome outcome = orchestrator.stopExecution(51L, null, null, false, "late-comer");

        assertEquals(StopOutcome.Status.ALREADY_SETTLED, outcome.getStatus());
        assertEquals("批次已结束，无需中止", outcome.getMessage());
        verify(flow, times(1)).stop();
        verify(recordMapper, never()).terminateByBatchId(anyString(), anyInt(), anyString(), any(Instant.class), anyString());
        verify(recordMapper, never()).terminateById(anyLong(), anyInt(), anyString(), any(Instant.class), anyString());
    }

    /** 无 batch_id 的历史行 + 运行 flow：停止照常受理，updated_by 仍留操作者（暂存槽位跳过，无 null key）。 */
    @Test
    void stopExecution_legacyRowWithoutBatchIdStillInitiates() {
        when(recordMapper.selectStopTargetById(71L)).thenReturn(liteTarget(71L, null,
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        AbstractCalibrationFlow flow = mock(AbstractCalibrationFlow.class);
        entry.executorMap.put(71L, flow);
        when(recordMapper.markStopInProgressClearEndTime(eq(71L), anyInt(), any(Instant.class), eq("tester")))
                .thenReturn(1);

        StopOutcome outcome = orchestrator.stopExecution(71L, null, null, false, "tester");

        assertEquals(StopOutcome.Status.INITIATED, outcome.getStatus());
        assertNull(outcome.getBatchId());
        verify(flow, times(1)).stop();
        verify(recordMapper).markStopInProgressClearEndTime(eq(71L),
                eq(ExecutionStatusEnum.STOPPING.getCode().intValue()), any(Instant.class), eq("tester"));
        verify(recordMapper, never()).terminateById(anyLong(), anyInt(), anyString(), any(Instant.class), anyString());
    }

    @Test
    void runningBatchId_resolvesRunningBatchOrNullWhenIdle() {
        assertNull(orchestrator.runningBatchId());
        when(recordMapper.selectStopTargetById(anyLong())).thenReturn(liteTarget(11L, "batch-1",
                ExecutionStatusEnum.RUNNING.getCode().intValue()));
        entry.executorMap.put(11L, mock(AbstractCalibrationFlow.class));
        assertEquals("batch-1", orchestrator.runningBatchId());
    }

    /** 运行中批次行不存在属执行状态自洽被破坏：硬抛暴露，不以「无运行」掩盖。 */
    @Test
    void runningBatchId_missingRowForRunningFlowThrows() {
        when(recordMapper.selectStopTargetById(anyLong())).thenReturn(null);
        entry.executorMap.put(11L, mock(AbstractCalibrationFlow.class));
        assertThrows(IllegalStateException.class, () -> orchestrator.runningBatchId());
    }

    // ---------- 同日优先级让位留痕（03 设计 §7.3，验收 F1/F2 台账形状） ----------

    @Test
    void skipExecution_spanWritesSingleSkippedRecord() {
        QcExecutionRequest req = QcExecutionRequest.builder()
                .planId(30L)
                .qcType("span_check")
                .instruments(Collections.singletonList("SO2"))
                .build();

        orchestrator.skipExecution(req, "周核查-SO2-跨度");

        List<QcmRecord> inserted = captureInsertedBatch(1);
        QcmRecord row = inserted.get(0);
        assertEquals(Long.valueOf(30L), row.getPlanId());
        assertEquals(TriggerSource.SCHEDULED.getCode(), row.getTaskType());
        assertEquals("system", row.getTriggerUser());
        assertEquals(ParameterEnum.SO2.getCode(), row.getParameter());
        // 终态留痕（受理批次 → SKIPPED）
        ArgumentCaptor<QcmRecord> updated = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService).updateQcmRecord(updated.capture());
        QcmRecord marked = updated.getValue();
        assertEquals(ExecutionStatusEnum.SKIPPED.getCode().intValue(), marked.getExecutionStatus().intValue());
        assertEquals("SUPPRESSED_BY_PRIORITY", marked.getFailureReason());
        assertNotNull(marked.getEndTime());
        assertTrue(marked.getResultEvaluation().contains("周核查-SO2-跨度"), marked.getResultEvaluation());
        // 让位=不调 composer：不查忙、不启动 flow
        verify(composer, never()).isRunning();
        verify(composer, never()).execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class));
    }

    @Test
    void skipExecution_multiZeroWritesRowShapeRecords() {
        // multi_zero 台账形状 = N 条（parameter=各气）；让位路径不经过执行器类型闸，composer 未接线亦可留痕
        QcExecutionRequest req = QcExecutionRequest.builder()
                .planId(31L)
                .qcType("multi_zero_check")
                .instruments(Arrays.asList("SO2", "NO2"))
                .build();

        orchestrator.skipExecution(req, "周核查-四气-零点");

        List<QcmRecord> inserted = captureInsertedBatch(2);
        assertEquals(ParameterEnum.SO2.getCode(), inserted.get(0).getParameter());
        assertEquals(ParameterEnum.NO2.getCode(), inserted.get(1).getParameter());
        assertEquals(inserted.get(0).getBatchId(), inserted.get(1).getBatchId());
        verify(recordService, times(2)).updateQcmRecord(any(QcmRecord.class));
        verify(composer, never()).isRunning();
    }

    // ---------- 只检查三分支装配与记录码显式映射 ----------

    @Test
    void buildFlowParams_existingEightTypes_byteIdentical() {
        // 既有八类型产物一字不动（AC1-03 既有行为零变化）：同一份满配请求逐类型断言「键集合 + 每键取值」
        QcExecutionRequest req = QcExecutionRequest.builder().instruments(Arrays.asList("SO2", "CO"))
                .durationOverrides(Collections.singletonMap("commandDelaySeconds", 3)).concentrationPpb(new BigDecimal("500"))
                .calibrationPolicy("CALIBRATE_LOW_DRIFT").flowRateLpm(new BigDecimal("4.5")).pointPercents(Arrays.asList(20f, 40f)).build();

        Map<String, Object> zero = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.ZERO_CHECK);
        assertEquals(new HashSet<>(Arrays.asList("spanConcentrationPpb", "commandDelaySeconds", "calibrationPolicy", "flowRateLpm")), zero.keySet());
        assertEquals(0f, zero.get("spanConcentrationPpb"));
        assertEquals(3, zero.get("commandDelaySeconds"));
        assertEquals("CALIBRATE_LOW_DRIFT", zero.get("calibrationPolicy"));
        assertEquals(4.5f, zero.get("flowRateLpm"));

        Map<String, Object> span = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.SPAN_CHECK);
        assertEquals(new HashSet<>(Arrays.asList("spanConcentrationPpb", "commandDelaySeconds", "calibrationPolicy", "flowRateLpm")), span.keySet());
        assertEquals(500f, span.get("spanConcentrationPpb"));
        assertEquals(3, span.get("commandDelaySeconds"));
        assertEquals("CALIBRATE_LOW_DRIFT", span.get("calibrationPolicy"));
        assertEquals(4.5f, span.get("flowRateLpm"));

        Map<String, Object> audit = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.AUDIT_SPAN_CHECK);
        assertEquals(new HashSet<>(Arrays.asList("spanConcentrationPpb", "commandDelaySeconds", "flowRateLpm")), audit.keySet());
        assertEquals(500f, audit.get("spanConcentrationPpb"));
        assertEquals(3, audit.get("commandDelaySeconds"));
        assertEquals(4.5f, audit.get("flowRateLpm"));

        Map<String, Object> multiZero = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.MULTI_ZERO_CHECK);
        assertEquals(new HashSet<>(Arrays.asList("instruments", "spanConcentrationPpb", "commandDelaySeconds", "calibrationPolicy", "flowRateLpm")), multiZero.keySet());
        assertEquals(Arrays.asList("so2", "co"), multiZero.get("instruments"));
        assertEquals(0f, multiZero.get("spanConcentrationPpb"));
        assertEquals(3, multiZero.get("commandDelaySeconds"));
        assertEquals("CALIBRATE_LOW_DRIFT", multiZero.get("calibrationPolicy"));
        assertEquals(4.5f, multiZero.get("flowRateLpm"));

        Map<String, Object> multi = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.MULTI_CHECK);
        assertEquals(new HashSet<>(Arrays.asList("commandDelaySeconds", "multiPointPercents", "flowRateLpm")), multi.keySet());
        assertEquals(3, multi.get("commandDelaySeconds"));
        assertSame(req.getPointPercents(), multi.get("multiPointPercents"));
        assertEquals(4.5f, multi.get("flowRateLpm"));

        Map<String, Object> precision = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.PRECISION_CHECK);
        assertEquals(new HashSet<>(Arrays.asList("commandDelaySeconds", "flowRateLpm")), precision.keySet());
        assertEquals(3, precision.get("commandDelaySeconds"));
        assertEquals(4.5f, precision.get("flowRateLpm"));

        Map<String, Object> accuracy = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.ACCURACY_CHECK);
        assertEquals(new HashSet<>(Arrays.asList("commandDelaySeconds", "accuracyPointPercents", "flowRateLpm")), accuracy.keySet());
        assertEquals(3, accuracy.get("commandDelaySeconds"));
        assertSame(req.getPointPercents(), accuracy.get("accuracyPointPercents"));
        assertEquals(4.5f, accuracy.get("flowRateLpm"));

        Map<String, Object> conversion = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.CONVERSION_CHECK);
        assertEquals(new HashSet<>(Arrays.asList("commandDelaySeconds", "flowRateLpm")), conversion.keySet());
        assertEquals(3, conversion.get("commandDelaySeconds"));
        assertEquals(4.5f, conversion.get("flowRateLpm"));

        // 跨度分支无浓度取 FlowDefaults 缺省（旧调度入参无浓度的固定浓度语义）：SO2=400f 与 CO=40000f
        // 两者不等，分别取值断言
        Map<String, Object> spanNoConcSo2 = QcmExecutionOrchestrator.buildFlowParams(
                QcExecutionRequest.builder().instruments(Collections.singletonList("SO2")).build(), QualityControlTypeEnum.SPAN_CHECK);
        assertEquals(FlowDefaults.DEFAULT_SPAN_CONCENTRATION_PPB, spanNoConcSo2.get("spanConcentrationPpb"));
        Map<String, Object> spanNoConcCo = QcmExecutionOrchestrator.buildFlowParams(
                QcExecutionRequest.builder().instruments(Collections.singletonList("CO")).build(), QualityControlTypeEnum.SPAN_CHECK);
        assertEquals(FlowDefaults.DEFAULT_SPAN_CONCENTRATION_PPB_CO, spanNoConcCo.get("spanConcentrationPpb"));
    }

    @Test
    void spanCheckOnly_putsPlanConcentration_andNeverPolicy() {
        QcExecutionRequest req = QcExecutionRequest.builder().qcType("span_check_only").instruments(Arrays.asList("SO2"))
                .concentrationPpb(new BigDecimal("500")).calibrationPolicy("CALIBRATE_LOW_DRIFT").build();
        Map<String, Object> p = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.SPAN_CHECK_ONLY);
        assertEquals(500f, p.get("spanConcentrationPpb"));
        assertFalse(p.containsKey("calibrationPolicy"), "只检查类型不落策略键");
    }

    @Test
    void zeroCheckOnly_sameAsZeroCheckExceptPolicy() {
        QcExecutionRequest req = QcExecutionRequest.builder().qcType("zero_check_only").instruments(Arrays.asList("SO2"))
                .durationOverrides(Collections.singletonMap("zeroGasOpenDelaySeconds", 5)).build();
        Map<String, Object> flowParams = QcmExecutionOrchestrator.buildFlowParams(req, QualityControlTypeEnum.ZERO_CHECK_ONLY);
        assertEquals(0f, flowParams.get("spanConcentrationPpb"));
        assertEquals(5, flowParams.get("zeroGasOpenDelaySeconds"));
        assertFalse(flowParams.containsKey("calibrationPolicy"),
                "只检查类型不带校准策略（composer 对该组合直接拒绝）");
    }

    @Test
    void multiZeroCheckOnly_sameParamsAsMultiZeroCheck() {
        QcExecutionRequest.QcExecutionRequestBuilder b = QcExecutionRequest.builder().instruments(Arrays.asList("SO2", "CO"));
        Map<String, Object> a = QcmExecutionOrchestrator.buildFlowParams(b.qcType("multi_zero_check_only").build(), QualityControlTypeEnum.MULTI_ZERO_CHECK_ONLY);
        Map<String, Object> e = QcmExecutionOrchestrator.buildFlowParams(b.qcType("multi_zero_check").build(), QualityControlTypeEnum.MULTI_ZERO_CHECK);
        assertEquals(Arrays.asList("so2", "co"), a.get("instruments"));
        assertEquals(0f, a.get("spanConcentrationPpb"));
        assertEquals(5f, a.get("flowRateLpm"));
        assertEquals(e, a, "只检查多仪器与多仪器检查同参（入参均不带策略）");
    }

    @Test
    void recordCode_checkOnlyTypesMapped() {
        stubIdleAndRunningFlow();
        orchestrator.triggerExecution(QcExecutionRequest.builder().qcType("span_check_only")
                .instruments(Arrays.asList("SO2")).planSnapshotJson("{}").build(), TriggerSource.SCHEDULED, "system");
        QcmRecord span = captureInsertedBatch(1).get(0);
        assertEquals("9", span.getQualityControlType());
        assertEquals("air.monitor.calibration.span_check_only", span.getFlowType());

        orchestrator.triggerExecution(QcExecutionRequest.builder().qcType("multi_zero_check_only")
                .instruments(Arrays.asList("SO2", "CO")).planSnapshotJson("{}").build(), TriggerSource.SCHEDULED, "system");
        // 第二批从累计第 2 次插入取回（captureInsertedBatch 的 times(1) 语义只覆盖第一批）
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QcmRecord>> batches = ArgumentCaptor.forClass((Class) List.class);
        verify(recordService, times(2)).insertQcmRecordBatch(batches.capture());
        List<QcmRecord> rows = batches.getAllValues().get(1);
        for (QcmRecord r : rows) {
            assertEquals("8", r.getQualityControlType(), "多仪器只检查台账行落零点族只检查码 8");
            assertEquals("air.monitor.calibration.multi_zero_check_only", r.getFlowType());
        }
        verify(composer).execute(eq(ExecutorType.getEnum("air.monitor.calibration.multi_zero_check_only")),
                eq("so2"), any(), any());

        // 零点只检查（单气）：行落自身码 "8"（与多仪器只检查行同码，同零点报表配对域）
        orchestrator.triggerExecution(QcExecutionRequest.builder().qcType("zero_check_only")
                .instruments(Arrays.asList("SO2")).planSnapshotJson("{}").build(), TriggerSource.SCHEDULED, "system");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<QcmRecord>> thirdBatch = ArgumentCaptor.forClass((Class) List.class);
        verify(recordService, times(3)).insertQcmRecordBatch(thirdBatch.capture());
        for (QcmRecord r : thirdBatch.getAllValues().get(2)) {
            assertEquals("8", r.getQualityControlType(), "零点只检查台账行落自身码 8");
            assertEquals("air.monitor.calibration.zero_check_only", r.getFlowType());
        }
    }

    // ---------- 跨度触发前零点漂移解析：人工录入 > 同日配对 > 无（配对查询失败=触发失败不降级） ----------

    @Test
    void spanTrigger_pairedZero_flowParamsCarryPpbAndSource_logParamsCarryRecordAndMinute() {
        CompletableFuture<ExecutorResultBase> future = stubIdleAndRunningFlow();
        when(pairingService.findZeroBefore(eq("1"), any())).thenReturn(Optional.of(
                new ZeroRecordPairingService.ZeroPairing(101L, 0.35f, Instant.parse("2026-12-07T00:05:00Z"), false, true)));
        orchestrator.triggerExecution(spanReq("SO2"), TriggerSource.SCHEDULED, "system");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> fp = ArgumentCaptor.forClass((Class) Map.class);
        verify(composer).execute(eq(ExecutorType.getEnum("air.monitor.calibration.span_check")), eq("so2"), fp.capture(), any(ReadingSourceResolver.class));
        assertEquals(0.35f, fp.getValue().get("zeroResponsePpb"));
        assertEquals("PAIRED", fp.getValue().get("zeroResponseSource"));
        captureInsertedBatch(1);
        future.complete(new CheckResult(CheckStatus.PASS, 1.2f));
        ArgumentCaptor<Map<String, Object>> logParams = captureLogParams();
        assertEquals(101L, logParams.getValue().get("zeroRecordId"));
        assertEquals(0.35f, logParams.getValue().get("zeroResponsePpb"));
        assertEquals("2026-12-07T00:05:00Z", logParams.getValue().get("zeroResponseMinute"), "Instant 不进 execution_log 的标量白名单，落 ISO 串");
        assertEquals("PAIRED", logParams.getValue().get("zeroResponseSource"));
    }

    @Test
    void spanTrigger_manualValue_skipsPairing_sourceManual() {
        CompletableFuture<ExecutorResultBase> future = stubIdleAndRunningFlow();
        QcExecutionRequest req = QcExecutionRequest.builder().qcType("span_check").instruments(Collections.singletonList("SO2"))
                .concentrationPpb(new BigDecimal("400")).zeroResponseManualPpb(new BigDecimal("0.5")).planSnapshotJson("{}").build();
        orchestrator.triggerExecution(req, TriggerSource.MANUAL, "admin");
        verify(pairingService, never()).findZeroBefore(anyString(), any());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> fp = ArgumentCaptor.forClass((Class) Map.class);
        verify(composer).execute(any(ExecutorType.class), anyString(), fp.capture(), any(ReadingSourceResolver.class));
        assertEquals(0.5f, fp.getValue().get("zeroResponsePpb"));
        assertEquals("MANUAL", fp.getValue().get("zeroResponseSource"));
        future.complete(new CheckResult(CheckStatus.PASS, 1.2f));
        assertNull(captureLogParams().getValue().get("zeroRecordId"), "MANUAL 无历史零点记录可溯源，不落记录 id 键");
    }

    @Test
    void spanTrigger_noPairing_noZeroKeys_spanOnly() {
        stubIdleAndRunningFlow();
        when(pairingService.findZeroBefore(anyString(), any())).thenReturn(Optional.empty());
        orchestrator.triggerExecution(spanReq("SO2"), TriggerSource.SCHEDULED, "system");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> fp = ArgumentCaptor.forClass((Class) Map.class);
        verify(composer).execute(any(ExecutorType.class), anyString(), fp.capture(), any(ReadingSourceResolver.class));
        assertFalse(fp.getValue().containsKey("zeroResponsePpb"));
        assertFalse(fp.getValue().containsKey("zeroResponseSource"));
    }

    @Test
    void spanTrigger_pairingQueryThrows_failsWithoutComposerCall() {
        stubIdleAndRunningFlow();
        when(pairingService.findZeroBefore(anyString(), any())).thenThrow(new IllegalStateException("db down"));
        BatchResult result = orchestrator.triggerExecution(spanReq("SO2"), TriggerSource.SCHEDULED, "system");
        verify(composer, never()).execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class));
        captureInsertedBatch(1);
        // 失败文案落 result_evaluation（人读消息）；execution_log 走 formatStub 的 JSON，mock 下为 "{}"。
        // markBatch(RUNNING) 与桩终态改写同一记录引用，argThat 会双命中——沿本类惯例按序取末次调用
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(2)).updateQcmRecord(captor.capture());
        QcmRecord terminal = captor.getAllValues().get(1);
        assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), terminal.getExecutionStatus());
        assertTrue(terminal.getResultEvaluation().contains("零点漂移解析失败"),
                "失败原因须整批留痕（「查不了」不当「没有」）：" + terminal.getResultEvaluation());
        assertTrue(terminal.getResultEvaluation().contains("db down"));
        assertEquals(BatchResult.Status.ACCEPTED, result.getStatus(), "与启动失败同构：整批已落 FAILED 终态，不向调用方重抛");
    }

    @Test
    void nonSpanTrigger_neverCallsPairing() {
        stubIdleAndRunningFlow();
        orchestrator.triggerExecution(zeroReq("SO2"), TriggerSource.SCHEDULED, "system");
        verify(pairingService, never()).findZeroBefore(anyString(), any());
    }

    // ---------- 跨度漂移五列快照装配：判定零点响应值非数值=数据破坏硬抛（不静默冻 NULL） ----------

    /** 判定 zeroResponsePpb 非 Number（composer 契约破坏/日志被外部改坏）→ 硬抛含键名，
     * 不静默冻 NULL——NULL 快照会让产出行带 SPAN_MINUS_ZERO 公式却无零点响应值，漂移口径说不清。 */
    @Test
    void spanZeroSnapshot_badPpbType_hardFailsWithKeyName() {
        String logJson = "{\"params\":{\"zeroRecordId\":101,"
                + "\"zeroResponseMinute\":\"2026-12-07T00:05:00Z\",\"zeroResponseSource\":\"PAIRED\"},"
                + "\"result\":{\"driftFormula\":\"SPAN_MINUS_ZERO\",\"zeroResponsePpb\":\"0.35\"}}";
        QcmRecord record = new QcmRecord();
        record.setId(9L);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> orchestrator.freezeSnapshotFromLog(record, logJson, QualityControlTypeEnum.SPAN_CHECK, 1L, "system"));
        assertTrue(ex.getMessage().contains("zeroResponsePpb"), "异常含键名：" + ex.getMessage());
        verify(snapshotWriter, never()).freezeResultSnapshot(anyLong(), anyString(), any(Map.class),
                any(List.class), any(List.class), isNull(), isNull(), anyLong(),
                anyString(), any(), isNull());
    }

    /** 对照：数值型 zeroResponsePpb 照常冻结（同链路 deviceValueMinute 坏值/系数非 List 硬抛的对称面）。 */
    @Test
    @SuppressWarnings("unchecked")
    void spanZeroSnapshot_numericPpb_frozenWithComposerValue() {
        String logJson = "{\"params\":{\"zeroRecordId\":101,"
                + "\"zeroResponseMinute\":\"2026-12-07T00:05:00Z\",\"zeroResponseSource\":\"PAIRED\"},"
                + "\"result\":{\"driftFormula\":\"SPAN_MINUS_ZERO\",\"zeroResponsePpb\":0.35}}";
        QcmRecord record = new QcmRecord();
        record.setId(9L);
        record.setParameter("1");
        orchestrator.freezeSnapshotFromLog(record, logJson, QualityControlTypeEnum.SPAN_CHECK, 1L, "system");
        org.mockito.ArgumentCaptor<ResultSnapshotWriter.SpanZeroSnapshot> z =
                org.mockito.ArgumentCaptor.forClass(ResultSnapshotWriter.SpanZeroSnapshot.class);
        verify(snapshotWriter).freezeResultSnapshot(eq(9L), eq("air.monitor.calibration.span_check"),
                any(Map.class), any(List.class), any(List.class), isNull(), isNull(), eq(1L),
                eq("1"), eq("system"), z.capture());
        assertEquals(new BigDecimal("0.35"), z.getValue().getZeroResponsePpb());
        assertEquals(Instant.parse("2026-12-07T00:05:00Z"), z.getValue().getZeroResponseMinute());
        assertEquals(101L, z.getValue().getZeroRecordId());
        assertEquals("PAIRED", z.getValue().getZeroResponseSource());
    }
}
