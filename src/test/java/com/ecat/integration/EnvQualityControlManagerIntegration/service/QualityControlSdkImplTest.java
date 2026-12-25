package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AccuracyParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AuditSpanParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ConversionParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.DailySchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.IntervalSchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiPointParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MonthlySchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiZeroParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.OnceSchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.PrecisionParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ResultFilter;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkBatchState;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkCalibrationPolicy;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDeviceCoefficient;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkFailureDetail;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDurationKey;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkExecutionResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkExecutionStatus;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkInstrument;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkOperator;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkOperatorSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkPlanFilter;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkPlanRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkPlanSetting;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkPlanStatus;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcType;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkReason;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkRecordDetail;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkResultQuery;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkRunningExecution;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkSameDayPriority;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkScheduleType;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStopReply;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStopRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTriggerReply;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTriggerRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SpanParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.WeeklySchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto.PlanSaveDto;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmPlan;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordKeyParam;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPhase;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPoint;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmPlanMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordKeyParamMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPhaseMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.schedule.QcmPlanScheduler;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.QcExecutionRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.StopOutcome;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.impl.QcmPlanServiceImpl;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 对外 SDK 实现确定性用例：mock 编排器/记录服务/mapper，校验器用真实实例
 * （证明 FR-03-17 复用：拒绝口径与计划保存同源）。
 *
 * @author coffee
 */
class QualityControlSdkImplTest {

    private QcmExecutionOrchestrator orchestrator;
    private IQcmRecordService recordService;
    private QcmRecordMapper recordMapper;
    private QcmRecordPhaseMapper phaseMapper;
    private QcmRecordKeyParamMapper keyParamMapper;
    private QcmRecordPointMapper pointMapper;
    private IQcmPlanService planService;
    private QualityControlSdkImpl sdk;

    @BeforeEach
    void setUp() {
        orchestrator = mock(QcmExecutionOrchestrator.class);
        recordService = mock(IQcmRecordService.class);
        recordMapper = mock(QcmRecordMapper.class);
        phaseMapper = mock(QcmRecordPhaseMapper.class);
        keyParamMapper = mock(QcmRecordKeyParamMapper.class);
        pointMapper = mock(QcmRecordPointMapper.class);
        planService = mock(IQcmPlanService.class);
        sdk = new QualityControlSdkImpl(orchestrator, recordService, recordMapper,
                new PlanParamValidator(), phaseMapper, keyParamMapper, pointMapper, planService);
    }

    private static SdkOperator sdkLocalOperator(String name) {
        return SdkOperator.builder().sourceType(SdkOperatorSource.SDK_LOCAL).name(name).build();
    }

    private static SdkTriggerRequest spanRequestWithOperator(SdkOperator operator) {
        return SdkTriggerRequest.builder()
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .concentrationPpb(BigDecimal.valueOf(400))
                .operator(operator)
                .allowQueue(false)
                .build();
    }

    private static SdkTriggerRequest validSpanRequest() {
        return spanRequestWithOperator(sdkLocalOperator("lims-system"));
    }

    /** 拒绝留痕桩：persistRejectedBatch 返回带批次标识的 REJECTED_PRE_TRIGGER（模拟编排器建行回执）。 */
    private void stubRejectedTrace() {
        when(orchestrator.persistRejectedBatch(any(), any(), anyString(), anyString(), anyString()))
                .thenAnswer(inv -> BatchResult.rejectedPreTrigger("batch-reject",
                        Collections.singletonList(91L), "req-reject", inv.getArgument(3, String.class)));
    }

    /** 生产存储形态的记录行夹具：parameter/quality_control_type 均落数字码（"1"=SO2/span_check），
     *  与编排器 buildRecords 落库一致——两列 NOT NULL，真实行不会有空值。 */
    private static QcmRecord record(long id, int status) {
        QcmRecord record = new QcmRecord();
        record.setId(id);
        record.setBatchId("batch-x");
        record.setParameter("1");
        record.setQualityControlType("1");
        record.setExecutionStatus(status);
        record.setStartTime(Instant.now());
        return record;
    }

