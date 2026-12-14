package com.ecat.integration.EnvQualityControlManagerIntegration.tasks;

import com.ecat.core.EcatCore;
import com.ecat.integration.EcatCoreRuoyiIntegration.EcatCoreRuoyiIntegration;
import com.ecat.core.Task.Task;
import com.ecat.core.Utils.DynamicConfig.ConfigDefinition;
import com.ecat.core.Utils.DynamicConfig.ConfigItem;
import com.ecat.core.Utils.DynamicConfig.ConfigItemBuilder;
import com.ecat.core.Utils.DynamicConfig.StringEnumValidator;
import com.ecat.core.Utils.DynamicConfig.StringLengthValidator;
import com.ecat.integration.EnvCalibrationComposerIntegration.AccuracyResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.CheckResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.ConversionResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.DeviceCoefficient;
import com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorResultBase;
import com.ecat.integration.EnvCalibrationComposerIntegration.MultiResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.PrecisionResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.StabilityTrace;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.QcmExecutionOrchestrator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.QcResultFormatter;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.QcExecutionRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.LogicDeviceReportSupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.TaskTypeEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 标准质控任务（薄适配层，G-STRUCT-1）：quartz/hj212 参数签名与语义不变（triggerType/
 * qualityControlType/parameter/targetFlowLpm），组 {@link QcExecutionRequest} 交
 * {@link QcmExecutionOrchestrator} 统一编排；同时以 {@link QcResultFormatter} 身份向编排器
 * 提供本类 constructResult 的结果格式化能力（5.2 再合并人工核查版）。
 *
 * @author coffee
 */
public class EnvQualityControlTask extends Task implements QcResultFormatter {

    protected final Logger log = LoggerFactory.getLogger(this.getClass());

    public EnvQualityControlTask(){
    }
    @Override
    public String getTaskName() {
        return "EnvQualityControlTask";
    }

    @Override
    public String getDescription() {
        return "质控任务";
    }

    @Override
    protected ConfigDefinition getConfigDefinition() {
        // 定义配置项

        Set<String> validTriggerTypekValues = new HashSet<>(Arrays.asList("0", "1", "2", "3"));
        Set<String> validTaskTypeValues = TaskTypeEnum.getAllTaskTypeCodes();
        Set<String> validParameterValues = ParameterEnum.getAllParameterNameSet();
        Set<String> validQualityControlTypeValues = QualityControlTypeEnum.getAllQualityControlTypeNameSet();

        ConfigDefinition configDefinition = new ConfigDefinition();
        ConfigItemBuilder builder = new ConfigItemBuilder()
                .add(new ConfigItem<>("triggerType", String.class, false, null, new StringEnumValidator(validTriggerTypekValues)))
                .add(new ConfigItem<>("taskType", String.class, false, null, new StringEnumValidator(validTaskTypeValues)))
                .add(new ConfigItem<>("qualityControlType", String.class, true, null, new StringEnumValidator(validQualityControlTypeValues)))
                .add(new ConfigItem<>("parameter", String.class, true, null, new StringEnumValidator(validParameterValues)))
                .add(new ConfigItem<>("deviceId", String.class, false, null, new StringLengthValidator(1, 50)));

        configDefinition.define(builder);
        return configDefinition;
    }

