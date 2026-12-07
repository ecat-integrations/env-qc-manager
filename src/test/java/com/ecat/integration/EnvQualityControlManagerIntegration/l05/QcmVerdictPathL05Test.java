package com.ecat.integration.EnvQualityControlManagerIntegration.l05;

import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.integration.EnvCalibrationComposerIntegration.CalibrationMode;
import com.ecat.integration.EnvCalibrationComposerIntegration.CalibrationPolicy;
import com.ecat.integration.EnvCalibrationComposerIntegration.CheckResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.CheckStatus;
import com.ecat.integration.EnvCalibrationComposerIntegration.ComposerContext;
import com.ecat.integration.EnvCalibrationComposerIntegration.EnvCalibrationComposerIntegration;
import com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorResultBase;
import com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorType;
import com.ecat.integration.EnvAirDeviceManagerIntegration.EnvAirDeviceManagerIntegration;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.AirDeviceDataSdk;
import com.ecat.integration.EnvCalibrationComposerIntegration.MinuteStatSourceException;
import com.ecat.integration.EnvCalibrationComposerIntegration.MissingDevice;
import com.ecat.integration.EnvCalibrationComposerIntegration.ReadingSourceResolver;
import com.ecat.integration.EnvCalibrationComposerIntegration.ReadingTarget;
import com.ecat.integration.EnvCalibrationComposerIntegration.StableCriteria;
import com.ecat.integration.EnvCalibrationComposerIntegration.StableReading;
import com.ecat.integration.EnvCalibrationComposerIntegration.StabilityTrace;
import com.ecat.integration.EnvCalibrationComposerIntegration.ZeroCheckFlow;
import com.ecat.integration.EnvQualityControlManagerIntegration.EnvQualityControlManagerIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPhase;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordKeyParamMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPhaseMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmPlanMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmRecordService;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.QcmExecutionOrchestrator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ResultSnapshotWriter;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ZeroRecordPairingService;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.QcExecutionRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.EnvQualityControlTask;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ExecutionStatusEnum;
import com.ecat.integration.logicdevice.LogicDevice.LogicDevice;
import com.ecat.integration.logicdevice.LogicState.ILogicAttribute;
import com.ecat.integration.logicdevice.Meta.AttrIdDevice.GasMonitor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.objenesis.ObjenesisStd;

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * L0.5 伪集成层（M7.1，qcm 域首落地）：判定算法验证秒级化（G4 / round4 走查痛点 8）。
 *
 * <p>判定算法外部依赖面笔记（composer 5.0.0 分钟取数形态）：</p>
 * <ul>
 *   <li>判定真身=composer 仓 {@code ZeroCheckFlow}：drift=稳定即停的 ADM 分钟均值 →
 *       {@code CalibrationPolicy.classify(absDrift, passLimit, calibLimit)} 分档
 *       （STANDARD 三档 PASS/NEED_CALIBRATION/EXCEED_LIMIT；CALIBRATE_LOW_DRIFT 两档
 *       合格区内也校）→ CheckResult(status, deviceValue)；NaN 前置拦截保底 NO_DATA。</li>
 *   <li>相位时序=PhaseManager：prepare/setup/check/calibration/recovery 五相位，
 *       nextPhase 记 Instant 时间戳，预估秒数=ctx 参数算术（check=稳定上界+宽限+余量等）。</li>
 *   <li>composer 交互面=isRunning/execute/getRunningExecutor（bridge 经 Object 强转，
 *       设备读写全走 LogicDevice attr）。</li>
 *   <li>qcm 侧=orchestrator 三源触发 → bridge 回调四分支 → 真 EnvQualityControlTask
 *       formatter 出 execution_log JSON → freezeSnapshotFromLog → ResultSnapshotWriter
 *       台账+三子表冻结。</li>
 * </ul>
 *
 * <p>L0.5 分界：设备面（LogicDevice/ILogicAttribute）mock、时长命令参数归零、分钟取数走
 * collectStableReading 覆写缝（预设读数/失败/挂起门三态注入），flow 相位推进、漂移分档、
 * 自动校准、恢复链、回调落库、execution_log 组装、快照冻结全部走生产代码——
 * 原「只有 e2e 能验」的判定路径下沉为秒级单测。</p>
 *
 * @author coffee
 */
class QcmVerdictPathL05Test {

    private static final String GAS = "so2";
    /** 预设读数的取值分钟（值与分钟成对落 CheckResult，本测试只断言值）。 */
    private static final Instant READING_MINUTE = Instant.parse("2026-12-07T08:05:00Z");

