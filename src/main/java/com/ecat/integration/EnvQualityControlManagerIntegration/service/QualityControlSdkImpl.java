package com.ecat.integration.EnvQualityControlManagerIntegration.service;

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
import com.ecat.integration.EnvQualityControlManagerIntegration.api.QualityControlSdk;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ResultFilter;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkBatchState;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkCalibrationPolicy;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDeviceCoefficient;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDurationKey;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkExecutionResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkExecutionStatus;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkFailureDetail;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkFailureReason;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkInstrument;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkMeasurement;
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
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkSchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkScheduleType;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStopReply;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStopRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTriggerReply;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTriggerRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SpanParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.WeeklySchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto.PlanSaveDto;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmPlan;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordKeyParam;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPhase;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordPoint;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordKeyParamMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPhaseMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcGas;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcNumericRules;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.schedule.ScheduleSpecs;
import com.ecat.integration.EnvQualityControlManagerIntegration.schedule.ScheduleType;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.QcExecutionRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.StopOutcome;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ExecutionStatusEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QcmGasResolver;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import com.ecat.core.State.Unit.AirVolumeUnit;
import com.ecat.core.State.Unit.LiterFlowUnit;
import com.ecat.core.State.Unit.RatioUnit;
import com.ecat.core.State.UnitInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 对外 SDK 实现（需求 03 / Phase 3 / §4.0 数据面）：api 包类型的内部装配器。
 *
 * <p>职责边界：参数校验完全复用 {@link PlanParamValidator#validateExecutionParams(PlanSaveDto)}
 * （FR-03-17 单一事实源，与 REST 计划保存同一套规则）；执行统一走
 * {@link QcmExecutionOrchestrator#triggerExecution}（REMOTE 源，planId=null）；
 * 数据面读强类型列+三子表组装五层结构（§4.0），除 device_coeffs 冻结快照列的读侧解析外零 JSON 解析、零 live 查询。
 * 闭域词汇（§3 九域）在本类单向收口：api 枚举 ↔ 内部存储形态（仪器/质控类型落码、
 * 质控类型计划侧落名、触发源落任务类型编码、时长键 camelCase），编排器/mapper/DB 零改动。
 * 本类为动态 jar 单例（DynamicJarLoader 只注册 @Service/@RestController，用 @Component 会 NoSuchBeanDefinition），
 * 且方法签名只引用 api 包类型（Spring 内省在 ruoyi 类加载器下解析 composer/内部签名会 CNFE）。</p>
 *
 * @author coffee
 */
@Service
public class QualityControlSdkImpl implements QualityControlSdk {

    private static final Logger log = LoggerFactory.getLogger(QualityControlSdkImpl.class);

    /** instruments JSON 数组串解析用（与 qcm 内部一致用 Jackson）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** queryResults 结果行数上限（防大窗全量拉取）；探测查询取上限+1，超限抛 IAE 提示收窄。 */
    static final int QUERY_RESULT_LIMIT = 500;

    private final QcmExecutionOrchestrator orchestrator;
    private final IQcmRecordService recordService;
    private final QcmRecordMapper recordMapper;
    private final PlanParamValidator validator;
    private final QcmRecordPhaseMapper phaseMapper;
    private final QcmRecordKeyParamMapper keyParamMapper;
    private final QcmRecordPointMapper pointMapper;
    private final IQcmPlanService planService;

    @Autowired
    public QualityControlSdkImpl(QcmExecutionOrchestrator orchestrator,
                                 IQcmRecordService recordService,
                                 QcmRecordMapper recordMapper,
                                 PlanParamValidator validator,
                                 QcmRecordPhaseMapper phaseMapper,
                                 QcmRecordKeyParamMapper keyParamMapper,
                                 QcmRecordPointMapper pointMapper,
                                 IQcmPlanService planService) {
        this.orchestrator = orchestrator;
        this.recordService = recordService;
        this.recordMapper = recordMapper;
        this.validator = validator;
        this.phaseMapper = phaseMapper;
        this.keyParamMapper = keyParamMapper;
        this.pointMapper = pointMapper;
        this.planService = planService;
    }

    @Override
    public SdkTriggerReply trigger(SdkTriggerRequest request) {
        if (request == null) {
            return SdkTriggerReply.rejected(SdkReason.INVALID_PARAM, "请求不能为空");
        }
        // 来源契约（§6）：operator 及其 name 必填——无来源的触发尝试不可归属（trigger_user NOT NULL
        // 不塞假值），reply 拒绝且不留痕（行内留痕矩阵 §7 边界2，log 兜底可追溯）
        SdkOperator operator = request.getOperator();
        if (operator == null || operator.getName() == null || operator.getName().trim().isEmpty()) {
            log.warn("SDK 触发拒绝（INVALID_PARAM）：operator 及其 name 不能为空，触发尝试未留痕");
            return SdkTriggerReply.rejected(SdkReason.INVALID_PARAM, "operator 及其 name 不能为空");
        }
        // 校验与可解析性判定先于排队分支：拒绝留痕（行内留痕矩阵 §7）需以「参数完整」决定是否建行
        List<String> errors = validator.validateExecutionParams(toPlanSaveDto(request));
        String displayOperator = displayOperator(operator);
        QcExecutionRequest req = isRequestParseable(request) ? assembleRemoteRequest(request) : null;
        // 排队不支持（FR-03-07）：先于互斥闸判；参数完整时建 FAILED 行留痕
        if (request.isAllowQueue()) {
            return rejectedWithTrace(req, displayOperator, SdkReason.QUEUE_NOT_SUPPORTED,
                    "SDK 触发不支持排队（allowQueue=true 被拒绝）");
        }
        if (!errors.isEmpty()) {
            return rejectedWithTrace(req, displayOperator, SdkReason.INVALID_PARAM, String.join("; ", errors));
        }
        try {
            BatchResult result = orchestrator.triggerExecution(req, TriggerSource.REMOTE, displayOperator);
            if (result.getStatus() == BatchResult.Status.ACCEPTED) {
                return SdkTriggerReply.builder()
                        .accepted(true)
                        .batchId(result.getBatchId())
                        .recordIds(result.getRecordIds())
                        .triggerRequestId(result.getTriggerRequestId())
                        .reason(SdkReason.ACCEPTED)
                        .message("质控执行已受理，结果经 queryExecution 轮询获取")
                        .build();
            }
            if (result.getStatus() == BatchResult.Status.REJECTED_EXECUTOR_TYPE_NOT_READY) {
                // multi_zero_check 等 composer 未接线类型：与 BUSY 同构留痕，reason 独立可辨（FR-02-14）
                return SdkTriggerReply.builder()
                        .accepted(false)
                        .batchId(result.getBatchId())
                        .recordIds(result.getRecordIds())
                        .triggerRequestId(result.getTriggerRequestId())
                        .reason(SdkReason.EXECUTOR_TYPE_NOT_READY)
                        .message("执行器类型未接线，本批次 " + result.getRecordIds().size()
                                + " 条记录已写 FAILED 终态留痕（EXECUTOR_TYPE_NOT_READY）")
                        .build();
            }
            return SdkTriggerReply.builder()
                    .accepted(false)
                    .batchId(result.getBatchId())
                    .recordIds(result.getRecordIds())
                    .triggerRequestId(result.getTriggerRequestId())
                    .reason(SdkReason.BUSY_CONFLICT)
                    .message("执行器被占用，本批次 " + result.getRecordIds().size()
                            + " 条记录已写 FAILED 终态留痕（EXECUTOR_BUSY_CONFLICT）")
                    .build();
        } catch (IllegalStateException e) {
            // 编排器结果格式化器未注册等「执行器类型未就绪」类硬抛
            return SdkTriggerReply.rejected(SdkReason.EXECUTOR_TYPE_NOT_READY, e.getMessage());
        }
    }

    @Override
    public SdkStopReply stop(SdkStopRequest request) {
        if (request == null) {
            return rejectedStop(SdkReason.INVALID_PARAM, "请求不能为空");
        }
        // 来源契约（§6）：operator 及其 name 必填——无来源的停止尝试不可归属（updated_by NOT NULL
        // 不塞假值），reply 拒绝且不落痕（与触发侧同一纪律）
        SdkOperator operator = request.getOperator();
        if (operator == null || operator.getName() == null || operator.getName().trim().isEmpty()) {
            log.warn("SDK 停止拒绝（INVALID_PARAM）：operator 及其 name 不能为空，停止尝试未留痕");
            return rejectedStop(SdkReason.INVALID_PARAM, "operator 及其 name 不能为空");
        }
        // 寻址恰好一键的判定在编排器（REST/SDK 共用唯一真相），此处只翻译其结果
        String displayOperator = displayOperator(operator);
        StopOutcome outcome = orchestrator.stopExecution(request.getRecordId(), trimToNull(request.getBatchId()),
                trimToNull(request.getTriggerRequestId()), request.isAllRunning(), displayOperator);
        return toStopReply(outcome);
    }

    @Override
    public List<SdkRunningExecution> queryRunning() {
        String batchId = orchestrator.runningBatchId();
        if (batchId == null) {
            return Collections.emptyList();
        }
        List<QcmRecord> rows = recordMapper.selectByBatchId(batchId);
        if (rows == null || rows.isEmpty()) {
            // 运行批次行不存在 = 执行状态自洽性被破坏（运行中行被外部删除），如实硬抛，
            // 不谎报「无运行」——那会让操作者误判设备空闲
            throw new IllegalStateException("运行中批次的质控记录行不存在: batchId=" + batchId);
        }
        List<Long> recordIds = new ArrayList<>();
        List<SdkInstrument> instruments = new ArrayList<>();
        for (QcmRecord row : rows) {
            recordIds.add(row.getId());
            if (row.getParameter() != null) {
                instruments.add(instrumentOfCode(row.getParameter()));
            }
        }
        QcmRecord first = rows.get(0);
        return Collections.singletonList(SdkRunningExecution.builder()
                .batchId(first.getBatchId())
                .recordIds(recordIds)
                .triggerRequestId(first.getTriggerRequestId())
                .qcType(qcTypeOfRecordValue(first.getQualityControlType()))
                .instruments(instruments)
                .startTime(first.getStartTime())
                .triggerSource(sdkTriggerSource(TriggerSource.fromTaskTypeCode(first.getTaskType())))
                .triggerUser(first.getTriggerUser())
                .build());
    }

    /** 停止结果 → SDK 回执（§5）：status 翻译成受理/拒绝原因词汇；已定位到批次的场景
     *  （受理/幂等拒绝）按批次读记录行补齐业务上下文，回执不哑停。 */
    private SdkStopReply toStopReply(StopOutcome outcome) {
        StopOutcome.Status status = outcome.getStatus();
        final SdkReason reason;
        switch (status) {
            case INITIATED:
                reason = SdkReason.STOP_INITIATED;
                break;
            case ALREADY_SETTLED:
                reason = SdkReason.ALREADY_TERMINAL;
                break;
            case NOTHING_RUNNING:
                reason = SdkReason.NOTHING_RUNNING;
                break;
            case NOT_FOUND:
                reason = SdkReason.RECORD_NOT_FOUND;
                break;
            case INVALID_PARAM:
                reason = SdkReason.INVALID_PARAM;
                break;
            default:
                throw new IllegalStateException("未知的停止结果状态: " + status);
        }
        boolean accepted = status == StopOutcome.Status.INITIATED;
        String message = accepted
                ? outcome.getMessage() + "；终态经 queryExecution 轮询获取"
                : outcome.getMessage();
        String batchId = outcome.getBatchId();
        List<Long> recordIds = outcome.getRecordIds();
        SdkQcType qcType = null;
        List<SdkInstrument> instruments = null;
        Instant startTime = null;
        if (batchId != null) {
            List<QcmRecord> rows = recordMapper.selectByBatchId(batchId);
            if (rows != null && !rows.isEmpty()) {
                // 行读取是回执上下文的唯一事实源；批次行刚被外部清空的极端窗口下，
                // 如实只回已知定位（batchId/recordIds），业务字段留空不编造
                recordIds = new ArrayList<>();
                instruments = new ArrayList<>();
                for (QcmRecord row : rows) {
                    recordIds.add(row.getId());
                    if (row.getParameter() != null) {
                        instruments.add(instrumentOfCode(row.getParameter()));
                    }
                }
                qcType = qcTypeOfRecordValue(rows.get(0).getQualityControlType());
                startTime = rows.get(0).getStartTime();
            }
        }
        return SdkStopReply.builder()
                .accepted(accepted)
                .reason(reason)
                .message(message)
                .batchId(batchId)
                .recordIds(recordIds)
                .qcType(qcType)
                .instruments(instruments)
                .startTime(startTime)
                .build();
    }

    /** 无批次上下文的停止拒绝回执（请求空/操作者缺失：尚未寻址，无可回带的批次信息）。 */
    private static SdkStopReply rejectedStop(SdkReason reason, String message) {
        return SdkStopReply.builder()
                .accepted(false)
                .reason(reason)
                .message(message)
                .build();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Override
    public SdkBatchState queryExecution(String batchId) {
        if (batchId == null || batchId.trim().isEmpty()) {
            throw new IllegalArgumentException("batchId 不能为空");
        }
        List<QcmRecord> rows = recordMapper.selectByBatchId(batchId);
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("记录不存在: batchId=" + batchId);
        }
        boolean terminal = true;
        List<SdkBatchState.RecordSummary> summaries = new ArrayList<>();
        for (QcmRecord row : rows) {
            ExecutionStatusEnum status = statusOf(row.getExecutionStatus());
            if (!isTerminal(status)) {
                terminal = false;
            }
            summaries.add(SdkBatchState.RecordSummary.builder()
                    .recordId(row.getId())
                    .instrument(instrumentOfCode(row.getParameter()))
                    .status(status.getCode().intValue())
                    .statusName(executionStatus(status))
                    .startTime(row.getStartTime())
                    .endTime(row.getEndTime())
                    .resultEvaluation(row.getResultEvaluation())
                    .build());
        }
        return SdkBatchState.builder()
                .batchId(batchId)
                .terminal(terminal)
                .records(summaries)
                .build();
    }

    @Override
    public SdkRecordDetail getRecordDetail(long recordId) {
        // 兼容视图（E2E 仍消费）：内部委托强类型读路径组装；三个判定标量取记录列原值
        // （judgement 各字段已标 @Deprecated 指向 measurement，兼容视图不走废弃面）
        QcmRecord record = recordService.selectQcmRecordById(recordId);
        if (record == null) {
            throw new IllegalArgumentException("记录不存在: id=" + recordId);
        }
        SdkExecutionResult result = assemble(record, null);
        return SdkRecordDetail.builder()
                .recordId(result.getRecordId())
                .batchId(result.getBatchId())
                .planId(result.getPlanId())
                .qcType(result.getQcType())
                .instrument(result.getInstrument())
                .triggerSource(result.getTriggerSource())
                .triggerUser(result.getTriggerUser())
                .startTime(result.getStartTime())
                .endTime(result.getEndTime())
                .executionStatus(result.getExecutionStatus())
                .executionStatusName(result.getExecutionStatusName())
                .failureReason(result.getFailureReason())
                .monitoringData(record.getMonitoringData())
                .standardValue(record.getStandardValue())
                .calculatedValue(record.getCalculatedValue())
                .resultEvaluation(result.getResultEvaluation())
                .phaseTimelines(result.getPhaseTimelines())
                .recordSnapshot(parseSnapshot(record.getRecordSnapshot()))
                .build();
    }

    @Override
    public List<SdkExecutionResult> queryResults(ResultFilter filter) {
        if (filter == null || filter.isEmpty()) {
            throw new IllegalArgumentException("queryResults 过滤条件不能全空（至少提供时间窗/类型/仪器/触发源/批次/触发请求之一，防全表扫）");
        }
        // 过滤条件换算成存储词汇再下 SQL：仪器传枚举直译存储码（旧契约传字母名查空的陷阱在边界消除）
        String taskTypeCode = filter.getTriggerSource() == null
                ? null : internalTriggerSource(filter.getTriggerSource()).getCode();
        List<QcmRecord> rows = recordMapper.selectByFilter(filter.getBegin(), filter.getEnd(),
                filter.getQcType() == null ? null : qcTypeCode(filter.getQcType()),
                filter.getInstrument() == null ? null : instrumentCode(filter.getInstrument()),
                taskTypeCode,
                filter.getBatchId(), filter.getTriggerRequestId(), QUERY_RESULT_LIMIT + 1);
        if (rows != null && rows.size() > QUERY_RESULT_LIMIT) {
            throw new IllegalArgumentException("queryResults 命中超过上限 " + QUERY_RESULT_LIMIT
                    + " 行，请收窄时间窗或增加过滤条件后重试");
        }
        List<SdkExecutionResult> out = new ArrayList<>();
        if (rows != null) {
            for (QcmRecord row : rows) {
                out.add(assemble(row, null));
            }
        }
        return out;
    }

    /**
     * 按「执行结束时间」查询结果快照（§4.1 结束时间版）：时间窗按 {@code qcm_record.end_time}
     * 半开区间 {@code [begin, end)}，{@code end_time is null} 的行恒剔除；组装/限行与
     * {@link #queryResults(ResultFilter)} 完全同源（同一 {@link #assemble}、同一 500 行上限）。
     * <p>归窗语义：一条记录只属于一个「完成窗口」，跨整点结束的长耗时质控不会因开始时在上一窗口而漏推。</p>
     */
    @Override
    public List<SdkExecutionResult> queryResultsByEndTime(ResultFilter filter) {
        requireNonEmptyFilter(filter, "queryResultsByEndTime");
        String taskTypeCode = filter.getTriggerSource() == null
                ? null : internalTriggerSource(filter.getTriggerSource()).getCode();
        List<QcmRecord> rows = recordMapper.selectByFilterEndTime(filter.getBegin(), filter.getEnd(),
                filter.getQcType() == null ? null : qcTypeCode(filter.getQcType()),
                filter.getInstrument() == null ? null : instrumentCode(filter.getInstrument()),
                taskTypeCode,
                filter.getBatchId(), filter.getTriggerRequestId(), QUERY_RESULT_LIMIT + 1);
        if (rows != null && rows.size() > QUERY_RESULT_LIMIT) {
            throw new IllegalArgumentException("queryResultsByEndTime 命中超过上限 " + QUERY_RESULT_LIMIT
                    + " 行，请收窄时间窗或增加过滤条件后重试");
        }
        List<SdkExecutionResult> out = new ArrayList<>();
        if (rows != null) {
            for (QcmRecord row : rows) {
                out.add(assemble(row, null));
            }
        }
        return out;
    }

    /** 过滤条件非空校验（两个查询入口共用，防止全表扫）；消息带方法名便于定位调用方。 */
    private static void requireNonEmptyFilter(ResultFilter filter, String method) {
        if (filter == null || filter.isEmpty()) {
            throw new IllegalArgumentException(method
                    + " 过滤条件不能全空（至少提供时间窗/类型/仪器/触发源/批次/触发请求之一，防全表扫）");
        }
    }

    /**
     * 分型分页查询（设计稿 §1.3，页大小必填且上限沿既有查询同一 500 行常数）：条件与形态校验已在 {@link SdkResultQuery#build()} 强制，
     * 此处只补页大小上限（上限常数唯一在实现侧，api 包不可见）；返回页切片（无总数，
     * 短页即末页），排序/翻页语义由 SQL 块 selectByFilterPaged 承载。
     */
    @Override
    public <M extends SdkMeasurement> List<SdkExecutionResult<M>> queryResultsByFilter(SdkResultQuery<M> query) {
        if (query == null) {
            throw new IllegalArgumentException("query 不能为空");
        }
        if (query.getPageSize() > QUERY_RESULT_LIMIT) {
            throw new IllegalArgumentException("queryResults 页大小不得超过上限 " + QUERY_RESULT_LIMIT);
        }
        Integer statusCode = query.getExecutionStatus() == null
                ? null : Integer.valueOf(ExecutionStatusEnum.valueOf(query.getExecutionStatus().name()).getCode().intValue());
        // 行类型集在 SQL 边界收口：用户 qcType 子过滤优先（单元素），否则按分型全集——
        // 混型行不进页，measurement 分型形态在 SQL 层就成立（装配侧 IAE 只兜数据漂移）
        List<String> qcTypeCodes = new ArrayList<>();
        if (query.getQcType() != null) {
            qcTypeCodes.add(qcTypeCode(query.getQcType()));
        } else {
            for (SdkQcType kindType : query.kindTypes()) {
                qcTypeCodes.add(qcTypeCode(kindType));
            }
        }
        List<QcmRecord> rows = recordMapper.selectByFilterPaged(
                query.getBegin(), query.getEnd(),
                qcTypeCodes,
                query.getInstrument() == null ? null : instrumentCode(query.getInstrument()),
                query.getBatchId(), query.getTriggerRequestId(), query.getPlanId(), statusCode,
                query.getPageSize(), query.getPageIndex() * query.getPageSize());
        List<SdkExecutionResult<M>> out = new ArrayList<>(rows == null ? 0 : rows.size());
        if (rows != null) {
            for (QcmRecord row : rows) {
                out.add(typedResult(row, query.measurementType()));
            }
        }
        return out;
    }

    /**
     * 泛型分页装配：measurement 按行质控类型构造，与查询分型不符即 IAE（类型与记录不一致的
     * 查询取回的成员读出必然是错的形态，构造期后仍须逐行把关——分型只圈定 qcType 子集，
     * 行列实际值由这里对照）。
     */
    @SuppressWarnings("unchecked")
    private <M extends SdkMeasurement> SdkExecutionResult<M> typedResult(QcmRecord row,
            Class<? extends SdkMeasurement> expectedType) {
        return (SdkExecutionResult<M>) assemble(row, expectedType);
    }

    @Override
    public SdkExecutionResult getExecutionResult(long recordId) {
        QcmRecord record = recordService.selectQcmRecordById(recordId);
        if (record == null) {
            throw new IllegalArgumentException("记录不存在: id=" + recordId);
        }
        return assemble(record, null);
    }

    /**
     * @deprecated 由 {@link #queryPlansByFilter(SdkPlanFilter)} 的 {@code statuses} 替代：
     * {@code statusFilter == null} 等价 {@code statuses = {ACTIVE, PAUSED}}，否则等价
     * {@code statuses = {statusFilter}}。5.2.0 已发版，为既有消费方保留，下个 major 删除。
     */
    @Override
    @Deprecated
    public List<SdkPlanSetting> queryPlans(SdkPlanStatus statusFilter) {
        Set<SdkPlanStatus> statuses = statusFilter == null
                ? EnumSet.of(SdkPlanStatus.ACTIVE, SdkPlanStatus.PAUSED)
                : EnumSet.of(statusFilter);
        return queryPlansByFilter(SdkPlanFilter.builder().statuses(statuses).build());
    }

    // ===== 计划管理（设计稿 §1.3）：校验单一事实源在 service 保存链（PlanParamValidator），
    // SDK 只做词汇换算与 create/update 的 planId 形态把关；失败语义=IAE 通道（不返回 null）。 =====

    @Override
    public SdkPlanSetting createPlan(SdkPlanRequest request, SdkOperator operator) {
        String caller = requireOperator(operator);
        PlanSaveDto dto = toPlanSaveDto(request, false);
        QcmPlan saved = planService.save(dto, caller);
        applyInitialStatus(saved, request.getInitialStatus(), caller);
        return requireSetting(planService.selectById(saved.getId()), "创建");
    }

    @Override
    public SdkPlanSetting updatePlan(SdkPlanRequest request, SdkOperator operator) {
        PlanSaveDto dto = toPlanSaveDto(request, true);
        QcmPlan saved = planService.save(dto, requireOperator(operator));
        return requireSetting(saved, "编辑");
    }

    @Override
    public SdkPlanSetting enablePlan(long planId, SdkOperator operator) {
        // 状态机单一事实源在 service（FINISHED 拒/同状态拒/PAUSED 启用重算 next 全在 changeStatus），消息与 REST 逐字一致
        planService.changeStatus(planId, SdkPlanStatus.ACTIVE.name(), requireOperator(operator));
        return requireSetting(planService.selectById(planId), "启用");
    }

    @Override
    public SdkPlanSetting pausePlan(long planId, SdkOperator operator) {
        planService.changeStatus(planId, SdkPlanStatus.PAUSED.name(), requireOperator(operator));
        return requireSetting(planService.selectById(planId), "暂停");
    }

    /** 创建后初始 PAUSED：经 changeStatus 落（与页面暂停同一状态机：nextFireTime 清空、留痕）。 */
    private void applyInitialStatus(QcmPlan saved, SdkPlanStatus initialStatus, String caller) {
        if (initialStatus == SdkPlanStatus.PAUSED) {
            planService.changeStatus(saved.getId(), SdkPlanStatus.PAUSED.name(), caller);
        }
    }

    @Override
    public void deletePlan(long planId, SdkOperator operator) {
        planService.delete(planId, requireOperator(operator));
    }

    @Override
    public SdkPlanSetting getPlan(long planId) {
        return requireSetting(planService.selectById(planId), "查询");
    }

    @Override
    public List<SdkPlanSetting> queryPlansByFilter(SdkPlanFilter filter) {
        QcmPlan query = new QcmPlan();
        // 状态集合：单元素同时下推 SQL（status = ?）并在内存复核；多元素只在内存里按集合筛——
        // 列是单值字符串，集合语义由 SDK 保证，不依赖存储层是否如实执行条件
        Set<String> statusNames = Collections.emptySet();
        if (filter != null) {
            // 词汇换算成存储形态再下查：qcType→snake_case name、instrument→仪器名
            // （qcm_plan.instruments JSON 存 ParameterEnum 名，与 qcm_record.parameter 的
            // 数字码不同词汇，不能复用 instrumentCode）
            query.setId(filter.getPlanId());
            query.setQcType(filter.getQcType() == null ? null : qcTypeName(filter.getQcType()));
            query.setInstrument(filter.getInstrument() == null ? null : instrumentName(filter.getInstrument()));
            query.setEnabled(filter.getEnabled());
            Set<SdkPlanStatus> statuses = filter.getStatuses();
            if (statuses != null && !statuses.isEmpty()) {
                if (statuses.size() == 1) {
                    query.setStatus(statuses.iterator().next().name());
                }
                statusNames = new HashSet<>();
                for (SdkPlanStatus status : statuses) {
                    statusNames.add(status.name());
                }
            }
        }
        List<QcmPlan> plans = planService.selectList(query);
        List<SdkPlanSetting> out = new ArrayList<>();
        if (plans == null) {
            return out;
        }
        for (QcmPlan plan : plans) {
            if (!statusNames.isEmpty() && !statusNames.contains(plan.getStatus())) {
                continue;
            }
            SdkPlanSetting setting = toPlanSetting(plan);
            if (setting != null) {
                out.add(setting);
            }
        }
        return out;
    }

    @Override
    public SdkTriggerReply runPlan(long planId, SdkOperator operator) {
        // 忙即拒绝（与页面立即执行同语义）；当前执行链无排队能力，不提供排队参数——
        // 恒被拒绝的排队参数是契约里不存在的实体，将来真排队以新增重载的纯增量方式提供
        String caller = requireOperator(operator);
        // 计划不存在 / FINISHED 不可执行：沿 REST run/{id} 同一拒绝出口，走 IAE 通道（设计 §1.3 表）
        BatchResult result = planService.runNow(planId, caller);
        switch (result.getStatus()) {
            case ACCEPTED:
                return SdkTriggerReply.builder()
                        .accepted(true)
                        .batchId(result.getBatchId())
                        .recordIds(result.getRecordIds())
                        .triggerRequestId(result.getTriggerRequestId())
                        .reason(SdkReason.ACCEPTED)
                        .message("计划已受理立即执行，结果经 queryExecution 轮询获取")
                        .build();
            case REJECTED_BUSY_CONFLICT:
                return rejectedBatchReply(SdkReason.BUSY_CONFLICT, result, "执行器被占用");
            case REJECTED_EXECUTOR_TYPE_NOT_READY:
                return rejectedBatchReply(SdkReason.EXECUTOR_TYPE_NOT_READY, result, "执行器类型未接线");
            case REJECTED_PRE_TRIGGER:
            default:
                // REJECTED_PRE_TRIGGER 仅由 persistRejectedBatch 产生，runNow 链路不可达；
                // 出现即内部状态被破坏，如实硬抛不编造回执
                throw new IllegalStateException("runPlan 收到不可达的触发结果状态: " + result.getStatus());
        }
    }

    /** 留痕拒绝回执（runPlan 与 trigger 同构：批次行已写 FAILED 终态，回执带三句柄可查拒绝详情）。 */
    private static SdkTriggerReply rejectedBatchReply(SdkReason reason, BatchResult result, String summary) {
        return SdkTriggerReply.builder()
                .accepted(false)
                .batchId(result.getBatchId())
                .recordIds(result.getRecordIds())
                .triggerRequestId(result.getTriggerRequestId())
                .reason(reason)
                .message(summary + "，本批次 " + result.getRecordIds().size()
                        + " 条记录已写 FAILED 终态留痕（" + reason.name() + "）")
                .build();
    }

    /** 计划管理操作者把关：留痕必填（FR-05-10），缺失即 IAE（计划管理失败语义=异常通道）。 */
    private static String requireOperator(SdkOperator operator) {
        if (operator == null || operator.getName() == null || operator.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("operator 及其 name 不能为空");
        }
        return displayOperator(operator);
    }

    /** 保存/查询结果 → 设置出参；调度配置坏行走 toPlanSetting 的 null，此处显式报错不返回 null。 */
    private SdkPlanSetting requireSetting(QcmPlan plan, String action) {
        if (plan == null) {
            throw new IllegalArgumentException("计划" + action + "结果缺失");
        }
        SdkPlanSetting setting = toPlanSetting(plan);
        if (setting == null) {
            throw new IllegalArgumentException("计划调度配置无法解析: planId=" + plan.getId());
        }
        return setting;
    }

    /**
     * SdkPlanRequest（三段拼装）→ 校验器/服务入参 PlanSaveDto（扁平表单形态，词汇换算：
     * api 枚举→存储词汇、Instant→ISO 串、量→内部单位数）。create/update 形态把关与
     * {@code qcType} ↔ {@code params} 子类匹配、schedule 锚点拒绝在此（SDK 入口形态把关）；
     * 参数合法性交给 {@code IQcmPlanService#save} 内的校验器（单一事实源，不双跑）。
     */
    private static PlanSaveDto toPlanSaveDto(SdkPlanRequest request, boolean edit) {
        if (request == null) {
            throw new IllegalArgumentException("计划请求不能为空");
        }
        if (!edit && request.getPlanId() != null) {
            throw new IllegalArgumentException("createPlan 不接受 planId（编辑请用 updatePlan）: " + request.getPlanId());
        }
        if (edit && request.getPlanId() == null) {
            throw new IllegalArgumentException("updatePlan 必须提供 planId");
        }
        if (request.getQcType() == null) {
            throw new IllegalArgumentException("质控类型不能为空");
        }
        if (!edit) {
            if (request.getInitialStatus() == SdkPlanStatus.FINISHED) {
                throw new IllegalArgumentException("initialStatus 不能为 FINISHED（计划初始即终结无意义）");
            }
            // 立刻执行与初始暂停互斥：立刻模式创建即触发一次（service 保存链），
            // 「建完即停」与之组合会先触发后暂停——两个语义不能同时成立，入口拦截且不触 service
            if (request.getInitialStatus() == SdkPlanStatus.PAUSED
                    && request.getSchedule() instanceof OnceSchedule
                    && ((OnceSchedule) request.getSchedule()).isImmediate()) {
                throw new IllegalArgumentException("立刻执行与初始暂停互斥（一次性立刻模式创建即触发，无法建完即停）");
            }
        } else if (request.getInitialStatus() != null) {
            throw new IllegalArgumentException("updatePlan 不接受 initialStatus（编辑不改状态，启停走 enablePlan/pausePlan）");
        }
        PlanSaveDto dto = new PlanSaveDto();
        dto.setId(request.getPlanId());
        dto.setPlanName(request.getPlanName());
        dto.setQcType(qcTypeName(request.getQcType()));
        dto.setInstruments(instrumentNames(request.getInstruments()));
        fillSchedule(dto, request.getSchedule());
        fillParams(dto, request);
        dto.setDurationOverrides(durationOverrides(request.getDurationOverrides()));
        dto.setPlanStartTime(instantToApiString(request.getPlanStartTime()));
        dto.setPlanEndTime(instantToApiString(request.getPlanEndTime()));
        return dto;
    }

    /** 调度段 → 扁平调度字段（schedule 子类 ↔ scheduleType 一一对应，锚点不收）。 */
    private static void fillSchedule(PlanSaveDto dto, SdkSchedule schedule) {
        if (schedule == null) {
            throw new IllegalArgumentException("schedule 不能为空");
        }
        dto.setScheduleType(schedule.type().name());
        if (schedule instanceof DailySchedule) {
            fillWallTime(dto, ((DailySchedule) schedule).getTime());
        } else if (schedule instanceof WeeklySchedule) {
            WeeklySchedule weekly = (WeeklySchedule) schedule;
            fillWallTime(dto, weekly.getTime());
            List<Integer> weekdays = new ArrayList<>();
            for (DayOfWeek day : weekly.getWeekdays()) {
                weekdays.add(day.getValue());
            }
            dto.setWeekdays(weekdays);
            dto.setIntervalWeeks(weekly.getIntervalWeeks());
        } else if (schedule instanceof MonthlySchedule) {
            MonthlySchedule monthly = (MonthlySchedule) schedule;
            fillWallTime(dto, monthly.getTime());
            dto.setMonthDays(new ArrayList<>(monthly.getMonthDays()));
        } else if (schedule instanceof OnceSchedule) {
            OnceSchedule once = (OnceSchedule) schedule;
            // 校验器对 hour/minute 全类型必查（0-23/0-59）；ONCE 无调度时刻，落 0 点占位
            // （调度语义只看 onceMode/onceAt，占位值不进任何计算与摘要）
            dto.setHour(0);
            dto.setMinute(0);
            dto.setOnceMode(once.isImmediate() ? "IMMEDIATE" : "SCHEDULED");
            dto.setOnceAt(instantToApiString(once.getAt()));
        } else if (schedule instanceof IntervalSchedule) {
            IntervalSchedule interval = (IntervalSchedule) schedule;
            if (interval.getAnchorDate() != null) {
                throw new IllegalArgumentException("IntervalSchedule 请求不携带锚点日"
                        + "（锚点由服务端从 planStartTime 墙钟日派生，须提供有效期起）");
            }
            fillWallTime(dto, interval.getTime());
            dto.setIntervalDays(interval.getIntervalDays());
        } else {
            throw new IllegalArgumentException("未知的调度形态: " + schedule.getClass().getName());
        }
    }

    private static void fillWallTime(PlanSaveDto dto, LocalTime time) {
        dto.setHour(time.getHour());
        dto.setMinute(time.getMinute());
    }

    /** 参数段 → 扁平检测参数字段：先做 qcType ↔ 子类形态把关，再按子类铺字段。 */
    private static void fillParams(PlanSaveDto dto, SdkPlanRequest request) {
        SdkQcParams params = request.getParams();
        if (params == null) {
            throw new IllegalArgumentException("params 不能为空");
        }
        PlanKind kind = PlanKind.of(request.getQcType());
        if (!kind.type.isInstance(params)) {
            throw new IllegalArgumentException("质控类型 " + request.getQcType() + " 的参数形态必须是 "
                    + kind.type.getSimpleName() + "，实际 " + params.getClass().getSimpleName());
        }
        dto.setFlowRateLpm(flowRateLpm(params.getFlowRate()));
        dto.setSameDayPriority(params.getSameDayPriority() == null ? null : params.getSameDayPriority().name());
        QcGas gas = concentrationGas(request);
        if (params instanceof SpanParams) {
            SpanParams span = (SpanParams) params;
            dto.setConcentrationPpb(concentrationPpb(span.getConcentration(), gas, true));
            dto.setZeroResponseManualPpb(span.getManualZeroDrift() == null
                    ? null : concentrationPpb(span.getManualZeroDrift(), gas, false));
            dto.setCalibrationPolicy(enumName(span.getCalibrationPolicy()));
        } else if (params instanceof AuditSpanParams) {
            dto.setConcentrationPpb(concentrationPpb(((AuditSpanParams) params).getConcentration(), gas, true));
        } else if (params instanceof ZeroParams) {
            dto.setCalibrationPolicy(enumName(((ZeroParams) params).getCalibrationPolicy()));
        } else if (params instanceof MultiZeroParams) {
            dto.setCalibrationPolicy(enumName(((MultiZeroParams) params).getCalibrationPolicy()));
        } else if (params instanceof MultiPointParams) {
            dto.setPointPercents(percentFractions(((MultiPointParams) params).getPointPercents()));
        } else if (params instanceof AccuracyParams) {
            dto.setPointPercents(percentFractions(((AccuracyParams) params).getPointPercents()));
        }
        // PrecisionParams / ConversionParams：类型专属参数全在 durationOverrides，无字段铺设
    }

    /** 浓度族的气种解析（恰一台仪器；由其定原生浓度单位口径）。仅跨度族/人工核查需要。 */
    private static QcGas concentrationGas(SdkPlanRequest request) {
        SdkQcType qcType = request.getQcType();
        if (qcType != SdkQcType.SPAN_CHECK && qcType != SdkQcType.SPAN_CHECK_ONLY
                && qcType != SdkQcType.AUDIT_SPAN_CHECK) {
            return null;
        }
        List<SdkInstrument> instruments = request.getInstruments();
        if (instruments == null || instruments.isEmpty() || instruments.get(0) == null) {
            throw new IllegalArgumentException("跨度/人工核查计划必须先指定 1 台受检仪器（浓度单位按其气种定型）");
        }
        return QcmGasResolver.fromParameter(instrumentName(instruments.get(0)));
    }

    /** SdkQuantity 流量 → 内部 L/min 裸数（单位串须为单位体系 L/min full string）。 */
    private static BigDecimal flowRateLpm(SdkQuantity flowRate) {
        if (flowRate == null) {
            return null;
        }
        requireValue(flowRate, "标气流量");
        String expected = LiterFlowUnit.L_PER_MINUTE.getFullUnitString();
        if (!expected.equals(flowRate.getUnit())) {
            throw new IllegalArgumentException("标气流量单位须为 " + expected + ": " + flowRate.getUnit());
        }
        return flowRate.getValue();
    }

    /**
     * 原生单位浓度量 → 内部 ppb 落库值：单位串须等于该气种原生单位（CO→ppm、其余→ppb，
     * 与回读/报告同一真相源 composer 规则表），ppb 即原值、ppm 经单位体系比例精确换算
     * （浓度列内部恒 ppb，界面/SDK 的 ppm 呈现是出参口径）。换算只在此一处，修约面在量工厂。
     */
    private static BigDecimal concentrationPpb(SdkQuantity quantity, QcGas gas, boolean required) {
        if (quantity == null) {
            if (required) {
                throw new IllegalArgumentException("标气浓度必填（params.concentration，>0）");
            }
            return null;
        }
        requireValue(quantity, "标气浓度");
        UnitInfo nativeUnit = QcNumericRules.rules().concentrationUnit(gas);
        String expected = nativeUnit.getFullUnitString();
        if (!expected.equals(quantity.getUnit())) {
            throw new IllegalArgumentException("标气浓度单位须为该气种原生单位 " + expected
                    + "（CO→ppm、其余→ppb）: " + quantity.getUnit());
        }
        if (nativeUnit == AirVolumeUnit.PPB) {
            return quantity.getValue();
        }
        return quantity.getValue()
                .multiply(BigDecimal.valueOf(nativeUnit.getRatio()))
                .divide(BigDecimal.valueOf(AirVolumeUnit.PPB.getRatio()));
    }

    /** 百分比量序列 → 保存域 0~1 小数分数序列（校验器口径；升序/项数校验在保存校验器）。 */
    private static List<Float> percentFractions(List<SdkQuantity> pointPercents) {
        if (pointPercents == null) {
            return null;
        }
        String expected = RatioUnit.PERCENT.getFullUnitString();
        List<Float> out = new ArrayList<>(pointPercents.size());
        for (SdkQuantity percent : pointPercents) {
            requireValue(percent, "量程百分比项");
            if (!expected.equals(percent.getUnit())) {
                throw new IllegalArgumentException("量程百分比单位须为 " + expected + ": " + percent.getUnit());
            }
            out.add(percent.getValue().divide(BigDecimal.valueOf(100)).floatValue());
        }
        return out;
    }

    private static void requireValue(SdkQuantity quantity, String label) {
        if (quantity.getValue() == null) {
            throw new IllegalArgumentException(label + "值不能为空（计划参数非读数槽位，无哨兵语义）");
        }
    }

    private static String enumName(SdkCalibrationPolicy policy) {
        return policy == null ? null : policy.name();
    }

    /** Instant → 校验器 parseApiInstant 可解析的 ISO-8601 串（null=未提供）。 */
    private static String instantToApiString(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    /**
     * QcmPlan → SdkPlanSetting：三段结构化对象（schedule_config 反解出与请求同一形态的
     * schedule、计划列+参数 JSON 反解出 params）+ 5.2.0 既有扁平字段（A 方案保留，值与
     * 结构化对象同源派生，一致性由锁测试保证）。调度配置非法的计划返回 null（调用方跳过，
     * 不整批失败）；检测参数坏列（词汇外值/非法 JSON）如实 IAE 不吞（与 duration_overrides
     * 坏行同一纪律）。
     */
    private SdkPlanSetting toPlanSetting(QcmPlan plan) {
        SdkSchedule schedule;
        SdkScheduleType scheduleType;
        int hour;
        int minute;
        Set<Integer> weekdays;
        Set<Integer> monthDays;
        Instant onceAt;
        Integer intervalDays;
        Instant anchorDate;
        try {
            // 同一 JSON 只有一套解析器：类型与严格读取器出自 ScheduleSpecs（调度器与 SDK 读回共用）
            ScheduleSpecs.ParsedConfig parsed =
                    ScheduleSpecs.parseConfig(plan.getScheduleType(), plan.getScheduleConfig());
            JsonNode config = parsed.getConfig();
            ScheduleType internalType = parsed.getType();
            // 扁平字段与结构化对象同一次解析派生（同一信息两形态，一致由锁测试钉住）
            scheduleType = SdkScheduleType.valueOf(internalType.name());
            schedule = scheduleOf(parsed);
            hour = parsed.intField("hour", 0);
            minute = parsed.intField("minute", 0);
            weekdays = parsed.intSet("weekdays");
            monthDays = parsed.intSet("monthDays");
            onceAt = parsed.instantField("onceAt");
            intervalDays = internalType == ScheduleType.INTERVAL
                    ? Integer.valueOf(parsed.intField("intervalDays", 0)) : null;
            anchorDate = internalType == ScheduleType.INTERVAL ? parsed.instantField("anchorDate") : null;
        } catch (Exception e) {
            log.warn("计划 {} 调度配置解析失败，queryPlans 跳过该计划：{}", plan.getId(), e.getMessage());
            return null;
        }
        SdkQcType qcType = qcTypeOfName(plan.getQcType());
        SdkPlanStatus status = SdkPlanStatus.valueOf(plan.getStatus());
        return SdkPlanSetting.builder()
                .planId(plan.getId() == null ? 0L : plan.getId())
                .planName(plan.getPlanName())
                .qcType(qcType)
                .instruments(instrumentsOfNameJson(plan.getInstruments()))
                .planStartTime(plan.getPlanStartTime())
                .planEndTime(plan.getPlanEndTime())
                // 检测参数/有效期/触发时刻/审计：计划行只读出参（设计稿 §1.3 补字段清单），
                // jsonb 列解析见下方 *_OfJson 辅助（坏行显式报错不吞）
                .durationOverrides(durationOverridesOfJson(plan.getDurationOverrides(), plan.getId()))
                .schedule(schedule)
                .params(paramsOf(plan.getId(), qcType, plan))
                .status(status)
                .nextFireTime(plan.getNextFireTime())
                .lastFireTime(plan.getLastFireTime())
                .createBy(plan.getCreatedBy())
                .updateBy(plan.getUpdatedBy())
                .createTime(plan.getCreateTime())
                .updateTime(plan.getUpdateTime())
                // 5.2.0 既有扁平面（@Deprecated）：同一次解析与同一批列值填出，不另立真相
                .scheduleType(scheduleType)
                .hour(hour)
                .minute(minute)
                .weekdays(weekdays)
                .monthDays(monthDays)
                .onceAt(onceAt)
                .intervalDays(intervalDays)
                .anchorDate(anchorDate)
                .enabled(status == SdkPlanStatus.ACTIVE)
                .calibrationPolicy(plan.getCalibrationPolicy())
                .sameDayPriority(plan.getSameDayPriority())
                .concentrationPpb(plan.getConcentrationPpb())
                .flowRateLpm(plan.getFlowRateLpm())
                .pointPercents(pointPercentsOfJson(plan.getPointPercents(), plan.getId()))
                .zeroResponseManualPpb(plan.getZeroResponseManualPpb())
                .build();
    }

    /**
     * 解析产物 → 与请求同一形态的调度对象。解析纪律沿 {@code ScheduleSpecs} 同一解析器：
     * 坏 JSON/未知类型/越界值即抛（调用方按坏行跳过）；intervalWeeks 缺键归一为 1
     * 是全链路唯一解析兼容点（统一调度模型前的存量 WEEKLY 行无此键=每 1 周）。
     * INTERVAL/隔周必填锚点（{@code ScheduleSpec} 必填集合）在调度对象工厂之外在此补拦——
     * 锚点是服务端派生值，坏行可见不静默。
     */
    private static SdkSchedule scheduleOf(ScheduleSpecs.ParsedConfig parsed) {
        JsonNode config = parsed.getConfig();
        LocalTime time = LocalTime.of(parsed.intField("hour", 0), parsed.intField("minute", 0));
        switch (parsed.getType()) {
            case DAILY:
                return DailySchedule.of(time);
            case WEEKLY:
                int intervalWeeks = parsed.intField("intervalWeeks", 1);
                if (intervalWeeks > 1 && parsed.instantField("anchorDate") == null) {
                    throw new IllegalArgumentException("WEEKLY 隔周数大于 1 缺锚点（坏行）: " + config);
                }
                return WeeklySchedule.of(time, weekdaySet(parsed), intervalWeeks);
            case MONTHLY:
                return MonthlySchedule.of(time, parsed.intSet("monthDays"));
            case ONCE:
                return onceScheduleOf(parsed);
            case INTERVAL:
                Instant anchorDate = parsed.instantField("anchorDate");
                if (anchorDate == null) {
                    throw new IllegalArgumentException("INTERVAL 缺锚点日（坏行，保存链恒写入）: " + config);
                }
                return IntervalSchedule.of(parsed.intField("intervalDays", 0), time, anchorDate);
            default:
                throw new IllegalArgumentException("unknown schedule_type: " + parsed.getType());
        }
    }

    /**
     * ONCE 读回：onceMode 显式键不忽略——两键矛盾（SCHEDULED 缺 onceAt、IMMEDIATE 带
     * onceAt）或模式词外均为坏行即抛，不静默改判模式；缺键（存量/外部行）按 onceAt 有无推断。
     */
    private static SdkSchedule onceScheduleOf(ScheduleSpecs.ParsedConfig parsed) {
        String onceMode = parsed.onceMode();
        Instant onceAt = parsed.instantField("onceAt");
        if (onceMode != null && !"IMMEDIATE".equals(onceMode) && !"SCHEDULED".equals(onceMode)) {
            throw new IllegalArgumentException("ONCE onceMode 词汇外值（坏行）: " + onceMode);
        }
        if ("IMMEDIATE".equals(onceMode) && onceAt != null) {
            throw new IllegalArgumentException("ONCE onceMode=IMMEDIATE 却带 onceAt（坏行）: " + parsed.getConfig());
        }
        if (onceAt != null) {
            return OnceSchedule.at(onceAt);
        }
        if ("SCHEDULED".equals(onceMode)) {
            throw new IllegalArgumentException("ONCE onceMode=SCHEDULED 缺 onceAt（坏行）: " + parsed.getConfig());
        }
        return OnceSchedule.immediate();
    }

    private static Set<DayOfWeek> weekdaySet(ScheduleSpecs.ParsedConfig parsed) {
        Set<Integer> days = parsed.intSet("weekdays");
        if (days == null) {
            return null;
        }
        Set<DayOfWeek> out = new HashSet<>(days.size());
        for (Integer day : days) {
            out.add(DayOfWeek.of(day));
        }
        return out;
    }

    /**
     * 计划列 + 参数 JSON → 与请求同一形态的参数对象（分型按 PlanKind）：
     * 浓度/零点漂移经量工厂按气种规则换算修约（CO→ppm 3 位、其余→ppb 2 位，与 measurement
     * 同源）；流量无既有位数规则源，按落库原值标度如实呈现；百分比序列 0~1 小数×100 成百分比量
     * （参数回显不经指标修约）。词汇外列值 IAE 带 planId——坏行可见不吞。
     */
    private static SdkQcParams paramsOf(Long planId, SdkQcType qcType, QcmPlan plan) {
        PlanKind kind = PlanKind.of(qcType);
        SdkQuantity flowRate = flowQuantity(plan.getFlowRateLpm());
        SdkSameDayPriority sameDayPriority = vocabularyOf(SdkSameDayPriority.class,
                plan.getSameDayPriority(), "同日优先级", planId);
        SdkCalibrationPolicy calibrationPolicy = vocabularyOf(SdkCalibrationPolicy.class,
                plan.getCalibrationPolicy(), "校准策略", planId);
        switch (kind) {
            case SPAN:
                QcGas spanGas = concentrationGas(planId, plan);
                return SpanParams.builder()
                        .concentration(concQuantity(spanGas, plan.getConcentrationPpb()))
                        .manualZeroDrift(zeroDriftQuantity(spanGas, plan.getZeroResponseManualPpb()))
                        .calibrationPolicy(calibrationPolicy)
                        .flowRate(flowRate)
                        .sameDayPriority(sameDayPriority)
                        .build();
            case AUDIT_SPAN:
                return AuditSpanParams.builder()
                        .concentration(concQuantity(concentrationGas(planId, plan), plan.getConcentrationPpb()))
                        .flowRate(flowRate)
                        .sameDayPriority(sameDayPriority)
                        .build();
            case ZERO:
                return ZeroParams.builder()
                        .calibrationPolicy(calibrationPolicy)
                        .flowRate(flowRate)
                        .sameDayPriority(sameDayPriority)
                        .build();
            case MULTI_ZERO:
                return MultiZeroParams.builder()
                        .calibrationPolicy(calibrationPolicy)
                        .flowRate(flowRate)
                        .sameDayPriority(sameDayPriority)
                        .build();
            case MULTI_POINT:
                return MultiPointParams.builder()
                        .pointPercents(percentQuantities(plan.getPointPercents(), planId))
                        .flowRate(flowRate)
                        .sameDayPriority(sameDayPriority)
                        .build();
            case ACCURACY:
                return AccuracyParams.builder()
                        .pointPercents(percentQuantities(plan.getPointPercents(), planId))
                        .flowRate(flowRate)
                        .sameDayPriority(sameDayPriority)
                        .build();
            case PRECISION:
                return PrecisionParams.builder()
                        .flowRate(flowRate)
                        .sameDayPriority(sameDayPriority)
                        .build();
            case CONVERSION:
                return ConversionParams.builder()
                        .flowRate(flowRate)
                        .sameDayPriority(sameDayPriority)
                        .build();
            default:
                throw new IllegalArgumentException("计划参数分型未覆盖: " + kind);
        }
    }

    /** 浓度族（跨度/人工核查）读回的气种解析：恰一台受检仪器；缺仪器/未知仪器=坏列，IAE 带 planId。 */
    private static QcGas concentrationGas(Long planId, QcmPlan plan) {
        List<SdkInstrument> instruments = instrumentsOfNameJson(plan.getInstruments());
        if (instruments.isEmpty()) {
            throw new IllegalArgumentException("跨度/人工核查计划缺少受检仪器，无法确定浓度单位口径: planId=" + planId);
        }
        return QcmGasResolver.fromParameter(instrumentName(instruments.get(0)));
    }

    /** 词汇列 → api 枚举（null=列缺省语义如实透出；词汇外值 IAE 带 planId）。 */
    private static <E extends Enum<E>> E vocabularyOf(Class<E> type, String stored, String label, Long planId) {
        if (stored == null || stored.trim().isEmpty()) {
            return null;
        }
        try {
            return Enum.valueOf(type, stored);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("计划 " + label + "词汇外值: " + stored + "（planId=" + planId + "）", e);
        }
    }

    /** 标气流量列 → L/min 量（无既有位数规则源：按落库原值标度如实呈现，不伪造修约位数）。 */
    private static SdkQuantity flowQuantity(BigDecimal lpm) {
        if (lpm == null) {
            return null;
        }
        return SdkQuantity.builder()
                .value(lpm)
                .unit(LiterFlowUnit.L_PER_MINUTE.getFullUnitString())
                .unitName(LiterFlowUnit.L_PER_MINUTE.getName())
                .decimals(Math.max(0, lpm.stripTrailingZeros().scale()))
                .build();
    }

    /** 标气浓度列（内部 ppb）→ 原生单位浓度量：经量工厂按气种换算修约（与 measurement 同源）。 */
    private static SdkQuantity concQuantity(QcGas gas, BigDecimal concentrationPpb) {
        return concentrationPpb == null ? null
                : MeasurementAssembler.concFrom(gas, concentrationPpb.doubleValue(), AirVolumeUnit.PPB);
    }

    /** 设备零点漂移列（内部 ppb）→ 零点漂移量（气种相关指标位数，与 measurement 零点漂移同源）。 */
    private static SdkQuantity zeroDriftQuantity(QcGas gas, BigDecimal zeroResponseManualPpb) {
        return zeroResponseManualPpb == null ? null
                : MeasurementAssembler.toSdkQuantity(QcQuantity.of(QcMetric.ZERO_DRIFT, gas,
                        zeroResponseManualPpb.doubleValue(), AirVolumeUnit.PPB));
    }

    /** point_percents JSON（0~1 小数）→ 百分比量序列（×100 成 %，参数回显不经指标修约）。 */
    private static List<SdkQuantity> percentQuantities(String json, Long planId) {
        List<BigDecimal> fractions = pointPercentsOfJson(json, planId);
        if (fractions == null) {
            return null;
        }
        List<SdkQuantity> out = new ArrayList<>(fractions.size());
        for (BigDecimal fraction : fractions) {
            out.add(MeasurementAssembler.percentQuantity(fraction));
        }
        return out;
    }

    /** point_percents JSON 数组串 → 量程百分比序列；NULL/空白 → null（默认序列语义）。坏行 IAE 带 planId。 */
    private static List<BigDecimal> pointPercentsOfJson(String json, Long planId) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(json);
            if (!node.isArray()) {
                throw new IllegalArgumentException("point_percents 非 JSON 数组: " + json);
            }
            List<BigDecimal> out = new ArrayList<>(node.size());
            for (JsonNode item : node) {
                out.add(item.decimalValue());
            }
            return out;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (IOException e) {
            throw new IllegalArgumentException("计划 point_percents 非法 JSON: planId=" + planId + ", value=" + json, e);
        }
    }

    /**
     * duration_overrides JSON 串 → api 时长覆盖读面；NULL/空白 → null（全默认语义）。
     * 键经 {@link SdkDurationKey#fromKey} 反查（未知名/非数值即坏行，IAE 带 planId——
     * 坏行可见不吞，与 device_coeffs 解析同纪律）；废弃键是合法枚举常量，存量如实透出。
     */
    private Map<SdkDurationKey, Number> durationOverridesOfJson(String json, Long planId) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        Map<String, Object> raw;
        try {
            raw = JsonUtils.parseMap(json, String.class, Object.class);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("计划 duration_overrides 非法 JSON: planId=" + planId + ", value=" + json, e);
        }
        Map<SdkDurationKey, Number> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            SdkDurationKey key = SdkDurationKey.fromKey(entry.getKey()).orElse(null);
            if (key == null) {
                throw new IllegalArgumentException("计划 duration_overrides 含未知时长键: planId=" + planId
                        + ", key=" + entry.getKey());
            }
            if (!(entry.getValue() instanceof Number)) {
                throw new IllegalArgumentException("计划 duration_overrides 键值不是数值: planId=" + planId
                        + ", key=" + entry.getKey() + ", value=" + entry.getValue());
            }
            out.put(key, (Number) entry.getValue());
        }
        return out;
    }

    /**
     * 五层组装（§4.0）：事件/结论层取 qcm_record 列，过程/工况层取三子表，判定层取列+point 子表；
     * measurement 按行质控类型经 {@link MeasurementAssembler} 装配（仅成功终态行）。
     *
     * @param expectedType 查询分型（null=裸读入口不校验）；行形态与分型不符 IAE
     */
    private SdkExecutionResult assemble(QcmRecord record, Class<? extends SdkMeasurement> expectedType) {
        ExecutionStatusEnum status = statusOf(record.getExecutionStatus());

        List<SdkRecordDetail.PhaseTimeline> phases = new ArrayList<>();
        List<QcmRecordPhase> phaseRows = phaseMapper.selectByRecordId(record.getId());
        if (phaseRows != null) {
            for (QcmRecordPhase r : phaseRows) {
                phases.add(SdkRecordDetail.PhaseTimeline.builder()
                        .phaseId(r.getPhaseCode())
                        .phaseName(r.getPhaseName())
                        .estimatedSeconds(r.getEstimatedSeconds() != null
                                ? Long.valueOf(r.getEstimatedSeconds()) : null)
                        .status(r.getPhaseStatus())
                        .start(r.getStartTime())
                        .end(r.getEndTime())
                        .build());
            }
        }

        List<SdkExecutionResult.KeyParameter> keyParams = new ArrayList<>();
        List<QcmRecordKeyParam> keyRows = keyParamMapper.selectByRecordId(record.getId());
        if (keyRows != null) {
            for (QcmRecordKeyParam r : keyRows) {
                keyParams.add(SdkExecutionResult.KeyParameter.builder()
                        .name(r.getName())
                        .value(r.getValue())
                        .unit(r.getUnit())
                        .refRange(r.getRefRange())
                        .build());
            }
        }

        List<BigDecimal> stdValues = new ArrayList<>();
        List<BigDecimal> deviceValues = new ArrayList<>();
        List<QcmRecordPoint> pointRows = pointMapper.selectByRecordId(record.getId());
        if (pointRows != null) {
            for (QcmRecordPoint r : pointRows) {
                stdValues.add(r.getStdValue());
                deviceValues.add(r.getDeviceValue());
            }
        }

        List<SdkDeviceCoefficient> deviceCoefficients =
                MeasurementAssembler.parseDeviceCoefficients(record.getDeviceCoeffs(), record.getId());
        SdkExecutionResult.Judgement judgement = SdkExecutionResult.Judgement.builder()
                .resultValue(record.getCalculatedValue())
                .stdValue(record.getStandardValue())
                .deviceValue(record.getMonitoringData())
                .checkPassLimit(record.getCheckPassLimit())
                .checkCalibLimit(record.getCheckCalibLimit())
                .pass(record.getIsPass())
                .stdValues(stdValues)
                .deviceValues(deviceValues)
                .slope(record.getSlope())
                .intercept(record.getIntercept())
                .correlation(record.getCorrelation())
                .deviceCoefficients(deviceCoefficients)
                .zeroResponsePpb(record.getZeroResponsePpb())
                .driftFormula(record.getDriftFormula())
                .zeroRecordId(record.getZeroRecordId())
                // 取值分钟/稳定结论直接取列（完成时冻结），不解析 execution_log——读路径零 JSON 解析
                .deviceValueMinute(record.getDeviceValueMinute())
                .stabilityOutcome(record.getStabilityOutcome())
                .build();

        return SdkExecutionResult.builder()
                .recordId(record.getId())
                .batchId(record.getBatchId())
                .triggerRequestId(record.getTriggerRequestId())
                .planId(record.getPlanId())
                .qcType(qcTypeOfRecordValue(record.getQualityControlType()))
                .instrument(instrumentOfCode(record.getParameter()))
                .triggerSource(sdkTriggerSource(TriggerSource.fromTaskTypeCode(record.getTaskType())))
                .triggerUser(record.getTriggerUser())
                .startTime(record.getStartTime())
                .endTime(record.getEndTime())
                .executionStatus(status.getCode().intValue())
                .executionStatusName(executionStatus(status))
                .failureReason(failureReasonOf(record.getFailureReason()))
                .failureDetail(MeasurementAssembler.failureDetailOf(record))
                .phaseTimelines(phases)
                .judgement(judgement)
                .measurement(measurementOf(record, pointRows, expectedType))
                .keyParameters(keyParams)
                .samplingStartTime(record.getSamplingStartTime())
                .samplingEndTime(record.getSamplingEndTime())
                .instrumentName(record.getInstrumentName())
                .instrumentNo(record.getInstrumentNo())
                // 工况结构化量（标气钢瓶快照/满量程）经装配唯一入口出量；旧扁平字段取列原值不变（原值冻结）
                .standardGas(MeasurementAssembler.standardGasOf(record))
                .fullScaleQuantity(MeasurementAssembler.fullScaleQuantityOf(record))
                .gasSource(record.getGasSource())
                .gasNo(record.getGasNo())
                .gasConcentration(record.getGasConcentration())
                .fullScale(record.getFullScale())
                .flowType(record.getFlowType())
                .flowExecutionRef(record.getFlowExecutionRef())
                .resultEvaluation(record.getResultEvaluation())
                .build();
    }

    /**
     * measurement 装配（薄委托 {@link MeasurementAssembler#assembleFromRecord} 同源入口，
     * REST 详情与 SDK 共用同一装配路径，读路径含 execution_log 解析、§3 预算单行 ≤2ms）；
     * 此处只补分型校验——行形态与查询分型不符 IAE（禁错形态成员读出）。
     */
    private SdkMeasurement measurementOf(QcmRecord record, List<QcmRecordPoint> pointRows,
                                         Class<? extends SdkMeasurement> expectedType) {
        SdkMeasurement measurement = MeasurementAssembler.assembleFromRecord(record, pointRows,
                // 配对零点记录查询面：跨度分型 pairedZeroPass 的数据源（主键单行读，判定事实只在零点记录行上）
                recordMapper::selectById);
        if (measurement != null && expectedType != null && !expectedType.isInstance(measurement)) {
            throw new IllegalArgumentException("记录质控类型与查询分型 "
                    + expectedType.getSimpleName() + " 不符: recordId=" + record.getId());
        }
        return measurement;
    }

    /** instruments JSON 数组串 → api 仪器列表；空/非法返回空列表（如实呈现，不伪造）。 */
    private static List<SdkInstrument> instrumentsOfNameJson(String instrumentsJson) {
        if (instrumentsJson == null || instrumentsJson.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> names;
        try {
            names = MAPPER.readValue(instrumentsJson,
                    MAPPER.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (Exception e) {
            return Collections.emptyList();
        }
        return instrumentsOfNames(names);
    }

    // ===== 闭域词汇翻译（§3 九域，api 枚举 ↔ 内部存储形态，全模块唯一收口点） =====

    /** api 仪器 → 内部字母名（ParameterEnum name，逻辑设备入口词汇）。 */
    private static String instrumentName(SdkInstrument instrument) {
        return ParameterEnum.valueOf(instrument.name()).getName();
    }

    /** api 仪器 → 内部存储码（qcm_record.parameter / SQL 过滤词汇）。 */
    private static String instrumentCode(SdkInstrument instrument) {
        return ParameterEnum.valueOf(instrument.name()).getCode();
    }

    /** 存储码 → api 仪器。按常量名反查而非展示名：PM2_5 展示名带点（PM2.5）不能作枚举名。
     *  译不出抛 IAE 带原码（禁伪造，R4）。 */
    private static SdkInstrument instrumentOfCode(String code) {
        for (ParameterEnum p : ParameterEnum.values()) {
            if (p.getCode().equals(code)) {
                return SdkInstrument.valueOf(p.name());
            }
        }
        throw new IllegalArgumentException("未知的仪器存储码: " + code);
    }

    /** 内部字母名列表 → api 仪器列表（qcm_plan.instruments JSON 词汇）；null 元素原样保留由校验侧报错。 */
    private static List<SdkInstrument> instrumentsOfNames(List<String> names) {
        List<SdkInstrument> out = new ArrayList<>();
        for (String name : names) {
            out.add(name == null ? null : instrumentOfName(name));
        }
        return out;
    }

    /** 内部字母名 → api 仪器（按展示名反查）；译不出抛 IAE 带原值（R4）。 */
    private static SdkInstrument instrumentOfName(String name) {
        for (ParameterEnum p : ParameterEnum.values()) {
            if (p.getName().equals(name)) {
                return SdkInstrument.valueOf(p.name());
            }
        }
        throw new IllegalArgumentException("未知的仪器: " + name);
    }

    /** api 仪器列表 → 内部字母名列表；null 列表原样返回，null 元素原样保留（残缺请求不伪造）。 */
    private static List<String> instrumentNames(List<SdkInstrument> instruments) {
        if (instruments == null) {
            return null;
        }
        List<String> out = new ArrayList<>();
        for (SdkInstrument instrument : instruments) {
            out.add(instrument == null ? null : instrumentName(instrument));
        }
        return out;
    }

    /** api 质控类型 → 内部 snake_case name（计划/请求域词汇）。 */
    private static String qcTypeName(SdkQcType qcType) {
        return QualityControlTypeEnum.valueOf(qcType.name()).getName();
    }

    /** api 质控类型 → 记录侧存储码（qcm_record.quality_control_type / SQL 过滤词汇）。
     *  与 {@link #qcTypeName} 必须分作两条：质控类型是双路径词汇（R7）——记录列落数字码
     *  （编排器 buildRecords 落 {@code qcEnum.getCode()}），计划/请求域落 snake_case name；
     *  记录侧过滤用 name 会恒查空（真库符合性 IT 实证：'span_check' 命中 0 行、码命中 108 行）。 */
    private static String qcTypeCode(SdkQcType qcType) {
        return QualityControlTypeEnum.valueOf(qcType.name()).getCode();
    }

    /** 计划侧 snake_case name → api 质控类型；译不出抛 IAE 带原值（保存时已校验，出现即缺陷）。 */
    private static SdkQcType qcTypeOfName(String name) {
        for (QualityControlTypeEnum e : QualityControlTypeEnum.values()) {
            if (e.getName().equals(name)) {
                return SdkQcType.valueOf(e.name());
            }
        }
        throw new IllegalArgumentException("未知的质控类型: " + name);
    }

    /** 记录侧数字码 → api 质控类型。历史遗留行（G-STD-4 的 calibration_check）不在闭域词汇内，
     *  如实回 null 而非整查询失败——它是代码明确证明的合法边界；其余译不出抛 IAE 带原值（R4）。 */
    private static SdkQcType qcTypeOfRecordValue(String stored) {
        if (QualityControlTypeEnum.LEGACY_CALIBRATION_CHECK_TYPE.equals(stored)) {
            return null;
        }
        QualityControlTypeEnum e = QualityControlTypeEnum.fromCode(stored);
        if (e == null) {
            throw new IllegalArgumentException("未知的质控类型存储值: " + stored);
        }
        return SdkQcType.valueOf(e.name());
    }

    /** api 触发源 → 内部触发源（同名语义直映射）。 */
    private static TriggerSource internalTriggerSource(SdkTriggerSource source) {
        return TriggerSource.valueOf(source.name());
    }

    /** 内部触发源 → api 触发源（同名语义直映射）。 */
    private static SdkTriggerSource sdkTriggerSource(TriggerSource source) {
        return SdkTriggerSource.valueOf(source.name());
    }

    /** 内部执行状态 → api 执行状态（同名语义直映射，中文名串不再出契约）。 */
    private static SdkExecutionStatus executionStatus(ExecutionStatusEnum status) {
        return SdkExecutionStatus.valueOf(status.name());
    }

    /** failure_reason 落库值 → api 失败原因；null=无结构化原因（如实透传）；译不出抛 IAE 带原值。 */
    private static SdkFailureReason failureReasonOf(String stored) {
        if (stored == null || stored.trim().isEmpty()) {
            return null;
        }
        try {
            return SdkFailureReason.valueOf(stored);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知的失败原因存储值: " + stored, e);
        }
    }

    /** api 时长覆盖 → 内部 flowParams 键值对：键换 camelCase 白名单键，整数型值归一为 Integer（校验器口径）。 */
    private static Map<String, Object> durationOverrides(Map<SdkDurationKey, Number> overrides) {
        if (overrides == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<SdkDurationKey, Number> e : overrides.entrySet()) {
            out.put(e.getKey().getKey(), widenIntegral(e.getValue()));
        }
        return out;
    }

    /**
     * 时长值类型适配：校验器要求整数秒为 Integer，SDK 侧签名是 Number——
     * 无小数部分的 Byte/Short/Integer/Long 归一为 Integer（语义同一），其余原样透传由校验器报错。
     */
    private static Object widenIntegral(Number value) {
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return value.intValue();
        }
        return value;
    }

    /** SDK 请求 → 编排器入参（REMOTE 源，planId=null，快照用请求参数自描述，词汇与计划侧快照同形态）。 */
    private static QcExecutionRequest assembleRemoteRequest(SdkTriggerRequest request) {
        return QcExecutionRequest.builder()
                .planId(null)
                .qcType(qcTypeName(request.getQcType()))
                .instruments(instrumentNames(request.getInstruments()))
                .concentrationPpb(request.getConcentrationPpb())
                .pointPercents(request.getPointPercents())
                .flowRateLpm(request.getFlowRateLpm())
                .durationOverrides(durationOverrides(request.getDurationOverrides()))
                .zeroResponseManualPpb(request.getZeroResponseManualPpb())
                .planSnapshotJson(buildRequestSnapshotJson(request))
                .build();
    }

    /**
     * 拒绝留痕（行内留痕矩阵 §7）：参数完整（req 非空）的拒绝建 N 条 FAILED 终态行，
     * reply 回带批次标识不哑拒；残缺请求（req 为 null）无自然落点，reply 拒绝 + log 兜底
     * （§7 边界1：被拒无 DB 痕，日志是唯一追溯手段）。
     */
    private SdkTriggerReply rejectedWithTrace(QcExecutionRequest req, String displayOperator,
                                              SdkReason reason, String message) {
        if (req == null) {
            log.warn("SDK 触发拒绝（{}）：残缺请求（qcType/instruments 缺失）未留痕——{}", reason, message);
            return SdkTriggerReply.rejected(reason, message);
        }
        BatchResult result = orchestrator.persistRejectedBatch(req, TriggerSource.REMOTE, displayOperator,
                reason.name(), message);
        return SdkTriggerReply.builder()
                .accepted(false)
                .batchId(result.getBatchId())
                .recordIds(result.getRecordIds())
                .triggerRequestId(result.getTriggerRequestId())
                .reason(reason)
                .message(message + "；本批次 " + result.getRecordIds().size()
                        + " 条记录已写 FAILED 终态留痕（" + reason.name() + "）")
                .build();
    }

    /**
     * 存储侧拼平（来源契约 §6）：PLATFORM 且 ip 非空 → {@code name@ip[:port]}，其余形态 → name。
     * PLATFORM 缺 ip 时退化为仅 name（网络边界漏填不伪造对端信息）。
     */
    private static String displayOperator(SdkOperator operator) {
        if (operator.getSourceType() == SdkOperatorSource.PLATFORM
                && operator.getIp() != null && !operator.getIp().trim().isEmpty()) {
            return operator.getPort() != null
                    ? operator.getName() + "@" + operator.getIp() + ":" + operator.getPort()
                    : operator.getName() + "@" + operator.getIp();
        }
        return operator.getName();
    }

    /**
     * 建行前置的参数完整性判定（§7 边界1）：质控类型/仪器已由 api 枚举在编译期闭域，
     * 剩余的「残缺」只有字段缺失——qcm_record 五个 NOT NULL 业务列填得出才建留痕行。
     * 只判「填得出」不判「合法」：其余字段非法走留痕，残缺请求走纯 reply 拒绝。
     */
    private static boolean isRequestParseable(SdkTriggerRequest request) {
        if (request.getQcType() == null) {
            return false;
        }
        if (request.getInstruments() == null || request.getInstruments().isEmpty()) {
            return false;
        }
        for (SdkInstrument instrument : request.getInstruments()) {
            if (instrument == null) {
                return false;
            }
        }
        return true;
    }

    /** SDK 请求 → 校验器入参等价物（仅执行参数域字段，词汇已换算为校验器存储形态）。 */
    private static PlanSaveDto toPlanSaveDto(SdkTriggerRequest request) {
        PlanSaveDto dto = new PlanSaveDto();
        dto.setQcType(request.getQcType() == null ? null : qcTypeName(request.getQcType()));
        dto.setInstruments(instrumentNames(request.getInstruments()));
        dto.setConcentrationPpb(request.getConcentrationPpb());
        dto.setPointPercents(request.getPointPercents());
        dto.setFlowRateLpm(request.getFlowRateLpm());
        dto.setDurationOverrides(durationOverrides(request.getDurationOverrides()));
        dto.setZeroResponseManualPpb(request.getZeroResponseManualPpb());
        return dto;
    }

    /** 无计划的 SDK 直接触发：快照用请求参数自描述（计划删除后记录仍可溯源，FR-04-09 同语义）。
     *  快照落内部存储词汇（与计划触发侧快照同形态），api 枚举不出现在存储面。 */
    private static String buildRequestSnapshotJson(SdkTriggerRequest request) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("source", "REMOTE_SDK");
        snapshot.put("operator", operatorSnapshot(request.getOperator()));
        snapshot.put("qcType", request.getQcType() == null ? null : qcTypeName(request.getQcType()));
        snapshot.put("instruments", instrumentNames(request.getInstruments()));
        snapshot.put("concentrationPpb", request.getConcentrationPpb());
        snapshot.put("pointPercents", request.getPointPercents());
        snapshot.put("flowRateLpm", request.getFlowRateLpm());
        snapshot.put("durationOverrides", durationOverrides(request.getDurationOverrides()));
        return JsonUtils.toJsonString(snapshot);
    }

    /** 操作者结构化留痕：形态/标识/对端网络信息原样进快照，不拼平（拼平结果只落 trigger_user 列）。 */
    private static Map<String, Object> operatorSnapshot(SdkOperator operator) {
        Map<String, Object> operatorMap = new LinkedHashMap<>();
        operatorMap.put("sourceType", operator.getSourceType() == null ? null : operator.getSourceType().name());
        operatorMap.put("name", operator.getName());
        operatorMap.put("ip", operator.getIp());
        operatorMap.put("port", operator.getPort());
        return operatorMap;
    }

    private static ExecutionStatusEnum statusOf(Integer code) {
        if (code == null) {
            throw new IllegalArgumentException("记录执行状态为空，无法映射状态名");
        }
        for (ExecutionStatusEnum e : ExecutionStatusEnum.values()) {
            if (e.getCode().intValue() == code) {
                return e;
            }
        }
        throw new IllegalArgumentException("未知的执行状态编码: " + code);
    }

    /** 终态 = 成功/失败；等待中/执行中/手动中止中均为进行态（STOPPING 由 flow.stop 异步收敛）。 */
    private static boolean isTerminal(ExecutionStatusEnum status) {
        return status == ExecutionStatusEnum.SUCCESS || status == ExecutionStatusEnum.FAILED;
    }

    private static Map<String, Object> parseSnapshot(String recordSnapshot) {
        if (recordSnapshot == null || recordSnapshot.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        return JsonUtils.parseMap(recordSnapshot, String.class, Object.class);
    }
}