    /**
     * 构造结果
     * @param params 入参
     * @param result 执行结果
     * @param envQualityControlTypeCode 质控类型code
     * @param qcRecordId 小于 0 时不写入关键参数快照（失败路径等）；否则在任务完成时刻抓取当前分析仪关键参数（编排器后续写入 {@link QualityControlExecutionLogHelper#QC_PHASE_TIMELINES_KEY} 时，报告侧优先按读数相位时间窗回退）。
     * @return 记录质控最终入库的参数+结果
     */
    protected String constructResult(EcatCore core, Map<String, Object> params, ExecutorResultBase result,
                                       String envQualityControlTypeCode, long qcRecordId) {

        Map<String, Object> serializableParams = serializableTaskParamsForLog(params);

        Map<String, Object> metrics = new LinkedHashMap<>();

        // 零点/跨度共用同一 CheckResult 载荷结构（G-STRUCT-2：合并原 6 行重复分支，行为由
        // EnvQualityControlTaskConstructResultTest 锁死）。记录侧按落库码取族：多仪器两类型的
        // 台账行落单气零点码（检查及校准落 "0"、只检查落 "8"），故本分支显式认单气两族码
        // "0"/"8"/"1"/"9"——不随计划侧族定义自动扩展，多仪器自身码 "7"/"10" 不出现在记录列，
        // 与未知码同走显式失败（现状严格语义，不静默错值）
        QualityControlTypeEnum recordType = QualityControlTypeEnum.fromCode(envQualityControlTypeCode);
        if (recordType == QualityControlTypeEnum.ZERO_CHECK || recordType == QualityControlTypeEnum.ZERO_CHECK_ONLY
                || recordType == QualityControlTypeEnum.SPAN_CHECK || recordType == QualityControlTypeEnum.SPAN_CHECK_ONLY) {
            CheckResult checkResult = (CheckResult) result;
            float resultValue = checkResult.getResult();
            float stdValue = checkResult.getStdValue();
            float deviceValue = checkResult.getDeviceValue();
            float checkPassLimit = checkResult.getCheckPassLimit();
            float checkCalibLimit = checkResult.getCheckCalibLimit();
            metrics.put("resultValue", resultValue);
            metrics.put("stdValue", stdValue);
            metrics.put("deviceValue", deviceValue);
            metrics.put("checkPassLimit", checkPassLimit);
            metrics.put("checkCalibLimit", checkCalibLimit);
            metrics.put("isPass", result.isPass());
            if (checkResult.getVerificationValue() != null) {
                metrics.put("verificationValue", checkResult.getVerificationValue());
            }
            // 跨度漂移判定事实三键（与冻结列同名契约）：非空才落键，缺省=未产生判定事实；
            // 系数逐通道六键全写——校准后未发生就是 null，不拿校准前值冒充；空列表与缺省同义不落键。
            // 多仪器逐气分发经同一格式化器，各气子结果自带各自系数，无需另写。
            if (checkResult.getDriftFormula() != null && !checkResult.getDriftFormula().isEmpty()) {
                metrics.put("driftFormula", checkResult.getDriftFormula());
            }
            if (checkResult.getZeroResponsePpb() != null) {
                metrics.put("zeroResponsePpb", checkResult.getZeroResponsePpb());
            }
            List<DeviceCoefficient> deviceCoefficients = checkResult.getDeviceCoefficients();
            if (deviceCoefficients != null && !deviceCoefficients.isEmpty()) {
                List<Map<String, Object>> coeffRows = new ArrayList<>();
                for (DeviceCoefficient coefficient : deviceCoefficients) {
                    Map<String, Object> coeffRow = new LinkedHashMap<>();
                    coeffRow.put("channel", coefficient.getChannel());
                    coeffRow.put("slopeBefore", coefficient.getSlopeBefore());
                    coeffRow.put("interceptBefore", coefficient.getInterceptBefore());
                    coeffRow.put("slopeAfter", coefficient.getSlopeAfter());
                    coeffRow.put("interceptAfter", coefficient.getInterceptAfter());
                    coeffRow.put("reason", coefficient.getReason());
                    coeffRows.add(coeffRow);
                }
                metrics.put("deviceCoefficients", coeffRows);
            }

            // 取值分钟与稳定度评估轨迹（判定数据源=已入库分钟均值的留痕）：非空才落键，
            // 未取数（含历史存量形态）不落 null 占位
            if (checkResult.getDeviceValueMinute() != null) {
                metrics.put("deviceValueMinute", checkResult.getDeviceValueMinute().toString());
            }
            Map<String, Object> deviceStabilityLog = StabilityTraceLog.toLogMap(checkResult.getDeviceStability());
            if (deviceStabilityLog != null) {
                metrics.put("deviceStability", deviceStabilityLog);
            }
            if (checkResult.getVerificationMinute() != null) {
                metrics.put("verificationMinute", checkResult.getVerificationMinute().toString());
            }
            Map<String, Object> verificationStabilityLog =
                    StabilityTraceLog.toLogMap(checkResult.getVerificationStability());
            if (verificationStabilityLog != null) {
                metrics.put("verificationStability", verificationStabilityLog);
            }

        } else if (envQualityControlTypeCode.equals(QualityControlTypeEnum.MULTI_CHECK.getCode())) {
            // composer MultiPointCheckFlow 实际返回 MultiResult（斜率/截距/相关系数/点位序列）；
            // 历史上此处曾有一段条件完全重复的 CheckResult 分支抢先命中，MultiResult 进来即
            // ClassCastException（bugs/bug-record-20260902-161500，TDD 修复：multiCheckBranch_acceptsMultiResult）
            MultiResult multiResult = (MultiResult) result;
            float slope = multiResult.getSlope();
            float intercept = multiResult.getIntercept();
            float correlation = multiResult.getCorrelation();
            List<Float> deviceValues = multiResult.getDeviceValues();
            List<Float> stdValues = multiResult.getStdValues();
            float check_r_min = multiResult.getCheck_r_min();
            float check_a_max = multiResult.getCheck_a_max();
            float check_a_min = multiResult.getCheck_a_min();
            float check_b_scope = multiResult.getCheck_b_scope();
            metrics.put("slope", slope);
            metrics.put("intercept", intercept);
            metrics.put("correlation", correlation);
            metrics.put("deviceValues", deviceValues);
            metrics.put("stdValues", stdValues);
            metrics.put("check_r_min", check_r_min);
            metrics.put("check_a_max", check_a_max);
            metrics.put("check_a_min", check_a_min);
            metrics.put("check_b_scope", check_b_scope);
            metrics.put("isPass", result.isPass());
            putMinuteAndStabilityLists(metrics, multiResult.getDeviceValueMinutes(), multiResult.getStabilities());

        } else if (envQualityControlTypeCode.equals(QualityControlTypeEnum.PRECISION_CHECK.getCode())) {
            PrecisionResult precisionResult = (PrecisionResult) result;
            float precision = precisionResult.getPrecision();
            float mean = precisionResult.getMean();
            float standardDeviation = precisionResult.getStandardDeviation();
            float checkRsd20Max = precisionResult.getCheckRsd20Max();
            float deviceStdGas = precisionResult.getDeviceStdGas();
            List<Float> deviceValues = precisionResult.getDeviceValues();
            metrics.put("precision", precision);
            metrics.put("mean", mean);
            metrics.put("standardDeviation", standardDeviation);
            metrics.put("deviceStdGas", deviceStdGas);
            metrics.put("devicesStdGas", deviceStdGas);
            metrics.put("checkRsd20Max", checkRsd20Max);
            metrics.put("deviceValues", deviceValues);
            metrics.put("isPass", result.isPass());
            putMinuteAndStabilityLists(metrics, precisionResult.getDeviceValueMinutes(),
                    precisionResult.getStabilities());

        } else if (envQualityControlTypeCode.equals(QualityControlTypeEnum.ACCURACY_CHECK.getCode())) {
            AccuracyResult accuracyResult = (AccuracyResult) result;
            float slope = accuracyResult.getSlope();
            float intercept = accuracyResult.getIntercept();
            float correlation = accuracyResult.getCorrelation();
            List<Float> deviceValues = accuracyResult.getDeviceValues();
            List<Float> stdValues = accuracyResult.getStdValues();
            float check_r_min = accuracyResult.getCheck_r_min();
            float check_a_max = accuracyResult.getCheck_a_max();
            float check_a_min = accuracyResult.getCheck_a_min();
            float check_b_scope = accuracyResult.getCheck_b_scope();
            metrics.put("slope", slope);
            metrics.put("intercept", intercept);
            metrics.put("correlation", correlation);
            metrics.put("deviceValues", deviceValues);
            metrics.put("stdValues", stdValues);
            metrics.put("check_r_min", check_r_min);
            metrics.put("check_a_max", check_a_max);
            metrics.put("check_a_min", check_a_min);
            metrics.put("check_b_scope", check_b_scope);
            metrics.put("relativeError", accuracyResult.getRelativeError());
            // 零点梯度不参与 D 求和（分母不计该点）：落库带上被跳过的零点数，报告/手算 D 的分母才对得上
            metrics.put("zeroPointsSkipped", accuracyResult.getZeroPointsSkipped());
            metrics.put("isPass", result.isPass());
            putMinuteAndStabilityLists(metrics, accuracyResult.getDeviceValueMinutes(),
                    accuracyResult.getStabilities());

        } else if (envQualityControlTypeCode.equals(QualityControlTypeEnum.CONVERSION_CHECK.getCode())) {
            ConversionResult conversionResult = (ConversionResult) result;
            float efficiency = conversionResult.getEfficiency();
            List<Float> origNoDatas = conversionResult.getOrigNoDatas();
            List<Float> origNoxDatas = conversionResult.getOrigNoxDatas();
            List<Float> remNoDatas = conversionResult.getRemNoDatas();
            List<Float> remNoxDatas = conversionResult.getRemNoxDatas();
            Float origNoAvg = conversionResult.getOrigNoAvg();
            Float origNoxAvg = conversionResult.getOrigNoxAvg();
            Float remNoAvg = conversionResult.getRemNoAvg();
            Float remNoxAvg = conversionResult.getRemNoxAvg();
            metrics.put("efficiency", efficiency);
            metrics.put("origNoDatas", origNoDatas);
            metrics.put("origNoxDatas", origNoxDatas);
            metrics.put("origNoAvg", origNoAvg);
            metrics.put("origNoxAvg", origNoxAvg);
            metrics.put("remNoDatas", remNoDatas);
            metrics.put("remNoAvg", remNoAvg);
            metrics.put("remNoxDatas", remNoxDatas);
            metrics.put("remNoxAvg", remNoxAvg);
            metrics.put("isPass", result.isPass());
            putMinuteList(metrics, "origNoMinutes", conversionResult.getOrigNoMinutes());
            putMinuteList(metrics, "origNoxMinutes", conversionResult.getOrigNoxMinutes());
            putMinuteList(metrics, "remNoMinutes", conversionResult.getRemNoMinutes());
            putMinuteList(metrics, "remNoxMinutes", conversionResult.getRemNoxMinutes());
            putStabilityList(metrics, "origNoStabilities", conversionResult.getOrigNoStabilities());
            putStabilityList(metrics, "origNoxStabilities", conversionResult.getOrigNoxStabilities());
            putStabilityList(metrics, "remNoStabilities", conversionResult.getRemNoStabilities());
            putStabilityList(metrics, "remNoxStabilities", conversionResult.getRemNoxStabilities());

        } else {
            throw new UnsupportedOperationException("暂不支持该类型质控");
        }

        List<Map<String, Object>> keySnapshot;
        if (qcRecordId < 0) {
            keySnapshot = Collections.emptyList();
        } else {
            String paramStr = params != null ? (String) params.get("parameter") : null;
            String gasName = paramStr != null ? ParameterEnum.valueOf(paramStr).name() : null;
            keySnapshot = buildKeyParametersSnapshotAtComplete(core, gasName);
        }
        // 一本账 2026-09-18 定案：execution_log 不再落 stdGas 浓度键（qcm_record 表列受理定格为唯一真相源）
        return QualityControlExecutionLogHelper.toExecutionLogJson(serializableParams, metrics, result, keySnapshot);
    }