    private IQcmRecordService recordService;
    private QcmPlanMapper planMapper;
    private QcmRecordMapper recordMapper;
    private QcmRecordPhaseMapper phaseMapper;
    private QcmRecordKeyParamMapper keyParamMapper;
    private QcmRecordPointMapper pointMapper;
    private EcatCore core;
    private IntegrationRegistry registry;
    private EnvCalibrationComposerIntegration composer;
    private EnvQualityControlManagerIntegration entry;
    private QcmExecutionOrchestrator orchestrator;

    private LogicDevice calibrator;
    private LogicDevice analyzer;
    private ILogicAttribute<?> dispatchCommandAttr;

    /** execute 时启动的真 flow（isRunning/getRunningExecutor 语义源）。 */
    private final AtomicReference<TestableZeroCheckFlow> launchedFlow = new AtomicReference<>();
    /** 最近一次 flow.execute() 返回的结果 future（确定性 await 用）。 */
    private final AtomicReference<CompletableFuture<ExecutorResultBase>> lastFutureRef = new AtomicReference<>();
    /** 每个 flow 使用的 ctx（策略/时长参数按用例装配）。 */
    private final AtomicReference<ComposerContextRef> ctxRef = new AtomicReference<>();

    /**
     * 真 ZeroCheckFlow 的测试面：覆写分钟取数缝 collectStableReading（判定段与校后复测段
     * 的唯一取数入口），按用例注入预设稳定读数、取数失败或挂起门——轮询/判稳/到时的取数
     * 算法不在本测试被测面内，验证的是「composer 判定结果 → qcm 记录结论」链路。
     * delayAsync 不打桩：ctx 命令类时长参数归零后 seconds&lt;=0 自然直通；并发用例用挂起门
     * 作确定性时间墙（无 sleep）。
     */
    static class TestableZeroCheckFlow extends ZeroCheckFlow {
        /** 预设稳定读数队列：判定段、校后复测段按序消费。 */
        private Iterator<StableReading> readings;
        /** 取数失败注入（断连用例）：与真实链路同型的 MinuteStatSourceException。 */
        private RuntimeException readFailure;
        /** 取数挂起门（并发用例）：挂住的 future 由测试手动完成，作确定性时间墙。 */
        private CompletableFuture<StableReading> readingGate;

        TestableZeroCheckFlow(ComposerContext ctx, String gas) {
            super(ctx, gas);
        }

        void injectReadings(List<StableReading> values) {
            this.readings = values.iterator();
        }

        void injectReadFailure(RuntimeException failure) {
            this.readFailure = failure;
        }

        void holdReadingAtGate(CompletableFuture<StableReading> gate) {
            this.readingGate = gate;
        }

        @Override
        protected CompletableFuture<StableReading> collectStableReading(ReadingTarget target, StableCriteria criteria) {
            if (readFailure != null) {
                CompletableFuture<StableReading> failed = new CompletableFuture<>();
                failed.completeExceptionally(readFailure);
                return failed;
            }
            if (readingGate != null) {
                return readingGate;
            }
            // 未预置读数=用例装配缺口：如实失败，不静默复用旧读数掩盖
            if (readings == null || !readings.hasNext()) {
                CompletableFuture<StableReading> failed = new CompletableFuture<>();
                failed.completeExceptionally(new IllegalStateException(
                        "测试未预置稳定读数: 设备=" + target.getLogicDeviceUniqueId() + " 属性=" + target.getAttrId()));
                return failed;
            }
            return CompletableFuture.completedFuture(readings.next());
        }
    }

    /** 用例装配参数（命令类时长归零缺省）：策略 + 取数注入三选一（读数序列 / 失败 / 挂起门）。 */
    private static final class ComposerContextRef {
        final CalibrationPolicy policy;
        final List<StableReading> readings;
        final RuntimeException readFailure;
        final CompletableFuture<StableReading> readingGate;

        ComposerContextRef(CalibrationPolicy policy, List<StableReading> readings) {
            this(policy, readings, null, null);
        }