    /** 经编排器第三参（triggerUser=displayOperator）观测来源拼平结果；同用例多次触发取末次捕获。 */
    private String triggerAndCaptureTriggerUser(SdkOperator operator) {
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.REMOTE), anyString()))
                .thenReturn(BatchResult.accepted("batch-op", Collections.singletonList(11L)));
        sdk.trigger(spanRequestWithOperator(operator));
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(orchestrator, atLeastOnce()).triggerExecution(any(), eq(TriggerSource.REMOTE), captor.capture());
        return captor.getValue();
    }

    @Test
    void triggerAcceptedPassesThroughBatchIdAndRecordIds() {
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.REMOTE), eq("lims-system")))
                .thenReturn(BatchResult.accepted("batch-1", Arrays.asList(11L, 12L)));

        SdkTriggerReply reply = sdk.trigger(validSpanRequest());

        assertTrue(reply.isAccepted());
        assertEquals("batch-1", reply.getBatchId());
        assertEquals(Arrays.asList(11L, 12L), reply.getRecordIds());
        // R5：受理也显式给 reason，消除 accepted/reason 双通道歧义
        assertEquals(SdkReason.ACCEPTED, reply.getReason());
    }

    @Test
    void triggerAssemblesRemoteRequestWithSelfDescribingSnapshot() {
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.REMOTE), eq("lims-system")))
                .thenReturn(BatchResult.accepted("batch-1", Collections.singletonList(11L)));

        sdk.trigger(validSpanRequest());

        ArgumentCaptor<QcExecutionRequest> captor = ArgumentCaptor.forClass(QcExecutionRequest.class);
        verify(orchestrator).triggerExecution(captor.capture(), eq(TriggerSource.REMOTE), eq("lims-system"));
        QcExecutionRequest req = captor.getValue();
        assertNull(req.getPlanId());
        assertEquals("span_check", req.getQcType());
        assertEquals(Collections.singletonList("SO2"), req.getInstruments());
        assertEquals(0, BigDecimal.valueOf(400).compareTo(req.getConcentrationPpb()));
        assertNotNull(req.getPlanSnapshotJson());
        // 快照带操作者结构化留痕（来源契约 §6）：形态/标识原样进快照，拼平结果只落 trigger_user 列
        Map<String, Object> snapshot = JsonUtils.parseMap(req.getPlanSnapshotJson(), String.class, Object.class);
        assertEquals("REMOTE_SDK", snapshot.get("source"));
        @SuppressWarnings("unchecked")
        Map<String, Object> operatorSnapshot = (Map<String, Object>) snapshot.get("operator");
        assertEquals("SDK_LOCAL", operatorSnapshot.get("sourceType"));
        assertEquals("lims-system", operatorSnapshot.get("name"));
        assertNull(operatorSnapshot.get("ip"));
        assertNull(operatorSnapshot.get("port"));
    }

    @Test
    void triggerSnapshotKeepsPlatformOperatorNetworkFields() {
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.REMOTE), eq("scada@10.0.0.1:5025")))
                .thenReturn(BatchResult.accepted("batch-1", Collections.singletonList(11L)));

        sdk.trigger(spanRequestWithOperator(SdkOperator.builder()
                .sourceType(SdkOperatorSource.PLATFORM).name("scada").ip("10.0.0.1").port(5025).build()));

        ArgumentCaptor<QcExecutionRequest> captor = ArgumentCaptor.forClass(QcExecutionRequest.class);
        verify(orchestrator).triggerExecution(captor.capture(), eq(TriggerSource.REMOTE), eq("scada@10.0.0.1:5025"));
        Map<String, Object> snapshot =
                JsonUtils.parseMap(captor.getValue().getPlanSnapshotJson(), String.class, Object.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> operatorSnapshot = (Map<String, Object>) snapshot.get("operator");
        assertEquals("PLATFORM", operatorSnapshot.get("sourceType"));
        assertEquals("scada", operatorSnapshot.get("name"));
        assertEquals("10.0.0.1", operatorSnapshot.get("ip"));
        assertEquals(5025, operatorSnapshot.get("port"));
    }

    @Test
    void displayOperatorFlattenedPerOperatorForm() {
        // PLATFORM：name@ip[:port]
        assertEquals("scada@10.0.0.1:5025", triggerAndCaptureTriggerUser(SdkOperator.builder()
                .sourceType(SdkOperatorSource.PLATFORM).name("scada").ip("10.0.0.1").port(5025).build()));
        assertEquals("scada@10.0.0.1", triggerAndCaptureTriggerUser(SdkOperator.builder()
                .sourceType(SdkOperatorSource.PLATFORM).name("scada").ip("10.0.0.1").build()));
        // PLATFORM 缺 ip：退化为仅 name（网络边界漏填不伪造对端）
        assertEquals("scada", triggerAndCaptureTriggerUser(SdkOperator.builder()
                .sourceType(SdkOperatorSource.PLATFORM).name("scada").build()));
        // 其余形态：仅 name
        assertEquals("system", triggerAndCaptureTriggerUser(SdkOperator.builder()
                .sourceType(SdkOperatorSource.SCHEDULE).name("system").build()));
        assertEquals("adm_user", triggerAndCaptureTriggerUser(SdkOperator.builder()
                .sourceType(SdkOperatorSource.REST_USER).name("adm_user").build()));
        assertEquals("lims-system", triggerAndCaptureTriggerUser(sdkLocalOperator("lims-system")));
    }

    @Test
    void triggerWithAllowQueueRejectedButTracedWhenParamsComplete() {
        stubRejectedTrace();
        SdkTriggerRequest request = SdkTriggerRequest.builder()
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .concentrationPpb(BigDecimal.valueOf(400))
                .operator(sdkLocalOperator("lims-system"))
                .allowQueue(true)
                .build();

        SdkTriggerReply reply = sdk.trigger(request);

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.QUEUE_NOT_SUPPORTED, reply.getReason());
        // 回执不哑拒：批次标识随留痕行回带
        assertEquals("batch-reject", reply.getBatchId());
        assertEquals(Collections.singletonList(91L), reply.getRecordIds());
        assertEquals("req-reject", reply.getTriggerRequestId());
        // 触发前拒绝不经互斥闸路径，走留痕建行；落库 failure_reason 用枚举名（落库值集词汇）
        verify(orchestrator, never()).triggerExecution(any(), any(), any());
        verify(orchestrator).persistRejectedBatch(any(), eq(TriggerSource.REMOTE), eq("lims-system"),
                eq(SdkReason.QUEUE_NOT_SUPPORTED.name()), anyString());
    }

    @Test
    void triggerWithOperatorMissingRejectedInvalidParamWithoutTrace() {
        SdkTriggerReply nullOperator = sdk.trigger(spanRequestWithOperator(null));

        assertFalse(nullOperator.isAccepted());
        assertEquals(SdkReason.INVALID_PARAM, nullOperator.getReason());
        assertTrue(nullOperator.getMessage().contains("operator"));
        assertNull(nullOperator.getBatchId());
        verify(orchestrator, never()).triggerExecution(any(), any(), any());

        SdkTriggerReply blankName = sdk.trigger(spanRequestWithOperator(sdkLocalOperator("  ")));

        assertFalse(blankName.isAccepted());
        assertEquals(SdkReason.INVALID_PARAM, blankName.getReason());
        verify(orchestrator, never()).triggerExecution(any(), any(), any());
        // 无来源的触发尝试不可归属（trigger_user NOT NULL 不塞假值）：不留痕
        verify(orchestrator, never()).persistRejectedBatch(any(), any(), any(), any(), any());
    }

    @Test
    void triggerWithMissingConcentrationRejectedBySharedValidatorRulesAndTraced() {
        stubRejectedTrace();
        // span_check 必填标气浓度（与计划保存同一校验器，FR-03-17）；qcType/instruments 可解析 → 建行留痕
        SdkTriggerReply reply = sdk.trigger(SdkTriggerRequest.builder()
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .operator(sdkLocalOperator("lims-system"))
                .allowQueue(false)
                .build());

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.INVALID_PARAM, reply.getReason());
        assertTrue(reply.getMessage().contains("标气浓度"));
        assertEquals("batch-reject", reply.getBatchId());
        verify(orchestrator).persistRejectedBatch(any(), eq(TriggerSource.REMOTE), eq("lims-system"),
                eq(SdkReason.INVALID_PARAM.name()), anyString());
        verify(orchestrator, never()).triggerExecution(any(), any(), any());
    }

    @Test
    void triggerWithIncompleteParamsRejectedWithoutTrace() {
        // 残缺请求（§7 边界1）：五个 NOT NULL 业务列填不出，reply 拒绝不建行。
        // 类型/仪器词汇已闭域（未知词汇在调用方编译期即不可表达），残缺只剩字段缺失
        SdkTriggerReply missingQcType = sdk.trigger(SdkTriggerRequest.builder()
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .operator(sdkLocalOperator("lims-system"))
                .allowQueue(false)
                .build());
        assertEquals(SdkReason.INVALID_PARAM, missingQcType.getReason());
        assertTrue(missingQcType.getMessage().contains("质控类型"));
        assertNull(missingQcType.getBatchId());

        SdkTriggerReply nullInstrumentElement = sdk.trigger(SdkTriggerRequest.builder()
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(null))
                .operator(sdkLocalOperator("lims-system"))
                .allowQueue(false)
                .build());
        assertNull(nullInstrumentElement.getBatchId());

        SdkTriggerReply noInstrument = sdk.trigger(SdkTriggerRequest.builder()
                .qcType(SdkQcType.SPAN_CHECK)
                .operator(sdkLocalOperator("lims-system"))
                .allowQueue(false)
                .build());
        assertNull(noInstrument.getBatchId());

        verify(orchestrator, never()).persistRejectedBatch(any(), any(), any(), any(), any());
        verify(orchestrator, never()).triggerExecution(any(), any(), any());
    }

    @Test
    void triggerWithAllowQueueAndIncompleteParamsRejectedWithoutTrace() {
        SdkTriggerReply reply = sdk.trigger(SdkTriggerRequest.builder()
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .operator(sdkLocalOperator("lims-system"))
                .allowQueue(true)
                .build());

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.QUEUE_NOT_SUPPORTED, reply.getReason());
        assertNull(reply.getBatchId());
        verify(orchestrator, never()).persistRejectedBatch(any(), any(), any(), any(), any());
        verify(orchestrator, never()).triggerExecution(any(), any(), any());
    }

    @Test
    void triggerBusyConflictPassesThroughRecordIds() {
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.REMOTE), eq("lims-system")))
                .thenReturn(BatchResult.rejectedBusyConflict("batch-2", Arrays.asList(21L, 22L)));

        SdkTriggerReply reply = sdk.trigger(validSpanRequest());

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.BUSY_CONFLICT, reply.getReason());
        assertEquals("batch-2", reply.getBatchId());
        assertEquals(Arrays.asList(21L, 22L), reply.getRecordIds());
    }

    @Test
    void triggerExecutorNotReadyMappedFromIllegalState() {
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.REMOTE), eq("lims-system")))
                .thenThrow(new IllegalStateException("无可用结果格式化器（集成入口未注册），质控类型: span_check"));

        SdkTriggerReply reply = sdk.trigger(validSpanRequest());

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.EXECUTOR_TYPE_NOT_READY, reply.getReason());
        assertTrue(reply.getMessage().contains("无可用结果格式化器"));
    }

    @Test
    void triggerExecutorNotReadyMappedFromBatchResultPath() {
        // 编排器闸前拒绝路径（multi_zero_check 未接线）：留痕回执同样映射 EXECUTOR_TYPE_NOT_READY
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.REMOTE), eq("lims-system")))
                .thenReturn(BatchResult.rejectedExecutorTypeNotReady("batch-3", Collections.singletonList(31L)));

        SdkTriggerReply reply = sdk.trigger(validSpanRequest());

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.EXECUTOR_TYPE_NOT_READY, reply.getReason());
        assertEquals("batch-3", reply.getBatchId());
        assertEquals(Collections.singletonList(31L), reply.getRecordIds());
    }

    @Test
    void queryExecutionMixedStatusIsNotTerminal() {
        QcmRecord running = record(31L, 1);
        QcmRecord success = record(32L, 2);
        when(recordMapper.selectByBatchId("batch-3")).thenReturn(Arrays.asList(running, success));

        SdkBatchState state = sdk.queryExecution("batch-3");

        assertFalse(state.isTerminal());
        assertEquals(2, state.getRecords().size());
        assertEquals(SdkInstrument.SO2, state.getRecords().get(0).getInstrument());
        assertEquals(SdkExecutionStatus.RUNNING, state.getRecords().get(0).getStatusName());
        assertEquals(SdkExecutionStatus.SUCCESS, state.getRecords().get(1).getStatusName());
    }

    @Test
    void queryExecutionAllTerminalIsTerminal() {
        when(recordMapper.selectByBatchId("batch-4")).thenReturn(Arrays.asList(
                record(41L, 2), record(42L, 3)));

        assertTrue(sdk.queryExecution("batch-4").isTerminal());
    }

    @Test
    void queryExecutionUnknownBatchThrowsIllegalArgument() {
        when(recordMapper.selectByBatchId("nope")).thenReturn(Collections.emptyList());
        assertThrows(IllegalArgumentException.class, () -> sdk.queryExecution("nope"));
        assertThrows(IllegalArgumentException.class, () -> sdk.queryExecution(" "));
    }

    @Test
    void getRecordDetailReturnsFullReportLevelFields() {
        QcmRecord record = record(51L, 2);
        record.setBatchId("batch-5");
        record.setPlanId(null);
        // 记录侧 quality_control_type 落数字码（编排器 buildRecords 落库形态）
        record.setQualityControlType("1");
        record.setTaskType(TriggerSource.REMOTE.getCode());
        record.setTriggerUser("lims-system");
        record.setFailureReason(null);
        record.setMonitoringData(BigDecimal.valueOf(401.2));
        record.setStandardValue(BigDecimal.valueOf(400));
        record.setCalculatedValue(BigDecimal.valueOf(0.3));
        record.setResultEvaluation("校准任务完成，且已通过");
        record.setRecordSnapshot("{\"sourceName\":\"lims-system\",\"qcType\":\"span_check\"}");
        // 阶段时间线改读 qcm_record_phase 子表（§4.0 强类型读面）；execution_log JSON 残留不再被解析
        record.setExecutionLog("{\"qcPhaseTimelines\":[{\"phaseCode\":DEAD_JSON\"}");
        QcmRecordPhase phaseRow = new QcmRecordPhase();
        phaseRow.setRecordId(51L);
        phaseRow.setSeq(0);
        phaseRow.setPhaseCode("calibration");
        phaseRow.setPhaseName("校准");
        phaseRow.setEstimatedSeconds(300);
        phaseRow.setStartTime(Instant.ofEpochMilli(1700000000000L));
        phaseRow.setEndTime(Instant.ofEpochMilli(1700000300000L));
        when(phaseMapper.selectByRecordId(51L)).thenReturn(Collections.singletonList(phaseRow));
        when(recordService.selectQcmRecordById(51L)).thenReturn(record);

        SdkRecordDetail detail = sdk.getRecordDetail(51L);

        assertEquals(51L, detail.getRecordId());
        assertEquals("batch-5", detail.getBatchId());
        assertNull(detail.getPlanId());
        assertEquals(SdkQcType.SPAN_CHECK, detail.getQcType());
        assertEquals(SdkInstrument.SO2, detail.getInstrument());
        assertEquals(SdkTriggerSource.REMOTE, detail.getTriggerSource());
        assertEquals("lims-system", detail.getTriggerUser());
        assertEquals(2, detail.getExecutionStatus());
        assertEquals(SdkExecutionStatus.SUCCESS, detail.getExecutionStatusName());
        assertEquals(0, BigDecimal.valueOf(401.2).compareTo(detail.getMonitoringData()));
        assertEquals(0, BigDecimal.valueOf(400).compareTo(detail.getStandardValue()));
        assertEquals(0, BigDecimal.valueOf(0.3).compareTo(detail.getCalculatedValue()));
        assertEquals("校准任务完成，且已通过", detail.getResultEvaluation());
        assertEquals(1, detail.getPhaseTimelines().size());
        SdkRecordDetail.PhaseTimeline phase = detail.getPhaseTimelines().get(0);
        assertEquals("calibration", phase.getPhaseId());
        assertEquals("校准", phase.getPhaseName());
        assertEquals(Long.valueOf(300), phase.getEstimatedSeconds());
        assertEquals(Instant.ofEpochMilli(1700000000000L), phase.getStart());
        assertEquals(Instant.ofEpochMilli(1700000300000L), phase.getEnd());
        assertEquals("lims-system", detail.getRecordSnapshot().get("sourceName"));
        assertEquals("span_check", detail.getRecordSnapshot().get("qcType"));
    }

    @Test
    void getRecordDetailMissingRecordThrowsIllegalArgument() {
        when(recordService.selectQcmRecordById(99L)).thenReturn(null);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.getRecordDetail(99L));
        assertTrue(ex.getMessage().contains("99"));
    }

    // ===== queryResults / getExecutionResult（§4.0 数据面） =====

    @Test
    void queryResults_nullOrEmptyFilterThrows() {
        assertThrows(IllegalArgumentException.class, () -> sdk.queryResults(null));
        assertThrows(IllegalArgumentException.class,
                () -> sdk.queryResults(ResultFilter.builder().build()));
        verify(recordMapper, never()).selectByFilter(any(), any(), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void queryResults_mapsAllFilterDimensionsToMapperArgs() {
        Instant begin = Instant.ofEpochMilli(1L);
        Instant end = Instant.ofEpochMilli(2L);
        when(recordMapper.selectByFilter(any(), any(), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(Collections.emptyList());

        sdk.queryResults(ResultFilter.builder()
                .begin(begin).end(end).qcType(SdkQcType.SPAN_CHECK).instrument(SdkInstrument.SO2)
                .triggerSource(SdkTriggerSource.REMOTE).batchId("batch-9").triggerRequestId("req-1").build());

        org.mockito.ArgumentCaptor<String> sourceCaptor =
                org.mockito.ArgumentCaptor.forClass(String.class);
        // qcType 与 instrument 同向：selectByFilter 落记录侧列，两列均存数字码（真库符合性 IT 对账方向）
        verify(recordMapper).selectByFilter(eq(begin), eq(end), eq("1"), eq("1"),
                sourceCaptor.capture(), eq("batch-9"), eq("req-1"),
                org.mockito.ArgumentMatchers.eq(501));
        assertEquals(TriggerSource.REMOTE.getCode(), sourceCaptor.getValue());
    }

    // 说明：旧用例「未知触发源字符串抛 IAE」随闭域重打型删除——未知词汇在调用方编译期即不可表达，
    // 词汇翻译的未知值纪律改由 SdkVocabularyTranslationTest 在存储面锁定。

    @Test
    void queryResults_overLimitThrowsWithNarrowHint() {
        List<QcmRecord> rows = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            rows.add(record(i, 2));
        }
        when(recordMapper.selectByFilter(any(), any(), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(rows);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.queryResults(ResultFilter.builder().qcType(SdkQcType.SPAN_CHECK).build()));
        assertTrue(ex.getMessage().contains("500"));
        assertTrue(ex.getMessage().contains("收窄"));
    }

    // ===== queryResultsByEndTime（§4.1 结束时间版：end_time 半开区间） =====

    @Test
    void queryResultsByEndTime_nullOrEmptyFilterThrows() {
        assertThrows(IllegalArgumentException.class, () -> sdk.queryResultsByEndTime(null));
        assertThrows(IllegalArgumentException.class,
                () -> sdk.queryResultsByEndTime(ResultFilter.builder().build()));
        verify(recordMapper, never()).selectByFilterEndTime(any(), any(), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt());
    }

    /** 过滤维度与 start_time 版同源：仪器/质控类型落数字码、触发源落任务类型编码、limit=上限+1。 */
    @Test
    void queryResultsByEndTime_mapsAllFilterDimensionsToMapperArgs() {
        Instant begin = Instant.ofEpochMilli(1L);
        Instant end = Instant.ofEpochMilli(2L);
        when(recordMapper.selectByFilterEndTime(any(), any(), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(Collections.emptyList());

        sdk.queryResultsByEndTime(ResultFilter.builder()
                .begin(begin).end(end).qcType(SdkQcType.SPAN_CHECK).instrument(SdkInstrument.SO2)
                .triggerSource(SdkTriggerSource.REMOTE).batchId("batch-9").triggerRequestId("req-1").build());

        org.mockito.ArgumentCaptor<String> sourceCaptor =
                org.mockito.ArgumentCaptor.forClass(String.class);
        verify(recordMapper).selectByFilterEndTime(eq(begin), eq(end), eq("1"), eq("1"),
                sourceCaptor.capture(), eq("batch-9"), eq("req-1"),
                org.mockito.ArgumentMatchers.eq(501));
        assertEquals(TriggerSource.REMOTE.getCode(), sourceCaptor.getValue());
    }

    /** 结束时间版与开始时间版共用行数上限（超限抛 IAE，消息带方法名与收窄提示）。 */
    @Test
    void queryResultsByEndTime_overLimitThrowsWithNarrowHint() {
        List<QcmRecord> rows = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            rows.add(record(i, 2));
        }
        when(recordMapper.selectByFilterEndTime(any(), any(), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(rows);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.queryResultsByEndTime(ResultFilter.builder().qcType(SdkQcType.SPAN_CHECK).build()));
        assertTrue(ex.getMessage().contains("queryResultsByEndTime"));
        assertTrue(ex.getMessage().contains("500"));
    }

    /** 结束时间版与开始时间版共用同一组装器：endTime 如实透传（归窗依据不能被吞掉）。 */
    @Test
    void queryResultsByEndTime_assemblesEndTimeFromRecord() {
        QcmRecord endTimeRecord = record(71L, 2);
        endTimeRecord.setStartTime(Instant.ofEpochMilli(1_700_000_000_000L));
        endTimeRecord.setEndTime(Instant.ofEpochMilli(1_700_000_900_000L));
        when(recordMapper.selectByFilterEndTime(any(), any(), any(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(Collections.singletonList(endTimeRecord));

        List<SdkExecutionResult> results = sdk.queryResultsByEndTime(
                ResultFilter.builder().begin(Instant.ofEpochMilli(0L)).end(Instant.ofEpochMilli(4_000_000_000_000L)).build());

        assertEquals(1, results.size());
        assertEquals(Instant.ofEpochMilli(1_700_000_900_000L), results.get(0).getEndTime());
    }

    @Test
    void getExecutionResult_missingRecordThrows() {
        when(recordService.selectQcmRecordById(99L)).thenReturn(null);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.getExecutionResult(99L));
        assertTrue(ex.getMessage().contains("99"));
    }

    /** 五层组装逐字段：事件/过程/判定（标量+point 序列）/工况溯源/结论。 */
    @Test
    void getExecutionResult_assemblesFiveLayersFromTypedColumns() {
        QcmRecord record = record(61L, 2);
        record.setBatchId("batch-6");
        record.setTriggerRequestId("req-6");
        record.setPlanId(3L);
        // 记录侧 quality_control_type 落数字码（multi_check=2）
        record.setQualityControlType("2");
        record.setTaskType(TriggerSource.SCHEDULED.getCode());
        record.setTriggerUser("system");
        record.setEndTime(Instant.ofEpochMilli(1_700_000_900_000L));
        record.setFailureReason(null);
        record.setStandardValue(new BigDecimal("100"));
        record.setMonitoringData(new BigDecimal("101"));
        record.setCalculatedValue(new BigDecimal("1"));
        record.setCheckPassLimit(new BigDecimal("2"));
        record.setCheckCalibLimit(new BigDecimal("10"));
        record.setIsPass(Boolean.TRUE);
        record.setSlope(new BigDecimal("0.998"));
        record.setIntercept(new BigDecimal("0.12"));
        record.setCorrelation(new BigDecimal("0.9999"));
        record.setSamplingStartTime(Instant.ofEpochMilli(1_700_000_000_000L));
        record.setSamplingEndTime(Instant.ofEpochMilli(1_700_000_060_000L));
        record.setInstrumentName("赛默飞世尔");
        record.setInstrumentNo("CMNO001");
        record.setGasSource("国家标准物质研究所");
        record.setGasNo("GBW-E-050123");
        record.setGasConcentration(new BigDecimal("400"));
        record.setFullScale(new BigDecimal("500"));
        record.setFlowType("air.monitor.calibration.multi_check");
        record.setFlowExecutionRef("61@1700000000000");
        record.setResultEvaluation("校准任务完成，且已通过");
        when(recordService.selectQcmRecordById(61L)).thenReturn(record);

        QcmRecordPhase phase = new QcmRecordPhase();
        phase.setRecordId(61L);
        phase.setSeq(0);
        phase.setPhaseCode("check");
        phase.setPhaseName("读数");
        phase.setEstimatedSeconds(60);
        phase.setStartTime(Instant.ofEpochMilli(1_700_000_000_000L));
        phase.setEndTime(Instant.ofEpochMilli(1_700_000_006_000L));
        when(phaseMapper.selectByRecordId(61L)).thenReturn(Collections.singletonList(phase));

        QcmRecordKeyParam keyParam = new QcmRecordKeyParam();
        keyParam.setRecordId(61L);
        keyParam.setSeq(0);
        keyParam.setName("主浓度");
        keyParam.setValue("101 ppb");
        keyParam.setUnit(null);
        keyParam.setRefRange("80~120");
        when(keyParamMapper.selectByRecordId(61L)).thenReturn(Collections.singletonList(keyParam));

        QcmRecordPoint p0 = new QcmRecordPoint();
        p0.setRecordId(61L);
        p0.setSeq(0);
        p0.setStdValue(new BigDecimal("0"));
        p0.setDeviceValue(new BigDecimal("0.5"));
        QcmRecordPoint p1 = new QcmRecordPoint();
        p1.setRecordId(61L);
        p1.setSeq(1);
        p1.setStdValue(new BigDecimal("100"));
        p1.setDeviceValue(new BigDecimal("101"));
        when(pointMapper.selectByRecordId(61L)).thenReturn(Arrays.asList(p0, p1));

        SdkExecutionResult<?> result = sdk.getExecutionResult(61L);

        // 事件层
        assertEquals(61L, result.getRecordId());
        assertEquals("batch-6", result.getBatchId());
        assertEquals("req-6", result.getTriggerRequestId());
        assertEquals(Long.valueOf(3L), result.getPlanId());
        assertEquals(SdkQcType.MULTI_CHECK, result.getQcType());
        assertEquals(SdkInstrument.SO2, result.getInstrument());
        assertEquals(SdkTriggerSource.SCHEDULED, result.getTriggerSource());
        assertEquals("system", result.getTriggerUser());
        assertEquals(Instant.ofEpochMilli(1_700_000_900_000L), result.getEndTime());
        assertEquals(2, result.getExecutionStatus());
        assertEquals(SdkExecutionStatus.SUCCESS, result.getExecutionStatusName());
        // 过程层（子表）
        assertEquals(1, result.getPhaseTimelines().size());
        assertEquals("check", result.getPhaseTimelines().get(0).getPhaseId());
        assertEquals(Long.valueOf(60), result.getPhaseTimelines().get(0).getEstimatedSeconds());
        assertEquals(Instant.ofEpochMilli(1_700_000_006_000L), result.getPhaseTimelines().get(0).getEnd());
        // 判定层：标量 + point 序列
        SdkExecutionResult.Judgement j = result.getJudgement();
        assertEquals(new BigDecimal("1"), j.getResultValue());
        assertEquals(new BigDecimal("100"), j.getStdValue());
        assertEquals(new BigDecimal("101"), j.getDeviceValue());
        assertEquals(new BigDecimal("2"), j.getCheckPassLimit());
        assertEquals(new BigDecimal("10"), j.getCheckCalibLimit());
        assertEquals(Boolean.TRUE, j.getPass());
        assertEquals(Arrays.asList(new BigDecimal("0"), new BigDecimal("100")), j.getStdValues());
        assertEquals(Arrays.asList(new BigDecimal("0.5"), new BigDecimal("101")), j.getDeviceValues());
        assertEquals(new BigDecimal("0.998"), j.getSlope());
        assertEquals(new BigDecimal("0.12"), j.getIntercept());
        assertEquals(new BigDecimal("0.9999"), j.getCorrelation());
        // 工况+溯源层
        assertEquals(1, result.getKeyParameters().size());
        assertEquals("主浓度", result.getKeyParameters().get(0).getName());
        assertNull(result.getKeyParameters().get(0).getUnit());
        assertEquals("80~120", result.getKeyParameters().get(0).getRefRange());
        assertEquals(Instant.ofEpochMilli(1_700_000_000_000L), result.getSamplingStartTime());
        assertEquals(Instant.ofEpochMilli(1_700_000_060_000L), result.getSamplingEndTime());
        assertEquals("赛默飞世尔", result.getInstrumentName());
        assertEquals("CMNO001", result.getInstrumentNo());
        assertEquals("国家标准物质研究所", result.getGasSource());
        assertEquals("GBW-E-050123", result.getGasNo());
        assertEquals(new BigDecimal("400"), result.getGasConcentration());
        assertEquals(new BigDecimal("500"), result.getFullScale());
        assertEquals("air.monitor.calibration.multi_check", result.getFlowType());
        assertEquals("61@1700000000000", result.getFlowExecutionRef());
        // 结论层
        assertEquals("校准任务完成，且已通过", result.getResultEvaluation());
    }

    /** 失败叙述细节（日志 statusMap）：失败行三件齐、缺失设备清单枚举名串；成功且无异常=null；
     *  statusMap 缺失（存量/人工行）=null；空串消息如实 null。 */
    @Test
    void failureDetail_failedRowCarriesStatusMapMessages_successNull() {
        QcmRecord failed = record(81L, 3);
        failed.setExecutionLog("{\"statusMap\": {\"isPass\": false, \"isException\": true,"
                + " \"errorMessage\": \"spanValues 为空，所有轮次零点门控未通过\","
                + " \"resultMessage\": \"精密度检查失败：所有轮次零点门控未通过\","
                + " \"missingDevices\": [\"TARGET_ANALYZER\"]}}");
        when(recordService.selectQcmRecordById(81L)).thenReturn(failed);
        SdkFailureDetail detail = sdk.getExecutionResult(81L).getFailureDetail();
        assertNotNull(detail);
        assertEquals("spanValues 为空，所有轮次零点门控未通过", detail.getErrorMessage());
        assertEquals("精密度检查失败：所有轮次零点门控未通过", detail.getResultMessage());
        assertEquals(Collections.singletonList("TARGET_ANALYZER"), detail.getMissingDevices());

        // 成功且无异常 → null（statusMap isPass=true）
        QcmRecord ok = record(82L, 2);
        ok.setExecutionLog("{\"statusMap\": {\"isPass\": true}}");
        when(recordService.selectQcmRecordById(82L)).thenReturn(ok);
        assertNull(sdk.getExecutionResult(82L).getFailureDetail());

        // 运行中行（statusMap 两键未落/整体缺失）→ null，不产三样全 null 的非空 detail
        QcmRecord running = record(85L, 1);
        running.setExecutionLog("{\"statusMap\": {}}");
        when(recordService.selectQcmRecordById(85L)).thenReturn(running);
        assertNull(sdk.getExecutionResult(85L).getFailureDetail());
        QcmRecord runningNoMap = record(86L, 1);
        runningNoMap.setExecutionLog("质控任务执行中...");
        when(recordService.selectQcmRecordById(86L)).thenReturn(runningNoMap);
        assertNull(sdk.getExecutionResult(86L).getFailureDetail());

        // statusMap 缺失（存量形态）→ null；空串消息不冒充「有消息」
        QcmRecord legacy = record(83L, 3);
        legacy.setExecutionLog("{}");
        when(recordService.selectQcmRecordById(83L)).thenReturn(legacy);
        assertNull(sdk.getExecutionResult(83L).getFailureDetail());

        QcmRecord blankMsg = record(84L, 3);
        blankMsg.setExecutionLog("{\"statusMap\": {\"isPass\": false, \"errorMessage\": \"  \","
                + " \"resultMessage\": \"零点检查不通过\"}}");
        when(recordService.selectQcmRecordById(84L)).thenReturn(blankMsg);
        SdkFailureDetail blank = sdk.getExecutionResult(84L).getFailureDetail();
        assertNotNull(blank);
        assertNull(blank.getErrorMessage());
        assertEquals("零点检查不通过", blank.getResultMessage());
        assertNull(blank.getMissingDevices());
    }

    /** 判定层快照缺失（未执行完成的行）：标量/序列如实 null/空列表，不伪造。 */
    @Test
    void getExecutionResult_missingSnapshotFieldsStayNull() {
        QcmRecord record = record(71L, 1);
        when(recordService.selectQcmRecordById(71L)).thenReturn(record);

        SdkExecutionResult<?> result = sdk.getExecutionResult(71L);

        SdkExecutionResult.Judgement j = result.getJudgement();
        assertNotNull(j);
        assertNull(j.getResultValue());
        assertNull(j.getPass());
        assertTrue(j.getStdValues().isEmpty());
        assertTrue(j.getDeviceValues().isEmpty());
        assertTrue(result.getPhaseTimelines().isEmpty());
        assertTrue(result.getKeyParameters().isEmpty());
        assertNull(result.getGasSource());
        assertNull(result.getFlowType());
    }

    // ===== 判定层跨度漂移溯源与设备系数（SDK 读面同记录列快照） =====

    /** 跨度族成功记录夹具（execution_status=2、span_check）。 */
    private static QcmRecord spanRecord(long id) {
        return record(id, 2);
    }

    /** 零点族成功记录夹具（execution_status=2、zero_check）：溯源/取值分钟/稳定结论列由用例按需覆盖。 */
    private static QcmRecord zeroRecord(long id) {
        QcmRecord record = record(id, 2);
        record.setQualityControlType("0");
        return record;
    }

    /** 存量零点记录夹具：迁移前落库，溯源与取值分钟/稳定结论列全 NULL——SDK 面如实为 null，不给默认空列表冒充「有」。 */
    private static QcmRecord legacyZeroRecord(long id) {
        QcmRecord record = record(id, 2);
        record.setQualityControlType("0");
        return record;
    }

    /** 记录 → SDK 结果（getExecutionResult 读面，经 recordService 单记录读）。 */
    private SdkExecutionResult<?> resultOf(QcmRecord record) {
        when(recordService.selectQcmRecordById(record.getId())).thenReturn(record);
        return sdk.getExecutionResult(record.getId());
    }

    /** 触发后捕获远端执行请求（triggerExecution 首参，触发须已受理或已留痕）。 */
    private ArgumentCaptor<QcExecutionRequest> captureRemoteRequest() {
        ArgumentCaptor<QcExecutionRequest> captor = ArgumentCaptor.forClass(QcExecutionRequest.class);
        verify(orchestrator, atLeastOnce()).triggerExecution(captor.capture(), eq(TriggerSource.REMOTE), anyString());
        return captor;
    }

    /** 零点类 + 人工录入零点漂移：校验器拒绝形态（设备零点漂移仅跨度类可设）。 */
    private static SdkTriggerRequest zeroRequestWithManual(String ppb) {
        return SdkTriggerRequest.builder()
                .qcType(SdkQcType.ZERO_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .zeroResponseManualPpb(new BigDecimal(ppb))
                .operator(sdkLocalOperator("lims-system"))
                .allowQueue(false)
                .build();
    }

    @Test
    void judgement_carriesDeviceCoefficientsAndSpanDriftColumns_nullsForLegacy() {
        QcmRecord record = spanRecord(9L);
        record.setDeviceCoeffs("[{\"channel\":\"SO2\",\"slopeBefore\":1.023,\"interceptBefore\":0.4,"
                + "\"slopeAfter\":null,\"interceptAfter\":null,\"reason\":null}]");
        record.setZeroRecordId(101L);
        record.setZeroResponsePpb(new BigDecimal("0.35"));
        record.setZeroResponseSource("PAIRED");
        record.setDriftFormula("SPAN_MINUS_ZERO");

        SdkExecutionResult.Judgement j = resultOf(record).getJudgement();
        assertEquals(1, j.getDeviceCoefficients().size());
        SdkDeviceCoefficient c = j.getDeviceCoefficients().get(0);
        assertEquals("SO2", c.getChannel());
        assertEquals(1.023f, c.getSlopeBefore(), 0f);
        assertEquals(0.4f, c.getInterceptBefore(), 0f);
        assertNull(c.getSlopeAfter());
        assertNull(c.getInterceptAfter());
        assertNull(c.getReason());
        assertEquals(new BigDecimal("0.35"), j.getZeroResponsePpb());
        assertEquals("SPAN_MINUS_ZERO", j.getDriftFormula());
        assertEquals(Long.valueOf(101L), j.getZeroRecordId());

        SdkExecutionResult.Judgement legacy = resultOf(legacyZeroRecord(10L)).getJudgement();
        assertNull(legacy.getDeviceCoefficients());
        assertNull(legacy.getZeroResponsePpb());
        assertNull(legacy.getDriftFormula());
        assertNull(legacy.getZeroRecordId());
    }

    /** 取值分钟与稳定结论直接取记录列、读路径零 JSON 解析：execution_log 里的相反结论不改写列值；存量记录两列 NULL 如实为 null。 */
    @Test
    void judgement_carriesDeviceValueMinuteAndStabilityOutcome_nullsForLegacy() {
        QcmRecord record = zeroRecord(9L);
        record.setDeviceValueMinute(Instant.parse("2026-12-07T00:05:00Z"));
        record.setStabilityOutcome("TIMEOUT");                           // 列值
        record.setExecutionLog("{\"params\":{},\"result\":{\"deviceStability\":{\"outcome\":\"STABLE\"}},\"statusMap\":{}}");   // 与列不一致也不读它
        SdkExecutionResult.Judgement j = resultOf(record).getJudgement();
        assertEquals(Instant.parse("2026-12-07T00:05:00Z"), j.getDeviceValueMinute());
        assertEquals("TIMEOUT", j.getStabilityOutcome());
        SdkExecutionResult.Judgement legacy = resultOf(legacyZeroRecord(10L)).getJudgement();   // 两列均 NULL
        assertNull(legacy.getDeviceValueMinute());
        assertNull(legacy.getStabilityOutcome());
    }

    @Test
    void deviceCoefficients_badJson_throwsWithRecordId() {
        QcmRecord record = spanRecord(12L);
        record.setDeviceCoeffs("{not json");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> resultOf(record));
        assertTrue(ex.getMessage().contains("device_coeffs"));
        assertTrue(ex.getMessage().contains("recordId=12"));
    }

    @Test
    void triggerRequest_zeroResponseManualPpb_reachesValidatorAndRequest() {
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.REMOTE), anyString()))
                .thenReturn(BatchResult.accepted("batch-manual", Collections.singletonList(13L)));
        SdkTriggerReply reply = sdk.trigger(SdkTriggerRequest.builder()
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .concentrationPpb(BigDecimal.valueOf(400))
                .zeroResponseManualPpb(new BigDecimal("0.5"))
                .operator(sdkLocalOperator("lims-system"))
                .allowQueue(false)
                .build());
        assertTrue(reply.isAccepted());
        ArgumentCaptor<QcExecutionRequest> req = captureRemoteRequest();
        assertEquals(new BigDecimal("0.5"), req.getValue().getZeroResponseManualPpb());

        // 零点类 + 录入值 → 校验器拒绝（INVALID_PARAM，与计划保存同口径）；请求可解析 → 建行留痕
        stubRejectedTrace();
        SdkTriggerReply bad = sdk.trigger(zeroRequestWithManual("0.5"));
        assertEquals(SdkReason.INVALID_PARAM, bad.getReason());
        assertTrue(bad.getMessage().contains("设备零点漂移仅跨度类质控可设置"));
        verify(orchestrator).persistRejectedBatch(any(), eq(TriggerSource.REMOTE), eq("lims-system"),
                eq(SdkReason.INVALID_PARAM.name()), anyString());
    }

    // ===== queryPlans（质控计划当前设置） =====

    @Test
    void queryPlans_mapsScheduleAndInstrumentsForActivePlan() {
        QcmPlan plan = plan(7L, "ACTIVE", "WEEKLY", "{\"hour\":9,\"minute\":30,\"weekdays\":[1,3,5]}");
        plan.setQcType("span_check");
        plan.setInstruments("[\"SO2\",\"NO2\"]");
        when(planService.selectList(any())).thenReturn(Collections.singletonList(plan));

        List<SdkPlanSetting> result = sdk.queryPlans(null);

        assertEquals(1, result.size());
        SdkPlanSetting s = result.get(0);
        assertEquals(7L, s.getPlanId());
        assertEquals(SdkQcType.SPAN_CHECK, s.getQcType());
        assertEquals(Arrays.asList(SdkInstrument.SO2, SdkInstrument.NO2), s.getInstruments());
        assertEquals(WeeklySchedule.of(LocalTime.of(9, 30), EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)),
                s.getSchedule());
        // 5.2.0 扁平字段保留：与结构化对象同一次解析派生
        assertEquals(SdkScheduleType.WEEKLY, s.getScheduleType());
        assertEquals(9, s.getHour());
        assertEquals(30, s.getMinute());
        assertTrue(s.getWeekdays().containsAll(Arrays.asList(1, 3, 5)));
        assertEquals(SdkPlanStatus.ACTIVE, s.getStatus());
        assertTrue(s.isEnabled());
    }

    @Test
    void queryPlans_withoutStatusFilterExcludesFinished() {
        QcmPlan active = plan(1L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        QcmPlan paused = plan(2L, "PAUSED", "DAILY", "{\"hour\":2,\"minute\":0}");
        QcmPlan finished = plan(3L, "FINISHED", "ONCE", "{\"onceAt\":\"2026-01-01T00:00:00Z\"}");
        when(planService.selectList(any())).thenReturn(Arrays.asList(active, paused, finished));

        List<SdkPlanSetting> result = sdk.queryPlans(null);

        assertEquals(2, result.size());
        assertEquals(1L, result.get(0).getPlanId());
        assertEquals(SdkPlanStatus.ACTIVE, result.get(0).getStatus());
        assertTrue(result.get(0).isEnabled());
        assertEquals(2L, result.get(1).getPlanId());
        assertEquals(SdkPlanStatus.PAUSED, result.get(1).getStatus());
        assertFalse(result.get(1).isEnabled());
    }

    @Test
    void queryPlans_withStatusFilterPassesThroughAndSkipsBadSchedule() {
        QcmPlan good = plan(1L, "ACTIVE", "DAILY", "{\"hour\":8,\"minute\":0}");
        // WEEKLY 缺 weekdays → ScheduleSpec 构造抛，toPlanSetting 跳过不整批失败
        QcmPlan bad = plan(2L, "ACTIVE", "WEEKLY", "{\"hour\":8,\"minute\":0}");
        when(planService.selectList(any())).thenReturn(Arrays.asList(good, bad));

        List<SdkPlanSetting> result = sdk.queryPlans(SdkPlanStatus.ACTIVE);

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getPlanId());
        ArgumentCaptor<QcmPlan> captor = ArgumentCaptor.forClass(QcmPlan.class);
        verify(planService).selectList(captor.capture());
        assertEquals("ACTIVE", captor.getValue().getStatus());
    }

    @Test
    void queryPlans_nullServiceResultReturnsEmpty() {
        when(planService.selectList(any())).thenReturn(null);

        assertTrue(sdk.queryPlans(SdkPlanStatus.ACTIVE).isEmpty());
    }

    @Test
    void queryPlans_nullFilterPassesUnsetStatusToServiceAndExcludesFinished() {
        // 旧契约「空白串视为无过滤」随重打型删除（空白串不再可表达），null 即无过滤语义
        QcmPlan active = plan(1L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        QcmPlan finished = plan(2L, "FINISHED", "ONCE", "{\"onceAt\":\"2026-01-01T00:00:00Z\"}");
        when(planService.selectList(any())).thenReturn(Arrays.asList(active, finished));

        List<SdkPlanSetting> result = sdk.queryPlans(null);

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getPlanId());
        ArgumentCaptor<QcmPlan> captor = ArgumentCaptor.forClass(QcmPlan.class);
        verify(planService).selectList(captor.capture());
        assertNull(captor.getValue().getStatus());
    }

    @Test
    void queryPlans_explicitFinishedFilterReturnsFinishedRows() {
        QcmPlan finished = plan(5L, "FINISHED", "ONCE", "{\"onceAt\":\"2026-01-01T00:00:00Z\"}");
        when(planService.selectList(any())).thenReturn(Collections.singletonList(finished));

        List<SdkPlanSetting> result = sdk.queryPlans(SdkPlanStatus.FINISHED);

        assertEquals(1, result.size());
        assertEquals(5L, result.get(0).getPlanId());
        assertEquals(SdkPlanStatus.FINISHED, result.get(0).getStatus());
        assertFalse(result.get(0).isEnabled());
    }

    @Test
    void queryPlans_nullEquivalentToByFilterActivePaused() {
        // 旧契约 null=ACTIVE+PAUSED（剔 FINISHED）与新 statuses 集合逐项等价；多元素集合不下推 SQL
        QcmPlan active = plan(1L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        QcmPlan paused = plan(2L, "PAUSED", "DAILY", "{\"hour\":2,\"minute\":0}");
        QcmPlan finished = plan(3L, "FINISHED", "ONCE", "{\"onceAt\":\"2026-01-01T00:00:00Z\"}");
        when(planService.selectList(any())).thenReturn(Arrays.asList(active, paused, finished));

        List<SdkPlanSetting> legacy = sdk.queryPlans(null);
        List<SdkPlanSetting> typed = sdk.queryPlansByFilter(SdkPlanFilter.builder()
                .statuses(EnumSet.of(SdkPlanStatus.ACTIVE, SdkPlanStatus.PAUSED)).build());

        assertEquals(2, legacy.size());
        assertEquals(legacy, typed);
        ArgumentCaptor<QcmPlan> captor = ArgumentCaptor.forClass(QcmPlan.class);
        verify(planService, times(2)).selectList(captor.capture());
        assertNull(captor.getAllValues().get(0).getStatus(), "多元素集合不下推 SQL，由 SDK 内存筛");
        assertNull(captor.getAllValues().get(1).getStatus());
    }

    @Test
    void queryPlans_singleStatusEquivalentAndPushedToStorage() {
        QcmPlan paused = plan(7L, "PAUSED", "DAILY", "{\"hour\":3,\"minute\":0}");
        QcmPlan active = plan(8L, "ACTIVE", "DAILY", "{\"hour\":4,\"minute\":0}");
        when(planService.selectList(any())).thenReturn(Arrays.asList(paused, active));

        List<SdkPlanSetting> legacy = sdk.queryPlans(SdkPlanStatus.PAUSED);
        List<SdkPlanSetting> typed = sdk.queryPlansByFilter(SdkPlanFilter.builder()
                .statuses(EnumSet.of(SdkPlanStatus.PAUSED)).build());

        assertEquals(1, legacy.size());
        assertEquals(7L, legacy.get(0).getPlanId());
        assertEquals(legacy, typed);
        ArgumentCaptor<QcmPlan> captor = ArgumentCaptor.forClass(QcmPlan.class);
        verify(planService, times(2)).selectList(captor.capture());
        assertEquals("PAUSED", captor.getAllValues().get(0).getStatus(), "单元素集合下推 SQL status = ?");
        assertEquals("PAUSED", captor.getAllValues().get(1).getStatus());
    }

    @Test
    void queryPlans_mapsMonthlySchedule() {
        QcmPlan plan = plan(9L, "ACTIVE", "MONTHLY", "{\"hour\":6,\"minute\":15,\"monthDays\":[1,15,31]}");
        when(planService.selectList(any())).thenReturn(Collections.singletonList(plan));

        SdkPlanSetting s = sdk.queryPlans(null).get(0);

        assertEquals(MonthlySchedule.of(LocalTime.of(6, 15), new java.util.HashSet<>(Arrays.asList(1, 15, 31))),
                s.getSchedule());
        assertEquals(SdkScheduleType.MONTHLY, s.getScheduleType());
        assertEquals(6, s.getHour());
        assertEquals(15, s.getMinute());
        assertTrue(s.getMonthDays().containsAll(Arrays.asList(1, 15, 31)));
        assertNull(s.getWeekdays());
        assertNull(s.getOnceAt());
    }

    @Test
    void queryPlans_mapsOnceScheduledAndImmediateSchedules() {
        QcmPlan scheduled = plan(10L, "ACTIVE", "ONCE", "{\"onceMode\":\"SCHEDULED\",\"onceAt\":\"2026-01-02T03:04:05Z\"}");
        QcmPlan immediate = plan(11L, "ACTIVE", "ONCE", "{\"onceMode\":\"IMMEDIATE\"}");
        when(planService.selectList(any())).thenReturn(Arrays.asList(scheduled, immediate));

        List<SdkPlanSetting> result = sdk.queryPlans(null);

        assertEquals(OnceSchedule.at(Instant.parse("2026-01-02T03:04:05Z")), result.get(0).getSchedule());
        assertEquals(Instant.parse("2026-01-02T03:04:05Z"), result.get(0).getOnceAt());
        // 立刻执行：结构化形态 at=null（此前 5.2.0 对该形态读回恒失败——bug 记录 2026-12-24T20-58-42）
        assertEquals(OnceSchedule.immediate(), result.get(1).getSchedule());
        assertNull(result.get(1).getOnceAt());
    }

    /**
     * onceMode 显式键不忽略（保存链对 ONCE 恒写入该键）：两键矛盾（SCHEDULED 缺 onceAt /
     * IMMEDIATE 带 onceAt）与词汇外值=坏行，queryPlans 跳过该行不静默改判模式；
     * 缺 onceMode 键的存量/外部行按 onceAt 有无推断照常读回。
     */
    @Test
    void queryPlans_onceModeContradictionOrForeignValueSkipsPlanAsBadRow() {
        QcmPlan scheduledMissingAt = plan(20L, "ACTIVE", "ONCE", "{\"onceMode\":\"SCHEDULED\"}");
        QcmPlan immediateWithAt = plan(21L, "ACTIVE", "ONCE",
                "{\"onceMode\":\"IMMEDIATE\",\"onceAt\":\"2026-01-02T03:04:05Z\"}");
        QcmPlan foreignMode = plan(22L, "ACTIVE", "ONCE",
                "{\"onceMode\":\"WHENEVER\",\"onceAt\":\"2026-01-02T03:04:05Z\"}");
        QcmPlan legacyNoMode = plan(23L, "ACTIVE", "ONCE", "{\"onceAt\":\"2026-01-02T03:04:05Z\"}");
        when(planService.selectList(any()))
                .thenReturn(Arrays.asList(scheduledMissingAt, immediateWithAt, foreignMode, legacyNoMode));

        List<SdkPlanSetting> result = sdk.queryPlans(null);

        assertEquals(1, result.size());
        assertEquals(23L, result.get(0).getPlanId());
        assertEquals(OnceSchedule.at(Instant.parse("2026-01-02T03:04:05Z")), result.get(0).getSchedule());
    }

    @Test
    void queryPlans_mapsIntervalScheduleWithServerAnchor() {
        QcmPlan plan = plan(12L, "ACTIVE", "INTERVAL",
                "{\"hour\":8,\"minute\":0,\"intervalDays\":2,\"anchorDate\":\"2026-12-01T00:00:00Z\"}");
        when(planService.selectList(any())).thenReturn(Collections.singletonList(plan));

        SdkPlanSetting s = sdk.queryPlans(null).get(0);

        assertEquals(IntervalSchedule.of(2, LocalTime.of(8, 0), Instant.parse("2026-12-01T00:00:00Z")),
                s.getSchedule());
        assertEquals(Integer.valueOf(2), s.getIntervalDays());
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), s.getAnchorDate());
    }

    /**
     * 扁平字段 ↔ 结构化对象派生一致性锁（A 方案：扁平标废弃保留，同一信息两形态——
     * 任何一侧单独漂移即红）。参数扁平面是落库原值（ppb/L/min/0~1），结构化面是换算修约量
     * （原生单位/%），两者单位口径刻意不同、不作相等断言（差异在 sdk.md §3.7 写明）。
     */
    @Test
    void queryPlans_flatScheduleFieldsDeriveFromScheduleObject() {
        QcmPlan daily = plan(81L, "ACTIVE", "DAILY", "{\"hour\":7,\"minute\":5}");
        QcmPlan weekly = plan(82L, "ACTIVE", "WEEKLY", "{\"hour\":9,\"minute\":30,\"weekdays\":[1,3,5],\"intervalWeeks\":1}");
        QcmPlan once = plan(83L, "ACTIVE", "ONCE", "{\"onceAt\":\"2026-06-01T10:00:00Z\"}");
        when(planService.selectList(any())).thenReturn(Arrays.asList(daily, weekly, once));

        List<SdkPlanSetting> result = sdk.queryPlans(null);

        DailySchedule dailySchedule = (DailySchedule) result.get(0).getSchedule();
        assertEquals(SdkScheduleType.DAILY, result.get(0).getScheduleType());
        assertEquals(dailySchedule.getTime().getHour(), result.get(0).getHour());
        assertEquals(dailySchedule.getTime().getMinute(), result.get(0).getMinute());

        WeeklySchedule weeklySchedule = (WeeklySchedule) result.get(1).getSchedule();
        Set<Integer> weekdayInts = new java.util.HashSet<>();
        for (DayOfWeek day : weeklySchedule.getWeekdays()) {
            weekdayInts.add(day.getValue());
        }
        assertEquals(weekdayInts, result.get(1).getWeekdays());

        OnceSchedule onceSchedule = (OnceSchedule) result.get(2).getSchedule();
        assertEquals(onceSchedule.getAt(), result.get(2).getOnceAt());
    }

    @Test
    void queryPlans_instrumentsBlankNullOrInvalidJsonYieldsEmptyList() {
        QcmPlan nullInstr = plan(1L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        nullInstr.setInstruments(null);
        QcmPlan blankInstr = plan(2L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        blankInstr.setInstruments("   ");
        QcmPlan invalidInstr = plan(3L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        invalidInstr.setInstruments("not-a-json");
        when(planService.selectList(any())).thenReturn(Arrays.asList(nullInstr, blankInstr, invalidInstr));

        List<SdkPlanSetting> result = sdk.queryPlans(null);

        assertEquals(3, result.size());
        assertTrue(result.get(0).getInstruments().isEmpty());
        assertTrue(result.get(1).getInstruments().isEmpty());
        assertTrue(result.get(2).getInstruments().isEmpty());
    }

    @Test
    void queryPlans_nullPlanIdMapsToZero() {
        QcmPlan plan = plan(1L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        plan.setId(null);
        when(planService.selectList(any())).thenReturn(Collections.singletonList(plan));

        assertEquals(0L, sdk.queryPlans(null).get(0).getPlanId());
    }

    @Test
    void queryPlans_invalidScheduleConfigJsonSkipsPlan() {
        QcmPlan bad = plan(1L, "ACTIVE", "DAILY", "{not-json}");
        when(planService.selectList(any())).thenReturn(Collections.singletonList(bad));

        assertTrue(sdk.queryPlans(null).isEmpty());
    }

    // ===== 计划管理（设计稿 §1.3：createPlan/updatePlan/enable/pause/deletePlan/getPlan/queryPlans(filter)/runPlan） =====

    /** ppm 量夹具（CO 原生浓度单位） */
    private static SdkQuantity ppmQuantity(String value) {
        return SdkQuantity.builder().value(new BigDecimal(value))
                .unit("AirVolumeUnit.PPM").unitName("ppm").decimals(3).build();
    }

    /** ppb 量夹具（非 CO 气种原生浓度单位） */
    private static SdkQuantity ppbQuantity(String value) {
        return SdkQuantity.builder().value(new BigDecimal(value))
                .unit("AirVolumeUnit.PPB").unitName("ppb").decimals(2).build();
    }

    /** L/min 流量量夹具 */
    private static SdkQuantity lpmQuantity(String value) {
        return SdkQuantity.builder().value(new BigDecimal(value))
                .unit("LiterFlowUnit.L_PER_MINUTE").unitName("L/min").decimals(0).build();
    }

    /** 合法跨度计划保存请求夹具（校验在 service 侧，mock 不跑校验器，形态把关在本类）。 */
    private static SdkPlanRequest spanRequest(Long planId) {
        return SdkPlanRequest.builder()
                .planId(planId)
                .planName("daily-span")
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                .params(SpanParams.builder().concentration(ppbQuantity("400.00")).build())
                .build();
    }

    @Test
    void createPlan_mapsVocabularyToSaveDomainAndReturnsSetting() {
        QcmPlan saved = plan(21L, "ACTIVE", "DAILY", "{\"hour\":8,\"minute\":30}");
        saved.setQcType("span_check");
        when(planService.save(any(), eq("lims-system"))).thenReturn(saved);
        when(planService.selectById(21L)).thenReturn(saved);
        Map<SdkDurationKey, Number> overrides = new java.util.EnumMap<>(SdkDurationKey.class);
        overrides.put(SdkDurationKey.STABLE_WINDOW_SIZE, 5);

        SdkPlanSetting s = sdk.createPlan(SdkPlanRequest.builder()
                        .planName("daily-span")
                        .qcType(SdkQcType.SPAN_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.CO))
                        .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                        .params(SpanParams.builder()
                                .concentration(ppmQuantity("2.000"))
                                .flowRate(lpmQuantity("4"))
                                .calibrationPolicy(SdkCalibrationPolicy.CALIBRATE_LOW_DRIFT)
                                .sameDayPriority(SdkSameDayPriority.HIGH)
                                .build())
                        .durationOverrides(overrides)
                        .planStartTime(Instant.parse("2026-12-01T00:00:00Z"))
                        .build(),
                sdkLocalOperator("lims-system"));

        assertEquals(21L, s.getPlanId());
        ArgumentCaptor<PlanSaveDto> dto = ArgumentCaptor.forClass(PlanSaveDto.class);
        verify(planService).save(dto.capture(), eq("lims-system"));
        assertNull(dto.getValue().getId());
        assertEquals("span_check", dto.getValue().getQcType());
        assertEquals(Collections.singletonList("CO"), dto.getValue().getInstruments());
        assertEquals("DAILY", dto.getValue().getScheduleType());
        assertEquals(Integer.valueOf(8), dto.getValue().getHour());
        assertEquals(Integer.valueOf(30), dto.getValue().getMinute());
        // CO 原生单位 ppm → 内部 ppb（×1000 精确换算，比例取自单位体系）
        assertEquals(0, dto.getValue().getConcentrationPpb().compareTo(new BigDecimal("2000")));
        assertEquals("CALIBRATE_LOW_DRIFT", dto.getValue().getCalibrationPolicy());
        assertEquals("HIGH", dto.getValue().getSameDayPriority());
        assertEquals(Integer.valueOf(5), dto.getValue().getDurationOverrides().get("stableWindowSize"));
        assertEquals("2026-12-01T00:00:00Z", dto.getValue().getPlanStartTime());
    }

    @Test
    void createPlan_rejectsPreFilledPlanIdAndFinishedInitialStatusWithoutTouchingService() {
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(spanRequest(21L), sdkLocalOperator("lims")));
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(SdkPlanRequest.builder()
                        .planName("x").qcType(SdkQcType.SPAN_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                        .params(SpanParams.builder().concentration(ppbQuantity("400.00")).build())
                        .initialStatus(SdkPlanStatus.FINISHED)
                        .build(),
                sdkLocalOperator("lims")));
        verify(planService, never()).save(any(), anyString());
    }

    @Test
    void createPlan_initialPausedFallsThroughStatusMachine() {
        // PAUSED 初始态经 changeStatus 落（与页面暂停同一状态机：nextFireTime 清空、留痕），不改写 service 保存语义
        QcmPlan saved = plan(21L, "ACTIVE", "DAILY", "{\"hour\":8,\"minute\":30}");
        when(planService.save(any(), eq("lims"))).thenReturn(saved);
        when(planService.selectById(21L)).thenReturn(saved);

        sdk.createPlan(SdkPlanRequest.builder()
                        .planName("daily-span")
                        .qcType(SdkQcType.SPAN_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                        .params(SpanParams.builder().concentration(ppbQuantity("400.00")).build())
                        .initialStatus(SdkPlanStatus.PAUSED)
                        .build(),
                sdkLocalOperator("lims"));

        verify(planService).changeStatus(21L, "PAUSED", "lims");
    }

    @Test
    void createPlan_rejectsOnceImmediateWithInitialPausedWithoutTouchingService() {
        // 立刻模式创建即触发一次（service 保存链），「建完即停」与之组合会先触发后暂停——
        // 两个语义矛盾，SDK 入口拦截且不触保存与状态机
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.createPlan(SdkPlanRequest.builder()
                                .planName("once-now")
                                .qcType(SdkQcType.PRECISION_CHECK)
                                .instruments(Collections.singletonList(SdkInstrument.CO))
                                .schedule(OnceSchedule.immediate())
                                .params(PrecisionParams.builder().build())
                                .initialStatus(SdkPlanStatus.PAUSED)
                                .build(),
                        sdkLocalOperator("lims")));
        assertTrue(ex.getMessage().contains("立刻执行与初始暂停互斥"));
        verify(planService, never()).save(any(), anyString());
        verify(planService, never()).changeStatus(anyLong(), anyString(), anyString());
    }

    @Test
    void createPlan_missingOperatorRejected() {
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(spanRequest(null), null));
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(spanRequest(null),
                SdkOperator.builder().sourceType(SdkOperatorSource.SDK_LOCAL).name(" ").build()));
        verify(planService, never()).save(any(), anyString());
    }

    @Test
    void createPlan_rejectsParamsSubclassMismatch() {
        // qcType ↔ params 子类不匹配是形态错误，SDK 入口把关（校验器之前）
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(SdkPlanRequest.builder()
                        .planName("x")
                        .qcType(SdkQcType.SPAN_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                        .params(ZeroParams.builder().build())
                        .build(),
                sdkLocalOperator("lims")));
        verify(planService, never()).save(any(), anyString());
    }

    @Test
    void createPlan_rejectsWrongConcentrationUnitAndMissingValue() {
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(SdkPlanRequest.builder()
                        .planName("x")
                        .qcType(SdkQcType.SPAN_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                        .params(SpanParams.builder().concentration(ppmQuantity("2.000")).build())
                        .build(),
                sdkLocalOperator("lims")));
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(SdkPlanRequest.builder()
                        .planName("x")
                        .qcType(SdkQcType.SPAN_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                        .params(SpanParams.builder()
                                .concentration(SdkQuantity.builder().value(null).unit("AirVolumeUnit.PPB")
                                        .unitName("ppb").decimals(2).build())
                                .build())
                        .build(),
                sdkLocalOperator("lims")));
        verify(planService, never()).save(any(), anyString());
    }

    @Test
    void createPlan_spanMissingConcentrationRejected() {
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(SdkPlanRequest.builder()
                        .planName("x")
                        .qcType(SdkQcType.SPAN_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                        .params(SpanParams.builder().build())
                        .build(),
                sdkLocalOperator("lims")));
        verify(planService, never()).save(any(), anyString());
    }

    @Test
    void createPlan_mapsAllScheduleShapesToFlatFields() {
        QcmPlan saved = plan(21L, "ACTIVE", "WEEKLY",
                "{\"hour\":8,\"minute\":30,\"weekdays\":[1,3],\"intervalWeeks\":2,\"anchorDate\":\"2026-12-01T00:00:00Z\"}");
        when(planService.save(any(), eq("lims"))).thenReturn(saved);
        when(planService.selectById(21L)).thenReturn(saved);

        sdk.createPlan(SdkPlanRequest.builder()
                        .planName("weekly")
                        .qcType(SdkQcType.PRECISION_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(WeeklySchedule.of(LocalTime.of(8, 30), EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), 2))
                        .params(PrecisionParams.builder().build())
                        .build(),
                sdkLocalOperator("lims"));
        ArgumentCaptor<PlanSaveDto> weekly = ArgumentCaptor.forClass(PlanSaveDto.class);
        verify(planService, org.mockito.Mockito.times(1)).save(weekly.capture(), eq("lims"));
        assertEquals("WEEKLY", weekly.getValue().getScheduleType());
        assertEquals(Arrays.asList(1, 3), weekly.getValue().getWeekdays());
        assertEquals(Integer.valueOf(2), weekly.getValue().getIntervalWeeks());
    }

    @Test
    void createPlan_rejectsIntervalRequestCarryingAnchor() {
        assertThrows(IllegalArgumentException.class, () -> sdk.createPlan(SdkPlanRequest.builder()
                        .planName("x")
                        .qcType(SdkQcType.PRECISION_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(IntervalSchedule.of(2, LocalTime.of(8, 0), Instant.parse("2026-12-01T00:00:00Z")))
                        .params(PrecisionParams.builder().build())
                        .build(),
                sdkLocalOperator("lims")));
        verify(planService, never()).save(any(), anyString());
    }

    @Test
    void createPlan_mapsMultiPointPercentsToFractions() {
        QcmPlan saved = plan(21L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        when(planService.save(any(), eq("lims"))).thenReturn(saved);
        when(planService.selectById(21L)).thenReturn(saved);

        sdk.createPlan(SdkPlanRequest.builder()
                        .planName("multi")
                        .qcType(SdkQcType.MULTI_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(DailySchedule.of(LocalTime.of(1, 0)))
                        .params(MultiPointParams.builder()
                                .pointPercents(Arrays.asList(
                                        SdkQuantity.builder().value(new BigDecimal("20")).unit("RatioUnit.PERCENT")
                                                .unitName("%").decimals(0).build(),
                                        SdkQuantity.builder().value(new BigDecimal("80")).unit("RatioUnit.PERCENT")
                                                .unitName("%").decimals(0).build()))
                                .build())
                        .build(),
                sdkLocalOperator("lims"));

        ArgumentCaptor<PlanSaveDto> dto = ArgumentCaptor.forClass(PlanSaveDto.class);
        verify(planService).save(dto.capture(), eq("lims"));
        assertEquals(Arrays.asList(0.2f, 0.8f), dto.getValue().getPointPercents());
    }

    @Test
    void updatePlan_requiresPlanIdAndRejectsInitialStatus() {
        assertThrows(IllegalArgumentException.class, () -> sdk.updatePlan(spanRequest(null), sdkLocalOperator("lims")));
        assertThrows(IllegalArgumentException.class, () -> sdk.updatePlan(SdkPlanRequest.builder()
                        .planId(21L)
                        .planName("x")
                        .qcType(SdkQcType.SPAN_CHECK)
                        .instruments(Collections.singletonList(SdkInstrument.SO2))
                        .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                        .params(SpanParams.builder().concentration(ppbQuantity("400.00")).build())
                        .initialStatus(SdkPlanStatus.PAUSED)
                        .build(),
                sdkLocalOperator("lims")));
        verify(planService, never()).save(any(), anyString());
    }

    @Test
    void updatePlan_mapsIdThrough() {
        QcmPlan saved = plan(21L, "ACTIVE", "DAILY", "{\"hour\":8,\"minute\":30}");
        when(planService.save(any(), eq("lims"))).thenReturn(saved);

        sdk.updatePlan(spanRequest(21L), sdkLocalOperator("lims"));

        ArgumentCaptor<PlanSaveDto> dto = ArgumentCaptor.forClass(PlanSaveDto.class);
        verify(planService).save(dto.capture(), eq("lims"));
        assertEquals(Long.valueOf(21L), dto.getValue().getId());
    }

    @Test
    void updatePlan_serviceRejectionMessagePropagatesVerbatim() {
        // 校验/状态机拒绝单一事实源在 service 保存链：SDK 不改写消息（消费方看到与 REST 逐字一致）
        when(planService.save(any(), eq("lims")))
                .thenThrow(new IllegalArgumentException("已完成（FINISHED）的计划不可编辑，仅可删除（FR-01-19）"));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.updatePlan(spanRequest(21L), sdkLocalOperator("lims")));
        assertTrue(ex.getMessage().contains("不可编辑"));
    }

    @Test
    void enablePlanAndPausePlan_fallThroughStatusMachineAndReturnFreshSetting() {
        QcmPlan active = plan(9L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        QcmPlan paused = plan(9L, "PAUSED", "DAILY", "{\"hour\":1,\"minute\":0}");
        when(planService.selectById(9L)).thenReturn(active, paused);

        SdkPlanSetting enabled = sdk.enablePlan(9L, sdkLocalOperator("lims"));
        verify(planService).changeStatus(9L, "ACTIVE", "lims");
        assertEquals(SdkPlanStatus.ACTIVE, enabled.getStatus());

        SdkPlanSetting pausedAgain = sdk.pausePlan(9L, sdkLocalOperator("lims"));
        verify(planService).changeStatus(9L, "PAUSED", "lims");
        assertEquals(SdkPlanStatus.PAUSED, pausedAgain.getStatus());
    }

    @Test
    void enablePlan_serviceRejectionsPropagateVerbatim() {
        when(planService.selectById(9L)).thenReturn(plan(9L, "FINISHED", "DAILY", "{\"hour\":1,\"minute\":0}"));
        doThrow(new IllegalArgumentException("已完成（FINISHED）的计划不可变更状态，仅可删除"))
                .when(planService).changeStatus(9L, "ACTIVE", "lims");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.enablePlan(9L, sdkLocalOperator("lims")));
        assertTrue(ex.getMessage().contains("不可变更状态"));

        doThrow(new IllegalArgumentException("计划不存在: 8")).when(planService).changeStatus(eq(8L), anyString(), anyString());
        assertThrows(IllegalArgumentException.class, () -> sdk.enablePlan(8L, sdkLocalOperator("lims")));
    }

    @Test
    void enablePlanAndPausePlan_requireOperator() {
        assertThrows(IllegalArgumentException.class, () -> sdk.enablePlan(9L, null));
        assertThrows(IllegalArgumentException.class, () -> sdk.pausePlan(9L, null));
        verify(planService, never()).changeStatus(anyLong(), anyString(), anyString());
    }

    @Test
    void deletePlan_passesCallerAndPropagatesMissingPlanIae() {
        sdk.deletePlan(9L, sdkLocalOperator("lims"));
        verify(planService).delete(9L, "lims");

        doThrow(new IllegalArgumentException("计划不存在: 9")).when(planService).delete(9L, "lims");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.deletePlan(9L, sdkLocalOperator("lims")));
        assertTrue(ex.getMessage().contains("计划不存在"));
    }

    @Test
    void deletePlan_missingOperatorRejected() {
        assertThrows(IllegalArgumentException.class, () -> sdk.deletePlan(9L, null));
        verify(planService, never()).delete(anyLong(), anyString());
    }

    @Test
    void getPlan_returnsSetting() {
        QcmPlan existing = plan(9L, "PAUSED", "DAILY", "{\"hour\":1,\"minute\":0}");
        when(planService.selectById(9L)).thenReturn(existing);

        SdkPlanSetting s = sdk.getPlan(9L);

        assertEquals(9L, s.getPlanId());
        assertEquals(SdkPlanStatus.PAUSED, s.getStatus());
        assertFalse(s.isEnabled());
    }

    @Test
    void getPlan_missingPlanIaeFromService() {
        when(planService.selectById(9L)).thenThrow(new IllegalArgumentException("计划不存在: 9"));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> sdk.getPlan(9L));
        assertTrue(ex.getMessage().contains("计划不存在"));
    }

    @Test
    void getPlan_badScheduleConfigFailsLoudNotSilentNull() {
        when(planService.selectById(9L)).thenReturn(plan(9L, "ACTIVE", "DAILY", "{not-json}"));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> sdk.getPlan(9L));
        assertTrue(ex.getMessage().contains("调度配置无法解析"));
    }

    /**
     * 结构一致性锁（计划 DTO 类型化设计稿 §3）：保存请求的 schedule/params 与回读 equals——
     * 保存行按 REST 保存链同规则手工落形态（config JSON 与服务端 toScheduleConfigJson 同构，
     * 浓度列落内部 ppb 原值），读回装配反解出的对象必须与请求同一形态。
     */
    @Test
    void createPlan_readBackScheduleAndParamsEqualRequest() {
        SdkPlanRequest request = SdkPlanRequest.builder()
                .planName("weekly-span")
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .planStartTime(Instant.parse("2026-12-01T00:00:00Z"))
                .planEndTime(Instant.parse("2027-01-01T00:00:00Z"))
                .schedule(WeeklySchedule.of(LocalTime.of(6, 48), EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), 2))
                .params(SpanParams.builder()
                        .concentration(ppbQuantity("400.00"))
                        .manualZeroDrift(ppbQuantity("0.50"))
                        .flowRate(lpmQuantity("4"))
                        .calibrationPolicy(SdkCalibrationPolicy.CALIBRATE_LOW_DRIFT)
                        .sameDayPriority(SdkSameDayPriority.HIGH)
                        .build())
                .build();
        QcmPlan row = plan(33L, "ACTIVE", "WEEKLY",
                "{\"hour\":6,\"minute\":48,\"weekdays\":[1,3],\"intervalWeeks\":2,\"anchorDate\":\"2026-12-01T00:00:00Z\"}");
        row.setQcType("span_check");
        row.setInstruments("[\"SO2\"]");
        row.setCalibrationPolicy("CALIBRATE_LOW_DRIFT");
        row.setSameDayPriority("HIGH");
        row.setConcentrationPpb(new BigDecimal("400.00"));
        row.setZeroResponseManualPpb(new BigDecimal("0.50"));
        row.setFlowRateLpm(new BigDecimal("4"));
        when(planService.save(any(), eq("lims"))).thenReturn(row);
        when(planService.selectById(33L)).thenReturn(row);

        SdkPlanSetting created = sdk.createPlan(request, sdkLocalOperator("lims"));
        SdkPlanSetting readBack = sdk.getPlan(33L);

        assertEquals(request.getSchedule(), created.getSchedule());
        assertEquals(request.getParams(), created.getParams());
        assertEquals(request.getSchedule(), readBack.getSchedule());
        assertEquals(request.getParams(), readBack.getParams());
    }

    /**
     * 写→读一致性走真实服务链：上一条用例的行夹具是手工构造（mock 自证），本用例用真
     * {@link QcmPlanServiceImpl}（真校验器、真 toScheduleConfigJson 落列形态、真 decorate）
     * 保存一条 DAILY 计划，再经 SDK 读回断言 schedule/params equals——保存链任何一环
     * （落列映射/config JSON 形态/读回反解）变形即红。
     */
    @Test
    void createPlan_realServiceWriteThenSdkReadBackKeepsScheduleAndParamsEqual() {
        QcmPlanMapper planMapper = mock(QcmPlanMapper.class);
        QcmPlanScheduler scheduler = mock(QcmPlanScheduler.class);
        AtomicReference<QcmPlan> stored = new AtomicReference<>();
        // insert 无自增回填：测试缝里赋 id；selectById 返回同一实体（等价于真实库的自增+回读）
        when(planMapper.insert(any(QcmPlan.class))).thenAnswer(inv -> {
            QcmPlan row = inv.getArgument(0, QcmPlan.class);
            row.setId(51L);
            stored.set(row);
            return 1;
        });
        when(planMapper.selectById(51L)).thenAnswer(inv -> stored.get());
        QcmPlanServiceImpl realPlanService = new QcmPlanServiceImpl(planMapper, scheduler,
                mock(QcmExecutionOrchestrator.class), new PlanParamValidator(), mock(EcatCore.class),
                Clock.fixed(Instant.parse("2026-12-24T00:00:00Z"), ZoneOffset.UTC));
        QualityControlSdkImpl sdkWithRealService = new QualityControlSdkImpl(orchestrator, recordService,
                recordMapper, new PlanParamValidator(), phaseMapper, keyParamMapper, pointMapper, realPlanService);

        SdkPlanRequest request = SdkPlanRequest.builder()
                .planName("daily-span-real")
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                .params(SpanParams.builder()
                        .concentration(ppbQuantity("400.00"))
                        .manualZeroDrift(ppbQuantity("0.50"))
                        .flowRate(lpmQuantity("4"))
                        .calibrationPolicy(SdkCalibrationPolicy.CALIBRATE_LOW_DRIFT)
                        .sameDayPriority(SdkSameDayPriority.HIGH)
                        .build())
                .build();

        SdkPlanSetting created = sdkWithRealService.createPlan(request, sdkLocalOperator("lims"));
        SdkPlanSetting readBack = sdkWithRealService.getPlan(51L);

        assertEquals(request.getSchedule(), created.getSchedule());
        assertEquals(request.getParams(), created.getParams());
        assertEquals(request.getSchedule(), readBack.getSchedule());
        assertEquals(request.getParams(), readBack.getParams());
        // schedule_config 确为服务端 toScheduleConfigJson 的落列形态（DAILY 只落 wall time）
        assertEquals("{\"hour\":8,\"minute\":30}", stored.get().getScheduleConfig());
    }

    /**
     * toRequest 读→改→写闭环走真实服务链：getPlan 读回 → {@code toRequest().toBuilder()} 改名 →
     * updatePlan 写回 → getPlan 断言 schedule/params equals、planName 已改。DAILY 与 INTERVAL
     * 各覆盖一次——INTERVAL 读回带服务端锚点，须验证 toRequest 重建为请求形态（锚点置 null）
     * 写回不被拒、读回锚点按 planStartTime 重新派生一致。
     */
    @Test
    void getPlan_toRequest_thenUpdatePlan_roundTripsScheduleAndParams() {
        QcmPlanMapper planMapper = mock(QcmPlanMapper.class);
        QcmPlanScheduler scheduler = mock(QcmPlanScheduler.class);
        Map<Long, QcmPlan> storedById = new HashMap<>();
        AtomicLong seq = new AtomicLong(60L);
        // insert 无自增回填：测试缝里赋 id；updateAll=整行替换（等价真实库全列 UPDATE），selectById 回读
        when(planMapper.insert(any(QcmPlan.class))).thenAnswer(inv -> {
            QcmPlan row = inv.getArgument(0, QcmPlan.class);
            row.setId(seq.incrementAndGet());
            storedById.put(row.getId(), row);
            return 1;
        });
        when(planMapper.updateAll(any(QcmPlan.class))).thenAnswer(inv -> {
            QcmPlan row = inv.getArgument(0, QcmPlan.class);
            storedById.put(row.getId(), row);
            return 1;
        });
        when(planMapper.selectById(anyLong())).thenAnswer(inv -> storedById.get(inv.getArgument(0, Long.class)));
        QcmPlanServiceImpl realPlanService = new QcmPlanServiceImpl(planMapper, scheduler,
                mock(QcmExecutionOrchestrator.class), new PlanParamValidator(), mock(EcatCore.class),
                Clock.fixed(Instant.parse("2026-12-24T00:00:00Z"), ZoneOffset.UTC));
        QualityControlSdkImpl sdkWithRealService = new QualityControlSdkImpl(orchestrator, recordService,
                recordMapper, new PlanParamValidator(), phaseMapper, keyParamMapper, pointMapper, realPlanService);
        SdkOperator operator = sdkLocalOperator("lims");

        // DAILY：读回 → toRequest 改名 → 写回，schedule/params equals、名称已改
        sdkWithRealService.createPlan(SdkPlanRequest.builder()
                .planName("daily-span-real")
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .schedule(DailySchedule.of(LocalTime.of(8, 30)))
                .params(SpanParams.builder()
                        .concentration(ppbQuantity("400.00"))
                        .flowRate(lpmQuantity("4"))
                        .build())
                .build(), operator);
        SdkPlanSetting dailyRead = sdkWithRealService.getPlan(61L);
        SdkPlanRequest dailyEdit = dailyRead.toRequest().toBuilder().planName("daily-renamed").build();
        assertEquals(61L, dailyEdit.getPlanId());
        assertNull(dailyEdit.getInitialStatus());
        sdkWithRealService.updatePlan(dailyEdit, operator);
        SdkPlanSetting dailyReadBack = sdkWithRealService.getPlan(61L);
        assertEquals("daily-renamed", dailyReadBack.getPlanName());
        assertEquals(dailyRead.getSchedule(), dailyReadBack.getSchedule());
        assertEquals(dailyRead.getParams(), dailyReadBack.getParams());

        // INTERVAL：读回带服务端锚点 → toRequest 重建为请求形态（锚点 null，请求侧拒收锚）→ 写回不被拒
        sdkWithRealService.createPlan(SdkPlanRequest.builder()
                .planName("interval-span-real")
                .qcType(SdkQcType.SPAN_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.SO2))
                .planStartTime(Instant.parse("2026-12-01T00:00:00Z"))
                .schedule(IntervalSchedule.of(2, LocalTime.of(8, 0)))
                .params(SpanParams.builder()
                        .concentration(ppbQuantity("400.00"))
                        .flowRate(lpmQuantity("4"))
                        .build())
                .build(), operator);
        SdkPlanSetting intervalRead = sdkWithRealService.getPlan(62L);
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"),
                ((IntervalSchedule) intervalRead.getSchedule()).getAnchorDate());
        SdkPlanRequest intervalEdit = intervalRead.toRequest().toBuilder().planName("interval-renamed").build();
        assertEquals(IntervalSchedule.of(2, LocalTime.of(8, 0)), intervalEdit.getSchedule());
        assertNull(intervalEdit.getInitialStatus());
        sdkWithRealService.updatePlan(intervalEdit, operator);
        SdkPlanSetting intervalReadBack = sdkWithRealService.getPlan(62L);
        assertEquals("interval-renamed", intervalReadBack.getPlanName());
        // 写回后锚点按同一 planStartTime 重新派生，读回形态 equals 不变
        assertEquals(intervalRead.getSchedule(), intervalReadBack.getSchedule());
        assertEquals(intervalRead.getParams(), intervalReadBack.getParams());
    }

    /** 一次性立刻执行读回 OnceSchedule 立即形态（at=null），与请求 immediate() equals。 */
    @Test
    void createPlan_onceImmediateRoundTripsAsImmediateSchedule() {
        SdkPlanRequest request = SdkPlanRequest.builder()
                .planName("once-now")
                .qcType(SdkQcType.PRECISION_CHECK)
                .instruments(Collections.singletonList(SdkInstrument.CO))
                .schedule(OnceSchedule.immediate())
                .params(PrecisionParams.builder().build())
                .build();
        QcmPlan row = plan(34L, "ACTIVE", "ONCE", "{\"hour\":0,\"minute\":0,\"onceMode\":\"IMMEDIATE\"}");
        row.setQcType("precision_check");
        when(planService.save(any(), eq("lims"))).thenReturn(row);
        when(planService.selectById(34L)).thenReturn(row);

        SdkPlanSetting created = sdk.createPlan(request, sdkLocalOperator("lims"));

        ArgumentCaptor<PlanSaveDto> dto = ArgumentCaptor.forClass(PlanSaveDto.class);
        verify(planService).save(dto.capture(), eq("lims"));
        assertEquals("IMMEDIATE", dto.getValue().getOnceMode());
        assertNull(dto.getValue().getOnceAt());
        assertEquals(OnceSchedule.immediate(), created.getSchedule());
    }

    @Test
    void queryPlans_filterMapsToStoredVocabulary() {
        // qcm_plan 词汇：qc_type=snake_case name、instruments=仪器名（非记录侧数字码）
        when(planService.selectList(any())).thenReturn(Collections.emptyList());

        sdk.queryPlansByFilter(SdkPlanFilter.builder()
                .planId(5L)
                .qcType(SdkQcType.SPAN_CHECK)
                .instrument(SdkInstrument.CO)
                .enabled(Boolean.TRUE)
                .build());

        ArgumentCaptor<QcmPlan> captor = ArgumentCaptor.forClass(QcmPlan.class);
        verify(planService).selectList(captor.capture());
        assertEquals(Long.valueOf(5L), captor.getValue().getId());
        assertEquals("span_check", captor.getValue().getQcType());
        assertEquals("CO", captor.getValue().getInstrument());
        assertEquals(Boolean.TRUE, captor.getValue().getEnabled());
        assertNull(captor.getValue().getStatus());
    }

    @Test
    void queryPlans_emptyOrNullFilterSetsNoConditionAndReturnsFinishedToo() {
        QcmPlan active = plan(1L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        QcmPlan finished = plan(2L, "FINISHED", "ONCE", "{\"onceAt\":\"2026-01-01T00:00:00Z\"}");
        when(planService.selectList(any())).thenReturn(Arrays.asList(active, finished));

        assertEquals(2, sdk.queryPlansByFilter(SdkPlanFilter.builder().build()).size());
        assertEquals(2, sdk.queryPlansByFilter(null).size());

        ArgumentCaptor<QcmPlan> captor = ArgumentCaptor.forClass(QcmPlan.class);
        verify(planService, org.mockito.Mockito.times(2)).selectList(captor.capture());
        assertNull(captor.getAllValues().get(0).getEnabled());
        assertNull(captor.getAllValues().get(1).getQcType());
    }

    @Test
    void queryPlans_mapsDetectionParamsAndAuditFields() {
        QcmPlan plan = plan(7L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        plan.setQcType("span_check");
        plan.setInstruments("[\"SO2\"]");
        plan.setCalibrationPolicy("CALIBRATE_LOW_DRIFT");
        plan.setSameDayPriority("HIGH");
        plan.setConcentrationPpb(new BigDecimal("450"));
        plan.setFlowRateLpm(new BigDecimal("1.5"));
        plan.setZeroResponseManualPpb(new BigDecimal("0.5"));
        plan.setDurationOverrides("{\"stableWindowSize\":5,\"stableThresholdPpb\":2.5}");
        plan.setPlanStartTime(Instant.parse("2026-01-01T00:00:00Z"));
        plan.setPlanEndTime(Instant.parse("2026-12-31T00:00:00Z"));
        plan.setNextFireTime(Instant.parse("2026-12-24T01:00:00Z"));
        plan.setLastFireTime(Instant.parse("2026-12-23T01:00:00Z"));
        plan.setCreatedBy("alice");
        plan.setUpdatedBy("bob");
        plan.setCreateTime(Instant.parse("2026-12-01T00:00:00Z"));
        plan.setUpdateTime(Instant.parse("2026-12-02T00:00:00Z"));
        when(planService.selectList(any())).thenReturn(Collections.singletonList(plan));

        SdkPlanSetting s = sdk.queryPlansByFilter(SdkPlanFilter.builder().build()).get(0);

        SpanParams params = (SpanParams) s.getParams();
        assertEquals(SdkCalibrationPolicy.CALIBRATE_LOW_DRIFT, params.getCalibrationPolicy());
        assertEquals(SdkSameDayPriority.HIGH, params.getSameDayPriority());
        // 浓度/漂移经量工厂按 SO₂ 规则成量（ppb 2 位，与 measurement 同源）
        assertEquals(0, params.getConcentration().getValue().compareTo(new BigDecimal("450")));
        assertEquals("AirVolumeUnit.PPB", params.getConcentration().getUnit());
        assertEquals("ppb", params.getConcentration().getUnitName());
        assertEquals(2, params.getConcentration().getDecimals());
        assertEquals(0, params.getManualZeroDrift().getValue().compareTo(new BigDecimal("0.5")));
        assertEquals("L/min", params.getFlowRate().getUnitName());
        assertEquals(0, params.getFlowRate().getValue().compareTo(new BigDecimal("1.5")));
        assertEquals(Integer.valueOf(5), s.getDurationOverrides().get(SdkDurationKey.STABLE_WINDOW_SIZE));
        assertEquals(2.5, s.getDurationOverrides().get(SdkDurationKey.STABLE_THRESHOLD_PPB).doubleValue(), 1e-9);
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), s.getPlanStartTime());
        assertEquals(Instant.parse("2026-12-31T00:00:00Z"), s.getPlanEndTime());
        assertEquals(Instant.parse("2026-12-24T01:00:00Z"), s.getNextFireTime());
        assertEquals(Instant.parse("2026-12-23T01:00:00Z"), s.getLastFireTime());
        assertEquals("alice", s.getCreateBy());
        assertEquals("bob", s.getUpdateBy());
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), s.getCreateTime());
        assertEquals(Instant.parse("2026-12-02T00:00:00Z"), s.getUpdateTime());
    }

    @Test
    void queryPlans_mapsPointPercentsAndAuditSpanParamsByKind() {
        QcmPlan multi = plan(71L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        multi.setQcType("multi_check");
        multi.setPointPercents("[0.2,0.4,0.8]");
        QcmPlan audit = plan(72L, "ACTIVE", "DAILY", "{\"hour\":2,\"minute\":0}");
        audit.setQcType("audit_span_check");
        audit.setInstruments("[\"CO\"]");
        audit.setConcentrationPpb(new BigDecimal("2000"));
        QcmPlan zero = plan(73L, "ACTIVE", "DAILY", "{\"hour\":3,\"minute\":0}");
        zero.setQcType("zero_check");
        zero.setCalibrationPolicy("STANDARD");
        when(planService.selectList(any())).thenReturn(Arrays.asList(multi, audit, zero));

        List<SdkPlanSetting> result = sdk.queryPlansByFilter(SdkPlanFilter.builder().build());

        MultiPointParams multiParams = (MultiPointParams) result.get(0).getParams();
        assertEquals(3, multiParams.getPointPercents().size());
        assertEquals(0, multiParams.getPointPercents().get(0).getValue().compareTo(new BigDecimal("20")));
        assertEquals("RatioUnit.PERCENT", multiParams.getPointPercents().get(0).getUnit());

        AuditSpanParams auditParams = (AuditSpanParams) result.get(1).getParams();
        // CO 原生单位 ppm 3 位（量工厂按气种规则换算修约）
        assertEquals("AirVolumeUnit.PPM", auditParams.getConcentration().getUnit());
        assertEquals(0, auditParams.getConcentration().getValue().compareTo(new BigDecimal("2")));
        assertEquals(3, auditParams.getConcentration().getDecimals());

        ZeroParams zeroParams = (ZeroParams) result.get(2).getParams();
        assertEquals(SdkCalibrationPolicy.STANDARD, zeroParams.getCalibrationPolicy());
    }

    @Test
    void queryPlans_nullSparseParamsStayNull() {
        QcmPlan plan = plan(7L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        when(planService.selectList(any())).thenReturn(Collections.singletonList(plan));

        SdkPlanSetting s = sdk.queryPlansByFilter(SdkPlanFilter.builder().build()).get(0);

        ZeroParams params = (ZeroParams) s.getParams();
        assertNull(params.getCalibrationPolicy());
        assertNull(params.getFlowRate());
        assertNull(params.getSameDayPriority());
        // 5.2.0 扁平参数字段同源为 null
        assertNull(s.getCalibrationPolicy());
        assertNull(s.getSameDayPriority());
        assertNull(s.getConcentrationPpb());
        assertNull(s.getFlowRateLpm());
        assertNull(s.getPointPercents());
        assertNull(s.getZeroResponseManualPpb());
        assertNull(s.getDurationOverrides());
    }

    @Test
    void queryPlans_unknownPolicyVocabularyFailsFastWithPlanContext() {
        QcmPlan plan = plan(7L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        plan.setCalibrationPolicy("MYSTERY");
        when(planService.selectList(any())).thenReturn(Collections.singletonList(plan));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.queryPlansByFilter(SdkPlanFilter.builder().build()));
        assertTrue(ex.getMessage().contains("校准策略"));
        assertTrue(ex.getMessage().contains("MYSTERY"));
    }

    @Test
    void queryPlans_unknownDurationKeyFailsFastWithPlanContext() {
        QcmPlan plan = plan(7L, "ACTIVE", "DAILY", "{\"hour\":1,\"minute\":0}");
        plan.setDurationOverrides("{\"notAKey\":5}");
        when(planService.selectList(any())).thenReturn(Collections.singletonList(plan));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.queryPlansByFilter(SdkPlanFilter.builder().build()));
        assertTrue(ex.getMessage().contains("未知时长键"));
        assertTrue(ex.getMessage().contains("notAKey"));
    }

    @Test
    void runPlan_acceptedReplyCarriesHandles() {
        when(planService.runNow(9L, "lims"))
                .thenReturn(BatchResult.accepted("batch-run", Collections.singletonList(31L), "req-run"));

        SdkTriggerReply reply = sdk.runPlan(9L, sdkLocalOperator("lims"));

        assertTrue(reply.isAccepted());
        assertEquals(SdkReason.ACCEPTED, reply.getReason());
        assertEquals("batch-run", reply.getBatchId());
        assertEquals(Collections.singletonList(31L), reply.getRecordIds());
        assertEquals("req-run", reply.getTriggerRequestId());
    }

    @Test
    void runPlan_busyWithRejectPolicyReturnsBusyConflict() {
        when(planService.runNow(9L, "lims"))
                .thenReturn(BatchResult.rejectedBusyConflict("batch-busy", Arrays.asList(1L, 2L), "req-busy"));

        SdkTriggerReply reply = sdk.runPlan(9L, sdkLocalOperator("lims"));

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.BUSY_CONFLICT, reply.getReason());
        assertEquals("batch-busy", reply.getBatchId());
        assertTrue(reply.getMessage().contains("FAILED"));
    }

    @Test
    void runPlan_executorNotReadyReturnsExecutorTypeNotReady() {
        when(planService.runNow(9L, "lims"))
                .thenReturn(BatchResult.rejectedExecutorTypeNotReady("batch-nr", Collections.singletonList(3L), "req-nr"));

        SdkTriggerReply reply = sdk.runPlan(9L, sdkLocalOperator("lims"));

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.EXECUTOR_TYPE_NOT_READY, reply.getReason());
    }

    @Test
    void runPlan_missingOrFinishedPlanPropagatesIae() {
        when(planService.runNow(9L, "lims")).thenThrow(new IllegalArgumentException("计划不存在: 9"));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sdk.runPlan(9L, sdkLocalOperator("lims")));
        assertTrue(ex.getMessage().contains("计划不存在"));
    }

    @Test
    void runPlan_requiresOperator() {
        assertThrows(IllegalArgumentException.class, () -> sdk.runPlan(9L, null));
        verify(planService, never()).runNow(anyLong(), anyString());
    }

    // ===== queryResults(SdkResultQuery)（分型分页读面） =====

    @Test
    @SuppressWarnings("unchecked")
    void pagedQuery_passesTypeCodesAndZeroBasedOffsetToMapper() {
        QcmRecord row = record(61, 2);
        row.setQualityControlType("0");
        when(recordMapper.selectByFilterPaged(any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(Collections.singletonList(row));
        Instant begin = Instant.parse("2026-12-01T00:00:00Z");
        Instant end = Instant.parse("2026-12-23T00:00:00Z");

        List<SdkExecutionResult<ZeroCheckMeasurement>> page = sdk.queryResultsByFilter(
                SdkResultQuery.<ZeroCheckMeasurement>builder(ZeroCheckMeasurement.class)
                        .timeRange(begin, end)
                        .qcType(SdkQcType.ZERO_CHECK)
                        .instrument(SdkInstrument.SO2)
                        .executionStatus(SdkExecutionStatus.SUCCESS)
                        .page(50, 2)
                        .build());

        assertEquals(1, page.size());
        assertEquals(61L, page.get(0).getRecordId());
        ArgumentCaptor<Instant> beginCap = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> endCap = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<List<String>> qcCap = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<String> instrCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Integer> statusCap = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> limitCap = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> offsetCap = ArgumentCaptor.forClass(Integer.class);
        verify(recordMapper).selectByFilterPaged(beginCap.capture(), endCap.capture(), qcCap.capture(),
                instrCap.capture(), isNull(), isNull(), isNull(), statusCap.capture(),
                limitCap.capture(), offsetCap.capture());
        assertEquals(begin, beginCap.getValue());
        assertEquals(end, endCap.getValue());
        // 用户 qcType 子过滤 → 单元素码集
        assertEquals(Collections.singletonList("0"), qcCap.getValue());
        assertEquals("1", instrCap.getValue());
        assertEquals(Integer.valueOf(2), statusCap.getValue());
        assertEquals(Integer.valueOf(50), limitCap.getValue());
        // 0 基 index：第 2 页 offset = 2×50（D38 翻页契约）
        assertEquals(Integer.valueOf(100), offsetCap.getValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void pagedQuery_withoutQcTypeSubFilter_scopesTypeCodesToMeasurementKind() {
        when(recordMapper.selectByFilterPaged(any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(Collections.emptyList());
        sdk.queryResultsByFilter(SdkResultQuery.<ZeroCheckMeasurement>builder(ZeroCheckMeasurement.class)
                .batchId("b").page(10, 0).build());
        ArgumentCaptor<List<String>> qcCap = ArgumentCaptor.forClass(List.class);
        verify(recordMapper).selectByFilterPaged(isNull(), isNull(), qcCap.capture(),
                isNull(), eq("b"), isNull(), isNull(), isNull(), anyInt(), anyInt());
        // 不带 qcType 子过滤 → 分型全集圈定（零点族 4 类型码），混型行在 SQL 边界消除
        assertEquals(4, qcCap.getValue().size());
        assertEquals(new java.util.HashSet<>(Arrays.asList("0", "7", "8", "10")),
                new java.util.HashSet<>(qcCap.getValue()));
    }

    @Test
    void getExecutionResult_successRowCarriesTypedMeasurementWithFactoryUnits() {
        QcmRecord row = record(62, 2);
        row.setQualityControlType("0");
        row.setParameter("4");
        row.setMonitoringData(new BigDecimal("25000.0"));
        row.setExecutionLog("{\"result\": {\"stdValue\": 0, \"deviceValue\": 25000.0}, \"statusMap\": {\"isPass\": true}}");
        when(recordService.selectQcmRecordById(62L)).thenReturn(row);
        when(pointMapper.selectByRecordId(62L)).thenReturn(Collections.emptyList());
        when(phaseMapper.selectByRecordId(62L)).thenReturn(Collections.emptyList());
        when(keyParamMapper.selectByRecordId(62L)).thenReturn(Collections.emptyList());

        SdkExecutionResult result = sdk.getExecutionResult(62L);

        assertTrue(result.getMeasurement() instanceof ZeroCheckMeasurement);
        ZeroCheckMeasurement zero = (ZeroCheckMeasurement) result.getMeasurement();
        // 同源断言（SDK 面）：旧扁平字段=落库原值（ppb），measurement=工厂修约值（CO 25.000 ppm）
        assertEquals(new BigDecimal("25000.0"), result.getJudgement().getDeviceValue());
        assertEquals(new BigDecimal("25.000"), zero.getReading().getValue().getValue());
        assertEquals("ppm", zero.getReading().getValue().getUnitName());
        assertTrue(result.measurementIfPresent().isPresent());
    }

    @Test
    void getExecutionResult_nonSuccessAndLegacyRowsHaveNullMeasurement() {
        QcmRecord running = record(63, 1);
        running.setExecutionLog("校准任务执行中...");
        when(recordService.selectQcmRecordById(63L)).thenReturn(running);
        when(pointMapper.selectByRecordId(63L)).thenReturn(Collections.emptyList());
        when(phaseMapper.selectByRecordId(63L)).thenReturn(Collections.emptyList());
        when(keyParamMapper.selectByRecordId(63L)).thenReturn(Collections.emptyList());
        assertNull(sdk.getExecutionResult(63L).getMeasurement());
        assertFalse(sdk.getExecutionResult(63L).measurementIfPresent().isPresent());

        // 历史遗留行（calibration_check）：qcType=null 的既有如实语义 → measurement null
        QcmRecord legacy = record(64, 2);
        legacy.setQualityControlType(QualityControlTypeEnum.LEGACY_CALIBRATION_CHECK_TYPE);
        when(recordService.selectQcmRecordById(64L)).thenReturn(legacy);
        when(pointMapper.selectByRecordId(64L)).thenReturn(Collections.emptyList());
        when(phaseMapper.selectByRecordId(64L)).thenReturn(Collections.emptyList());
        when(keyParamMapper.selectByRecordId(64L)).thenReturn(Collections.emptyList());
        SdkExecutionResult legacyResult = sdk.getExecutionResult(64L);
        assertNull(legacyResult.getQcType());
        assertNull(legacyResult.getMeasurement());
    }

    @Test
    void pagedQuery_sizeOverLimitRejectedWithSharedLimitConstant() {
        // 上限 500 与既有 queryResults(ResultFilter) 同一常数（QUERY_RESULT_LIMIT），不新造数
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> sdk.queryResultsByFilter(
                SdkResultQuery.<ZeroCheckMeasurement>builder(ZeroCheckMeasurement.class)
                        .batchId("b")
                        .page(501, 0)
                        .build()));
        assertTrue(ex.getMessage().contains("500"));
        verify(recordMapper, never()).selectByFilterPaged(any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void pagedQuery_nullQueryRejected() {
        assertThrows(IllegalArgumentException.class, () -> sdk.queryResultsByFilter(null));
        verify(recordMapper, never()).selectByFilterPaged(any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt());
    }

    private static QcmPlan plan(long id, String status, String scheduleType, String scheduleConfig) {
        QcmPlan p = new QcmPlan();
        p.setId(id);
        p.setPlanName("plan-" + id);
        p.setQcType("zero_check");
        p.setInstruments("[\"CO\"]");
        p.setScheduleType(scheduleType);
        p.setScheduleConfig(scheduleConfig);
        p.setStatus(status);
        return p;
    }

    // ===== stop / queryRunning（§5） =====

    private static SdkStopRequest stopRequest(Long recordId, String batchId, String triggerRequestId,
                                              boolean allRunning, SdkOperator operator) {
        return SdkStopRequest.builder()
                .recordId(recordId)
                .batchId(batchId)
                .triggerRequestId(triggerRequestId)
                .allRunning(allRunning)
                .operator(operator)
                .build();
    }

    /** 批次上下文桩：stop/queryRunning 的业务字段都按 batchId 读记录行组装。 */
    private void stubBatchRows(String batchId, QcmRecord... rows) {
        when(recordMapper.selectByBatchId(batchId)).thenReturn(Arrays.asList(rows));
    }

    @Test
    void stopAcceptedCarriesBatchContextAndDisplayOperator() {
        QcmRecord first = record(11L, 1);
        first.setQualityControlType("1");
        QcmRecord second = record(12L, 1);
        second.setQualityControlType("1");
        stubBatchRows("batch-s1", first, second);
        when(orchestrator.stopExecution(eq(11L), isNull(), isNull(), eq(false), eq("scada@10.0.0.1:5025")))
                .thenReturn(StopOutcome.initiated("质控记录已中止", "batch-s1", Arrays.asList(11L, 12L)));

        SdkStopReply reply = sdk.stop(stopRequest(11L, null, null, false,
                SdkOperator.builder().sourceType(SdkOperatorSource.PLATFORM)
                        .name("scada").ip("10.0.0.1").port(5025).build()));

        assertTrue(reply.isAccepted());
        assertEquals(SdkReason.STOP_INITIATED, reply.getReason());
        assertEquals("batch-s1", reply.getBatchId());
        assertEquals(Arrays.asList(11L, 12L), reply.getRecordIds());
        assertEquals(SdkQcType.SPAN_CHECK, reply.getQcType());
        assertEquals(Arrays.asList(SdkInstrument.SO2, SdkInstrument.SO2), reply.getInstruments());
        assertNotNull(reply.getStartTime());
        assertTrue(reply.getMessage().contains("质控记录已中止"));
        assertTrue(reply.getMessage().contains("queryExecution"));
    }

    @Test
    void stopAlreadyTerminalRejectedWithBatchContext() {
        QcmRecord settled = record(21L, 2);
        settled.setQualityControlType("1");
        stubBatchRows("batch-s2", settled);
        when(orchestrator.stopExecution(isNull(), eq("batch-s2"), isNull(), eq(false), eq("lims-system")))
                .thenReturn(StopOutcome.alreadySettled("批次已结束，无需中止", "batch-s2", Collections.singletonList(21L)));

        SdkStopReply reply = sdk.stop(stopRequest(null, "batch-s2 ", null, false, sdkLocalOperator("lims-system")));

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.ALREADY_TERMINAL, reply.getReason());
        assertEquals("批次已结束，无需中止", reply.getMessage());
        // 幂等拒绝同样回带批次定位：调用方可辨「停的是哪个批次、为何没停」
        assertEquals("batch-s2", reply.getBatchId());
        assertEquals(Collections.singletonList(21L), reply.getRecordIds());
        assertEquals(SdkQcType.SPAN_CHECK, reply.getQcType());
    }

    @Test
    void stopNothingRunningAndNotFoundHaveNoBatchContext() {
        when(orchestrator.stopExecution(isNull(), isNull(), isNull(), eq(true), eq("lims-system")))
                .thenReturn(StopOutcome.nothingRunning("当前没有运行中的质控执行"));
        SdkStopReply nothing = sdk.stop(stopRequest(null, null, null, true, sdkLocalOperator("lims-system")));
        assertFalse(nothing.isAccepted());
        assertEquals(SdkReason.NOTHING_RUNNING, nothing.getReason());
        assertNull(nothing.getBatchId());
        assertNull(nothing.getRecordIds());
        assertNull(nothing.getQcType());

        when(orchestrator.stopExecution(eq(99L), isNull(), isNull(), eq(false), eq("lims-system")))
                .thenReturn(StopOutcome.notFound("质控记录不存在"));
        SdkStopReply missing = sdk.stop(stopRequest(99L, null, null, false, sdkLocalOperator("lims-system")));
        assertFalse(missing.isAccepted());
        assertEquals(SdkReason.RECORD_NOT_FOUND, missing.getReason());
        assertNull(missing.getBatchId());
    }

    @Test
    void stopMissingOrBlankOperatorRejectedWithoutOrchestratorCall() {
        SdkStopReply noOperator = sdk.stop(stopRequest(11L, null, null, false, null));
        assertEquals(SdkReason.INVALID_PARAM, noOperator.getReason());
        assertFalse(noOperator.isAccepted());

        SdkStopReply blankName = sdk.stop(stopRequest(11L, null, null, false,
                SdkOperator.builder().sourceType(SdkOperatorSource.SDK_LOCAL).name("  ").build()));
        assertEquals(SdkReason.INVALID_PARAM, blankName.getReason());

        SdkStopReply nullRequest = sdk.stop(null);
        assertEquals(SdkReason.INVALID_PARAM, nullRequest.getReason());

        verify(orchestrator, never()).stopExecution(any(), any(), any(), anyBoolean(), any());
    }

    @Test
    void stopAddressingConflictMappedFromOrchestrator() {
        // 寻址唯一真相在编排器：多键同传由其判 INVALID_PARAM，SDK 面只做词汇翻译
        when(orchestrator.stopExecution(any(), any(), any(), anyBoolean(), anyString()))
                .thenReturn(StopOutcome.invalidParam("寻址字段必须且只能提供一个：recordId/batchId/triggerRequestId/allRunning"));

        SdkStopReply reply = sdk.stop(stopRequest(11L, "batch-1", null, false, sdkLocalOperator("lims-system")));

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.INVALID_PARAM, reply.getReason());
        assertNull(reply.getBatchId());
    }

    @Test
    void stopTriggerRequestIdHandleForwardedTrimmed() {
        stubBatchRows("batch-s3", record(31L, 4));
        when(orchestrator.stopExecution(isNull(), isNull(), eq("req-3"), eq(false), eq("lims-system")))
                .thenReturn(StopOutcome.alreadySettled("批次正在终止，无需重复中止", "batch-s3",
                        Collections.singletonList(31L)));

        SdkStopReply reply = sdk.stop(stopRequest(null, null, " req-3 ", false, sdkLocalOperator("lims-system")));

        assertFalse(reply.isAccepted());
        assertEquals(SdkReason.ALREADY_TERMINAL, reply.getReason());
        assertEquals("批次正在终止，无需重复中止", reply.getMessage());
    }

    @Test
    void queryRunningIdleReturnsEmptyList() {
        when(orchestrator.runningBatchId()).thenReturn(null);
        assertTrue(sdk.queryRunning().isEmpty());
    }

    @Test
    void queryRunningMapsRunningBatchRowToExecution() {
        when(orchestrator.runningBatchId()).thenReturn("batch-r");
        QcmRecord first = record(41L, 1);
        first.setBatchId("batch-r");
        first.setQualityControlType("1");
        first.setTriggerRequestId("req-r");
        first.setTaskType(TriggerSource.REMOTE.getCode());
        first.setTriggerUser("scada@10.0.0.1:5025");
        QcmRecord second = record(42L, 1);
        second.setBatchId("batch-r");
        second.setParameter("2");
        stubBatchRows("batch-r", first, second);

        List<SdkRunningExecution> running = sdk.queryRunning();

        assertEquals(1, running.size());
        SdkRunningExecution execution = running.get(0);
        assertEquals("batch-r", execution.getBatchId());
        assertEquals(Arrays.asList(41L, 42L), execution.getRecordIds());
        assertEquals("req-r", execution.getTriggerRequestId());
        assertEquals(SdkQcType.SPAN_CHECK, execution.getQcType());
        // 多仪器批次的受检仪器列表 = 批次各行 parameter 去重前顺序聚合（存储码 "1"/"2" 译为枚举）
        assertEquals(Arrays.asList(SdkInstrument.SO2, SdkInstrument.NO2), execution.getInstruments());
        assertEquals(SdkTriggerSource.REMOTE, execution.getTriggerSource());
        assertEquals("scada@10.0.0.1:5025", execution.getTriggerUser());
    }
}