    /** 多点/精密度/准确度分支共用：取值分钟列表与轨迹列表成对落键，与读数列表按下标对齐。 */
    private static void putMinuteAndStabilityLists(Map<String, Object> metrics,
                                                   List<Instant> deviceValueMinutes,
                                                   List<StabilityTrace> stabilities) {
        putMinuteList(metrics, "deviceValueMinutes", deviceValueMinutes);
        putStabilityList(metrics, "stabilities", stabilities);
    }

    /**
     * 取值分钟列表落键：元素转 ISO-8601 串；哨兵轮（缺监测仪跳过的轮次）元素为 null 时保位对齐，
     * 不挪下标；列表缺省/为空与「未产生判定事实」同义不落键。
     */
    private static void putMinuteList(Map<String, Object> metrics, String key, List<Instant> minutes) {
        if (minutes == null || minutes.isEmpty()) {
            return;
        }
        List<String> logList = new ArrayList<>(minutes.size());
        for (Instant minute : minutes) {
            logList.add(minute != null ? minute.toString() : null);
        }
        metrics.put(key, logList);
    }

    /**
     * 判定轨迹列表落键：元素经 {@link StabilityTraceLog#toLogMap} 转 JSON 安全 Map；
     * 哨兵轮元素为 null 时保位对齐；列表缺省/为空不落键。
     */
    private static void putStabilityList(Map<String, Object> metrics, String key, List<StabilityTrace> stabilities) {
        if (stabilities == null || stabilities.isEmpty()) {
            return;
        }
        List<Map<String, Object>> logList = new ArrayList<>(stabilities.size());
        for (StabilityTrace stability : stabilities) {
            logList.add(StabilityTraceLog.toLogMap(stability));
        }
        metrics.put(key, logList);
    }