        ComposerContextRef(CalibrationPolicy policy, List<StableReading> readings,
                           RuntimeException readFailure, CompletableFuture<StableReading> readingGate) {
            this.policy = policy;
            this.readings = readings;
            this.readFailure = readFailure;
            this.readingGate = readingGate;
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        recordService = mock(IQcmRecordService.class);
        planMapper = mock(QcmPlanMapper.class);
        recordMapper = mock(QcmRecordMapper.class);
        phaseMapper = mock(QcmRecordPhaseMapper.class);
        keyParamMapper = mock(QcmRecordKeyParamMapper.class);
        pointMapper = mock(QcmRecordPointMapper.class);
        core = mock(EcatCore.class);
        registry = mock(IntegrationRegistry.class);
        composer = mock(EnvCalibrationComposerIntegration.class);
        entry = new EnvQualityControlManagerIntegration();
        when(core.getIntegrationRegistry()).thenReturn(registry);
        when(registry.getIntegration("integration-env-calibration-composer")).thenReturn(composer);
        when(registry.getIntegration("integration-env-qc-manager")).thenReturn(entry);
        // 触发路径先过「分钟数据源预检」：registry 须能给出 ADM 集成及其数据 SDK
        EnvAirDeviceManagerIntegration adm = mock(EnvAirDeviceManagerIntegration.class);
        when(adm.getAirDeviceDataSdk()).thenReturn(mock(AirDeviceDataSdk.class));
        when(registry.getIntegration("com.ecat:integration-env-air-device-manager")).thenReturn(adm);
        // 模拟 insertBatch 的 useGeneratedKeys id 回填（生产由 DB 驱动回填）
        when(recordService.insertQcmRecordBatch(anyList())).thenAnswer(inv -> {
            List<QcmRecord> inserted = inv.getArgument(0);
            for (int i = 0; i < inserted.size(); i++) {
                inserted.get(i).setId(100L + i);
            }
            return inserted.size();
        });

        calibrator = mockDevice("calibrator-so2", new HashMap<>());
        Map<String, ILogicAttribute<?>> analyzerNamed = new HashMap<>();
        dispatchCommandAttr = commandAttr();
        analyzerNamed.put(GasMonitor.DISPATCH_COMMAND, dispatchCommandAttr);
        analyzerNamed.put(GasMonitor.MANUAL_STATUS, commandAttr());
        analyzer = mockDevice("analyzer-so2", analyzerNamed);

        // 真 formatter + 真 snapshotWriter：execution_log JSON 契约与三子表冻结全走生产代码
        ResultSnapshotWriter snapshotWriter = new ResultSnapshotWriter(
                recordMapper, phaseMapper, keyParamMapper, pointMapper, core);
        orchestrator = new QcmExecutionOrchestrator(recordService, planMapper, recordMapper, core, snapshotWriter,
                mock(ZeroRecordPairingService.class));
        orchestrator.setFormatters(Collections.singletonList(new EnvQualityControlTask()));

        // 伪 composer：execute 启动真 flow（相位推进/判定/恢复全真），isRunning/句柄由真 flow 状态驱动
        when(composer.isRunning()).thenAnswer(inv -> {
            TestableZeroCheckFlow flow = launchedFlow.get();
            return flow != null && flow.isRunning();
        });
        when(composer.getRunningExecutor()).thenAnswer(inv -> launchedFlow.get());
        when(composer.execute(any(ExecutorType.class), anyString(), anyMap(), any(ReadingSourceResolver.class))).thenAnswer(inv -> {
            ComposerContextRef ref = ctxRef.get();
            TestableZeroCheckFlow flow = new TestableZeroCheckFlow(buildCtx(ref.policy), GAS);
            if (ref.readings != null) {
                flow.injectReadings(ref.readings);
            }
            if (ref.readFailure != null) {
                flow.injectReadFailure(ref.readFailure);
            }
            if (ref.readingGate != null) {
                flow.holdReadingAtGate(ref.readingGate);
            }
            launchedFlow.set(flow);
            CompletableFuture<ExecutorResultBase> future = flow.execute();
            lastFutureRef.set(future);
            return future;
        });
    }

    // ---------- ① 正常判定终态：STANDARD + 漂移 5ppb（≤passLimit 10）→ PASS → SUCCESS ----------

    @Test
    void normalVerdict_passTerminal_withRealPhaseTimelineFrozen() throws Exception {
        ctxRef.set(new ComposerContextRef(CalibrationPolicy.STANDARD, Collections.singletonList(stableReading(5f))));

        BatchResult accepted = triggerZeroCheck();
        assertEquals(BatchResult.Status.ACCEPTED, accepted.getStatus());

        ExecutorResultBase flowResult = lastFuture().get(10, TimeUnit.SECONDS);
        assertTrue(((CheckResult) flowResult).isPass(), "漂移 5ppb ≤ passLimit 10 应判 PASS");
        assertEquals(CheckStatus.PASS, ((CheckResult) flowResult).getStatus());
        assertEquals(5.0f, ((CheckResult) flowResult).getDeviceValue(), 1e-6);

        // 台账终态：标准质控完成即 SUCCESS（未通过也 SUCCESS 的同族语义）
        QcmRecord terminal = singleTerminalRecord(2);
        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminal.getExecutionStatus());
        assertTrue(terminal.getResultEvaluation().startsWith("校准任务完成，且已通过"),
                terminal.getResultEvaluation());

        // execution_log 真契约：result 判定标量（设备值/限值/isPass）落 JSON
        Map<String, Object> logRoot = parseExecutionLog(terminal.getExecutionLog());
        Map<String, Object> judgement = judgementOf(logRoot);
        assertEquals(true, judgement.get("isPass"));
        assertEquals(5.0, ((Number) judgement.get("deviceValue")).doubleValue(), 1e-6);
        assertEquals(10.0, ((Number) judgement.get("checkPassLimit")).doubleValue(), 1e-6);
        assertEquals(0.0, ((Number) judgement.get("stdValue")).doubleValue(), 1e-6);

        // 相位时间线冻结：5 相位行 + 预算算术锁（cmdDelay=0/valveCount=0 形态）
        List<QcmRecordPhaseRow> phases = capturedPhaseRows(1);
        Map<String, QcmRecordPhaseRow> byCode = phasesByCode(phases);
        assertEquals(Arrays.asList("prepare", "setup", "check", "calibration", "recovery"),
                phases.stream().map(p -> p.phaseCode).collect(Collectors.toList()));
        assertBudget(byCode.get("prepare"), 5);
        assertBudget(byCode.get("setup"), 7);
        // check=稳定上界430+宽限60+余量30；calibration=校准0+复测上界250+宽限60+余量5（buildCtx 合规参数形态）
        assertBudget(byCode.get("check"), 520);
        assertBudget(byCode.get("calibration"), 315);
        // PASS 直通：calibration 相位未进入（无时间戳）；其余相位有时间戳（相位时序真实推进）
        assertNull(byCode.get("calibration").startTime, "未触发自动校准时 calibration 相位不应有时间戳");
        for (String started : new String[]{"prepare", "setup", "check", "recovery"}) {
            assertNotNull(byCode.get(started).startTime, started + " 应有开始时间");
            assertNotNull(byCode.get(started).endTime, started + " 应有结束时间");
        }

        // composer 交互证据：检查相位收过 ZERO_START（prepare 的采样态复位也会发 END 类命令，序列含历史），
        // 且整个批次以恢复链 ZERO_END→SPAN_END 收尾
        List<String> dispatch = capturedWrites(dispatchCommandAttr);
        assertTrue(dispatch.contains(GasMonitor.DispatchCommandCommands.ZERO_START),
                "零点检查应下发 ZERO_START，实际序列: " + dispatch);
        assertEquals(GasMonitor.DispatchCommandCommands.ZERO_END, dispatch.get(dispatch.size() - 2));
        assertEquals(GasMonitor.DispatchCommandCommands.SPAN_END, dispatch.get(dispatch.size() - 1));

        // 台账行结果快照冻结（updateResultSnapshot）+ 执行器句柄清账
        verify(recordMapper).updateResultSnapshot(any(QcmRecord.class));
        assertTrue(entry.executorMap.isEmpty());
    }

    // ---------- ② 漂移档位边界：STANDARD + 漂移 15ppb（pass 10 < x ≤ calib 25）→ 自动校准后 PASS ----------

    @Test
    void driftBoundary_standardBetweenLimits_triggersAutoCalibrationThenPass() throws Exception {
        ctxRef.set(new ComposerContextRef(CalibrationPolicy.STANDARD,
                Arrays.asList(stableReading(15f), stableReading(1f))));

        triggerZeroCheck();
        ExecutorResultBase flowResult = lastFuture().get(10, TimeUnit.SECONDS);
        CheckResult check = (CheckResult) flowResult;
        assertEquals(CheckStatus.PASS, check.getStatus(), "漂移落在 (pass, calib] 应自动校准后 PASS");
        assertNotNull(check.getVerificationValue(), "自动校准后应有校准后验证值");
        assertEquals(1.0f, check.getVerificationValue(), 1e-6);

        QcmRecord terminal = singleTerminalRecord(2);
        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminal.getExecutionStatus());
        assertTrue(terminal.getResultEvaluation().startsWith("校准任务完成，且已通过"),
                terminal.getResultEvaluation());