    private static Map<String, Object> serializableTaskParamsForLog(Map<String, Object> params) {
        Map<String, Object> serializableParams = new LinkedHashMap<>();
        if (params == null) {
            return serializableParams;
        }
        for (Map.Entry<String, Object> e : params.entrySet()) {
            Object v = e.getValue();
            if (QualityControlExecutionLogHelper.QC_PHASE_TIMELINES_KEY.equals(e.getKey()) && v instanceof List) {
                serializableParams.put(e.getKey(), new ArrayList<>((List<?>) v));
                continue;
            }
            if (v == null || v instanceof String || v instanceof Number || v instanceof Boolean) {
                serializableParams.put(e.getKey(), v);
            }
        }
        return serializableParams;
    }


    private String executionLogJsonForStubResult(EcatCore core, Map<String, Object> params, ExecutorResultBase stub, long qcRecordId) {
        Map<String, Object> serializableParams = serializableTaskParamsForLog(params);
        List<Map<String, Object>> keySnapshot;
        if (qcRecordId < 0) {
            keySnapshot = Collections.emptyList();
        } else {
            String paramStr = params != null ? (String) params.get("parameter") : null;
            String gasName = paramStr != null ? ParameterEnum.valueOf(paramStr).name() : null;
            keySnapshot = buildKeyParametersSnapshotAtComplete(core, gasName);
        }
        // 一本账 2026-09-18 定案：execution_log 不再落 stdGas 浓度键（表列受理定格为唯一真相源）
        return QualityControlExecutionLogHelper.toExecutionLogJson(serializableParams, Collections.emptyMap(), stub,
                keySnapshot);
    }

    private List<Map<String, Object>> buildKeyParametersSnapshotAtComplete(EcatCore core, String gasParameterName) {
        if (core == null || gasParameterName == null || gasParameterName.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            List<Map<String, Object>> rows = LogicDeviceReportSupport.buildAnalyzerKeyParameters(core, gasParameterName);
            return rows != null ? rows : Collections.emptyList();
        } catch (Exception e) {
            log.debug("keyParametersSnapshot skipped: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /** QcResultFormatter：标准质控负责除人工核查外的全部质控类型。 */
    @Override
    public boolean supports(String qualityControlTypeCode) {
        return !QualityControlTypeEnum.AUDIT_SPAN_CHECK.getCode().equals(qualityControlTypeCode);
    }

    @Override
    public String format(EcatCore core, Map<String, Object> params, ExecutorResultBase result,
                         String qualityControlTypeCode, long qcRecordId) {
        return constructResult(core, params, result, qualityControlTypeCode, qcRecordId);
    }

    @Override
    public String formatStub(EcatCore core, Map<String, Object> params, ExecutorResultBase stub,
                             String qualityControlTypeCode, long qcRecordId) {
        return executionLogJsonForStubResult(core, params, stub, qcRecordId);
    }

    /**
     * 薄适配层：解析 quartz/hj212 契约参数 → 统一触发编排器（G-STRUCT-1）。
     * 签名与参数语义不变（triggerType/qualityControlType/parameter/targetFlowLpm）。
     */
    @Override
    protected void executeImpl(Map<String, Object> parameters) {
        try {
            String triggerType = (String) parameters.get("triggerType");
            String qualityControlType = (String) parameters.get("qualityControlType");
            String parameter = (String) parameters.get("parameter");
            EcatCore core = (EcatCore) parameters.remove("core");  // 弹出core以便编排器使用
            Number flowRateNum = (Number) parameters.get("targetFlowLpm");

            // G-BUG-8：不再持有惰性 mry 字段（任务实例可被并发调度，字段竞态）；每次执行按 core 现取编排器 bean
            EcatCoreRuoyiIntegration mry = (EcatCoreRuoyiIntegration) core.getIntegrationRegistry()
                    .getIntegration("integration-ecat-core-ruoyi");
            QcmExecutionOrchestrator orchestrator = mry.getSpringBean(QcmExecutionOrchestrator.class);
            if (orchestrator == null) {
                throw new IllegalStateException("QcmExecutionOrchestrator bean 不存在，质控任务无法触发");
            }

            // quartz 参数无用户上下文：parameters 带 user key 则用之，否则 system（G-STD-4：废弃 "admin" 硬编码；
            // 页面手动执行的真实用户由 2.4 controller 直调编排器传入）
            Object user = parameters.get("user");
            String triggerUser = user instanceof String && !((String) user).trim().isEmpty()
                    ? (String) user : "system";

            QcExecutionRequest request = QcExecutionRequest.builder()
                    .qcType(qualityControlType)
                    .instruments(Collections.singletonList(parameter))
                    .flowRateLpm(flowRateNum != null ? BigDecimal.valueOf(flowRateNum.doubleValue()) : null)
                    .build();

            BatchResult result = orchestrator.triggerExecution(request,
                    TriggerSource.fromTaskTypeCode(triggerType), triggerUser);
            if (result.getStatus() != BatchResult.Status.ACCEPTED) {
                // 拒绝已落库留痕；向任务框架重抛保持旧可观测契约（调用方按失败处理）。
                // 文案按拒绝状态映射（rejectMessageOf）：忙/未接线/预检拒处置方向不同，
                // 不再一律错报「已有执行中的校准任务」
                log.error("task rejected: {} batch={}", result.getFailureReason(), result.getBatchId());
                throw new RuntimeException(QcmExecutionOrchestrator.rejectMessageOf(result));
            }
            log.info("task success. batch={}", result.getBatchId());
        } catch (Exception e) {
            log.error("task failed " + e.getMessage());
            throw new RuntimeException(e);
        }
    }
}