        // 判定标量：deviceValue 保留原始漂移 15，verificationValue 为校后验证均值
        Map<String, Object> judgement = judgementOf(parseExecutionLog(terminal.getExecutionLog()));
        assertEquals(15.0, ((Number) judgement.get("deviceValue")).doubleValue(), 1e-6);
        assertEquals(1.0, ((Number) judgement.get("verificationValue")).doubleValue(), 1e-6);

        // 相位证据：calibration 相位真实进入（有时间戳）；交互证据：ZERO_CALIBRATION 已下发
        Map<String, QcmRecordPhaseRow> byCode = phasesByCode(capturedPhaseRows(1));
        assertNotNull(byCode.get("calibration").startTime, "自动校准应进入 calibration 相位");
        assertNotNull(byCode.get("calibration").endTime);
        List<String> dispatch = capturedWrites(dispatchCommandAttr);
        assertTrue(dispatch.contains(GasMonitor.DispatchCommandCommands.ZERO_CALIBRATION),
                "自动校准应下发 ZERO_CALIBRATION，实际序列: " + dispatch);
    }

    // ---------- ③ 漂移档位边界：CALIBRATE_LOW_DRIFT + 漂移 5ppb（STANDARD 下的合格区）→ 也触发自动校准 ----------

    @Test
    void driftBoundary_lowDriftPolicy_calibratesInsideStandardPassZone() throws Exception {
        ctxRef.set(new ComposerContextRef(CalibrationPolicy.CALIBRATE_LOW_DRIFT,
                Arrays.asList(stableReading(5f), stableReading(2f))));

        triggerZeroCheck();
        ExecutorResultBase flowResult = lastFuture().get(10, TimeUnit.SECONDS);
        CheckResult check = (CheckResult) flowResult;
        assertEquals(CheckStatus.PASS, check.getStatus(),
                "低偏差策略下合格区内漂移也自动校准，校后 PASS");
        assertTrue(String.valueOf(check.getResultMessage()).contains("低偏差校准已启用"),
                "策略留痕后缀应进结果消息: " + check.getResultMessage());

        QcmRecord terminal = singleTerminalRecord(2);
        assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminal.getExecutionStatus());
        assertTrue(terminal.getResultEvaluation().contains("低偏差校准已启用"),
                "策略后缀应穿透到台账评定: " + terminal.getResultEvaluation());

        // 与 ① 同漂移 5ppb、不同策略 → 校准路径分叉：calibration 相位进入 + ZERO_CALIBRATION 下发
        Map<String, QcmRecordPhaseRow> byCode = phasesByCode(capturedPhaseRows(1));
        assertNotNull(byCode.get("calibration").startTime,
                "CALIBRATE_LOW_DRIFT 下 5ppb 也应进入校准相位（与 STANDARD 的 PASS 直通分叉）");
        List<String> dispatch = capturedWrites(dispatchCommandAttr);
        assertTrue(dispatch.contains(GasMonitor.DispatchCommandCommands.ZERO_CALIBRATION),
                "实际序列: " + dispatch);
    }

    // ---------- ④ 断连恢复相位：分析仪读数故障 → FAILED 终态 + 相位时间线留痕 + 恢复链收尾 ----------

    @Test
    void analyzerReadFailure_failedTerminal_withPhaseTimelineAndRecovery() throws Exception {
        // 注入与真实链路同型的取数失败（MinuteStatSourceException：设备/属性/窗口/原因齐备），
        // 走 flow 异常转换 → isException 结果通道，相位时序与恢复链照常推进
        ctxRef.set(new ComposerContextRef(CalibrationPolicy.STANDARD, null,
                new MinuteStatSourceException("analyzer-so2", "so2", READING_MINUTE, 5,
                        new IllegalStateException("存储不可达")), null));

        triggerZeroCheck();
        ExecutorResultBase flowResult = lastFuture().get(10, TimeUnit.SECONDS);
        assertTrue(flowResult.isException(), "读故障应转异常结果");
        assertTrue(flowResult.getErrorMessage().contains("分钟数据查询失败")
                        && flowResult.getErrorMessage().contains("analyzer-so2"),
                "应保留数据源故障定位信息: " + flowResult.getErrorMessage());

        QcmRecord terminal = singleTerminalRecord(2);
        assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(), terminal.getExecutionStatus());
        // isException 结果通道的评定=errorMessage 原文（「校准任务过程异常」前缀属 exceptionally 通道，此处不适用）
        assertTrue(terminal.getResultEvaluation().contains("分钟数据查询失败"),
                terminal.getResultEvaluation());
        assertTrue(terminal.getResultEvaluation().contains("analyzer-so2"),
                "失败原因应可定位到设备读故障: " + terminal.getResultEvaluation());

        // 相位时间线留痕：已推进的相位带时间戳，校准未进入，恢复相位已执行（断连后设备收尾）
        Map<String, QcmRecordPhaseRow> byCode = phasesByCode(capturedPhaseRows(1));
        for (String started : new String[]{"prepare", "setup", "check", "recovery"}) {
            assertNotNull(byCode.get(started).startTime, started + " 失败路径也应留相位时间戳");
            assertNotNull(byCode.get(started).endTime);
        }
        assertNull(byCode.get("calibration").startTime);
        List<String> dispatch = capturedWrites(dispatchCommandAttr);
        assertEquals(GasMonitor.DispatchCommandCommands.ZERO_END, dispatch.get(dispatch.size() - 2),
                "恢复链应以 ZERO_END→SPAN_END 收尾");
        assertEquals(GasMonitor.DispatchCommandCommands.SPAN_END, dispatch.get(dispatch.size() - 1));

        // 执行器句柄清账（停止寻址面不残留）
        assertTrue(entry.executorMap.isEmpty());
    }

    // ---------- ⑤ 并发计划相位交错：A 执行中 B 触发 → BUSY_CONFLICT，A 相位照常走完 ----------

    @Test
    void concurrentPlans_secondRejectedWhileFirstPhaseTimelineRuns() throws Exception {
        // 取数挂起门作确定性时间墙：A 挂在检查相位等读数（命令延迟归零，链路同步推进到门即停），
        // B 在窗口内触发必撞互斥闸，无 sleep
        CompletableFuture<StableReading> gate = new CompletableFuture<>();
        ctxRef.set(new ComposerContextRef(CalibrationPolicy.STANDARD, null, null, gate));

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<BatchResult> acceptedF = pool.submit(() -> triggerZeroCheck());
            BatchResult acceptedA = acceptedF.get(5, TimeUnit.SECONDS);
            assertEquals(BatchResult.Status.ACCEPTED, acceptedA.getStatus());

            // A 相位仍在推进（future 未完成），B 立即触发必撞互斥闸
            BatchResult rejectedB = orchestrator.triggerExecution(zeroCheckRequest(),
                    TriggerSource.SCHEDULED, "system-plan-b");
            assertEquals(BatchResult.Status.REJECTED_BUSY_CONFLICT, rejectedB.getStatus());
            assertEquals("EXECUTOR_BUSY_CONFLICT", rejectedB.getFailureReason());

            // B 的留痕行：FAILED + 结构化原因；A 的受理行此时仍 RUNNING（相位交错证据）
            ArgumentCaptor<List<QcmRecord>> insertCaptor = insertCaptor();
            verify(recordService, times(2)).insertQcmRecordBatch(insertCaptor.capture());
            List<QcmRecord> batchB = insertCaptor.getAllValues().get(1);
            assertEquals(1, batchB.size());
            assertEquals(ExecutionStatusEnum.FAILED.getCode().intValue(),
                    batchB.get(0).getExecutionStatus());
            assertEquals("EXECUTOR_BUSY_CONFLICT", batchB.get(0).getFailureReason());

            // 放行 A 的取数门：走完全部相位正常收敛（SUCCESS + 相位时间线完整 + 句柄清账）
            gate.complete(stableReading(5f));
            lastFuture().get(15, TimeUnit.SECONDS);
            ArgumentCaptor<QcmRecord> updateCaptor = ArgumentCaptor.forClass(QcmRecord.class);
            verify(recordService, times(3)).updateQcmRecord(updateCaptor.capture());
            QcmRecord terminalA = updateCaptor.getAllValues().stream()
                    .filter(r -> r.getBatchId().equals(acceptedA.getBatchId()))
                    .reduce((a, b) -> b).get();
            assertEquals(ExecutionStatusEnum.SUCCESS.getCode().intValue(), terminalA.getExecutionStatus());
            assertTrue(terminalA.getResultEvaluation().startsWith("校准任务完成，且已通过"),
                    terminalA.getResultEvaluation());
            assertTrue(entry.executorMap.isEmpty());
        } finally {
            pool.shutdownNow();
        }
    }

    // ==================== 装配与断言辅助 ====================

    private BatchResult triggerZeroCheck() {
        return orchestrator.triggerExecution(zeroCheckRequest(), TriggerSource.MANUAL, "l05-user");
    }

    private static QcExecutionRequest zeroCheckRequest() {
        return QcExecutionRequest.builder()
                .qcType("zero_check")
                .instruments(Collections.singletonList("SO2"))
                .build();
    }

    /** 预设稳定读数：STABLE 轨迹（判定与台账断言只消费 valuePpb，分钟/轨迹随结果落值）。 */
    private static StableReading stableReading(float valuePpb) {
        return new StableReading(valuePpb, READING_MINUTE, new StabilityTrace(
                StabilityTrace.Outcome.STABLE, Duration.ZERO, Collections.emptyList(), 1));
    }

    private CompletableFuture<ExecutorResultBase> lastFuture() {
        return lastFutureRef.get();
    }

    /** 终态行捕获：第 1 次 update 是受理 RUNNING 标记，末次是终态（单行批次）。 */
    private QcmRecord singleTerminalRecord(int expectedUpdates) {
        ArgumentCaptor<QcmRecord> captor = ArgumentCaptor.forClass(QcmRecord.class);
        verify(recordService, times(expectedUpdates)).updateQcmRecord(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<List<QcmRecord>> insertCaptor() {
        return ArgumentCaptor.forClass((Class) List.class);
    }

    /** 冻结进 qcm_record_phase 子表的相位行（insertBatch 单批 5 相位）。 */
    @SuppressWarnings("unchecked")
    private List<QcmRecordPhaseRow> capturedPhaseRows(int expectedBatches) {
        ArgumentCaptor<List<QcmRecordPhase>> captor =
                ArgumentCaptor.forClass((Class) List.class);
        verify(phaseMapper, times(expectedBatches)).insertBatch(captor.capture());
        List<QcmRecordPhaseRow> rows = new ArrayList<>();
        for (QcmRecordPhase row : captor.getValue()) {
            QcmRecordPhaseRow r = new QcmRecordPhaseRow();
            r.phaseCode = row.getPhaseCode();
            r.startTime = row.getStartTime();
            r.endTime = row.getEndTime();
            r.estimatedSeconds = row.getEstimatedSeconds();
            rows.add(r);
        }
        return rows;
    }

    private static final class QcmRecordPhaseRow {
        String phaseCode;
        Instant startTime;
        Instant endTime;
        Integer estimatedSeconds;
    }

    private static Map<String, QcmRecordPhaseRow> phasesByCode(List<QcmRecordPhaseRow> phases) {
        Map<String, QcmRecordPhaseRow> byCode = new HashMap<>();
        for (QcmRecordPhaseRow row : phases) {
            byCode.put(row.phaseCode, row);
        }
        return byCode;
    }

    /** 相位预算锁：estimatedSeconds=ctx 零延迟形态下的算术结果（definePhases 契约）。 */
    private static void assertBudget(QcmRecordPhaseRow row, int expected) {
        assertEquals(expected, row.estimatedSeconds, "相位 " + row.phaseCode + " 预算算术");
    }

    /** mock 设备 attr 的累计写入序列（composer 交互证据）。 */
    @SuppressWarnings("unchecked")
    private static List<String> capturedWrites(ILogicAttribute<?> attr) {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify((ILogicAttribute<String>) attr, org.mockito.Mockito.atLeastOnce())
                .setDisplayValue(captor.capture());
        return captor.getAllValues();
    }

    /** execution_log JSON 根对象（真 formatter 产物解析）。 */
    private static Map<String, Object> parseExecutionLog(String json) {
        return com.alibaba.fastjson2.JSON.parseObject(json, new com.alibaba.fastjson2.TypeReference<Map<String, Object>>() { });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> judgementOf(Map<String, Object> logRoot) {
        Object result = logRoot.get("result");
        assertNotNull(result, "execution_log 应含 result 判定标量体");
        return (Map<String, Object>) result;
    }

    /** 命令属性 mock：setDisplayValue 恒成功（并留累计写入供断言）。 */
    private static ILogicAttribute<?> commandAttr() {
        ILogicAttribute<?> attr = mock(ILogicAttribute.class);
        when(attr.setDisplayValue(anyString())).thenReturn(CompletableFuture.completedFuture(true));
        return attr;
    }

    /** mock LogicDevice：attrMap 对任意 key 都给出命令属性（缺配置=全配形态）。 */
    private static LogicDevice mockDevice(String deviceId, Map<String, ILogicAttribute<?>> namedAttrs) {
        LogicDevice device = mock(LogicDevice.class);
        when(device.getId()).thenReturn(deviceId);
        // Mockito 无法表达 Class<Map<String,ILogicAttribute<?>>，raw mock 是泛型边界的既定用法
        @SuppressWarnings("unchecked")
        Map<String, ILogicAttribute<?>> attrMap = mock(Map.class);
        when(attrMap.get(anyString())).thenAnswer(inv ->
                namedAttrs.computeIfAbsent((String) inv.getArgument(0), k -> commandAttr()));
        when(device.getAttrMap()).thenReturn(attrMap);
        return device;
    }

    /**
     * 反射构建 ComposerContext（镜像 composer 仓测试装配模式，跳过 Builder 的 EcatCore 依赖）：
     * 命令类时长参数归零（delayAsync seconds<=0 直通=秒级执行），稳定度/复测段参数取合规下限
     * （主段 430 ≥ 5×60+60+10+60、复测段 250 ≥ 2×60+60+10+60，均取等号），策略按用例注入，
     * 校准模式恒 CALIBRATE_IF_NEEDED（自动校准路径在被测面内）。取数不依赖 ctx 的解析器——
     * collectStableReading 已被替身覆写。
     * Objenesis 跳过全部构造器（与序列化式构造等价），字段初始化器不执行，下方逐字段回填补缺。
     */
    private ComposerContext buildCtx(CalibrationPolicy policy) {
        ComposerContext ctx = new ObjenesisStd().newInstance(ComposerContext.class);

        setField(ctx, "calibrator", calibrator);
        setField(ctx, "targetAnalyzer", analyzer);
        setField(ctx, "zeroGasRelay", null);
        setField(ctx, "valveMap", new HashMap<>());
        setField(ctx, "targetGas", GAS);
        setField(ctx, "missingDevices", EnumSet.noneOf(MissingDevice.class));
        setField(ctx, "stableMaxWaitSeconds", 430);
        setField(ctx, "stableWindowSize", 5);
        setField(ctx, "stableThresholdPpb", 1.0f);
        setField(ctx, "verificationMaxWaitSeconds", 250);
        setField(ctx, "verificationWindowSize", 2);
        setField(ctx, "minuteDataPollSeconds", 5);
        setField(ctx, "minuteDataGraceSeconds", 60);
        setField(ctx, "calibrationMode", CalibrationMode.CALIBRATE_IF_NEEDED);
        setField(ctx, "spanConcentrationPpb", 400.0f);
        setField(ctx, "rangePpb", 500.0f);
        setField(ctx, "spanCheckPassLimitPercent", 5.0f);
        setField(ctx, "spanCheckCalibLimitPercent", 10.0f);
        setField(ctx, "correlationThreshold", 0.999f);
        setField(ctx, "precisionRsdLimit", 5.0f);
        setField(ctx, "precisionRounds", 2);
        setField(ctx, "precisionSpanRatio", 0.2f);
        setField(ctx, "precisionZeroLimitPpb", 10.0f);
        setField(ctx, "conversionEfficiencyLimit", 96.0f);
        setField(ctx, "conversionO3Ratio", 0.5f);
        setField(ctx, "conversionRounds", 3);
        setField(ctx, "gptTimeSeconds", 0);
        setField(ctx, "multiPointPercents", new float[]{0.0f, 0.2f, 0.4f, 0.6f, 0.8f});
        setField(ctx, "accuracyPointPercents", new float[]{0.2f, 0.4f, 0.6f, 0.8f});
        setField(ctx, "commandDelaySeconds", 0);
        setField(ctx, "zeroGasOpenDelaySeconds", 0);
        setField(ctx, "recoveryDelaySeconds", 0);
        setField(ctx, "calibrationPolicy", policy);
        setField(ctx, "zeroCheckPassLimitPpb", 10.0f);
        setField(ctx, "zeroCheckCalibLimitPpb", 25.0f);
        setField(ctx, "calibrationTimeSeconds", 0);
        setField(ctx, "flowRateLpm", 4.0f);
        return ctx;
    }

    /** 反射设置 ComposerContext 私有字段（无 setter；镜像 composer 仓测试装配模式）。 */
    private static void setField(Object target, String fieldName, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to set ctx field: " + fieldName, e);
        }
    }
}
