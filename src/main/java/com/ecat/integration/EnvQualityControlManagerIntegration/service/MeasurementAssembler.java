package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvCalibrationComposerIntegration.QcGas;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcNumericRules;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AccuracyMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AuditSpanMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ConversionMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiPointMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.PrecisionMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkCoefficient;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkCurveCoefficient;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDeviceCoefficient;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDriftFormula;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkFailureDetail;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkGasChannel;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkGasKind;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkLimit;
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
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ExecutionStatusEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QcmGasResolver;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import com.ecat.core.State.Unit.AirVolumeUnit;
import com.ecat.core.State.Unit.NoConversionUnit;
import com.ecat.core.State.Unit.RatioUnit;
import com.ecat.core.State.UnitInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * measurement 装配器（设计稿 §1.3 结果结构 v2，装配唯一入口）：记录行 + 点表 + execution_log JSON +
 * record_snapshot + device_coeffs → 按质控类型分型的强类型 measurement。
 * 非 bean 的静态工具类——不进 Spring 容器即不在 bean 早期内省路径上（bean 类早期引用
 * composer 类型会在 composer 集成加载前触发类校验 NoClassDefFoundError），
 * composer 依赖随首读类加载（彼时 composer 必已就位）。
 *
 * <p><b>取数规则（读侧唯一入口定案）：执行日志优先</b>——log 是 flow 的权威产物且带时间与明细；
 * 无日志（REST 人工录入直写列、legacy 存量）才回落记录列；子表（点表）排在日志之后
 * （点表是列的派生序列面）。例外边界：跨度「配对零点」组（漂移值/记录 id/来源/公式）取
 * <strong>冻结列</strong>为唯一真相——五列由编排器完成时成组快照，语义就是零点记录被改/被删
 * 也不丢，log 侧不承载成组事实。旧扁平字段面（{@code SdkExecutionResult.Judgement} 与头字段）
 * 继续取列原值不变（旧扁平字段原值冻结），与本装配互不影响。</p>
 *
 * <p>单位口径（唯一真相源=composer 工厂）：落库浓度一律 ppb（composer 内部
 * {@code PpbConverter} 统一），浓度族输入恒 {@link AirVolumeUnit#PPB}，工厂按气种规则换算
 * （CO→ppm 3 位、其余 ppb 2 位）；百分比指标输入 {@link RatioUnit#PERCENT}；斜率/相关系数输入
 * {@link NoConversionUnit} unitless；截距是浓度类只修约（{@code of(CURVE_INTERCEPT, v, PPB)}）。
 * 每个数值都经 {@code QcQuantity.of} 再拷成 {@link SdkQuantity}——换算修约全系统单份实现。</p>
 *
 * <p>哨兵契约：读数为 null/NaN → 该条 {@code SdkTimedQuantity.value == null}、
 * minute 照给、不丢条；哨兵槽位的单位三元直取 composer 规则访问器 concentrationUnit(QcGas)/
 * concentrationDecimals(QcGas)（不造量——单位/位数单一来源）。NaN/Infinity 一律在进工厂前拦下。
 * 存量记录缺键 → 对应字段 null，不抛不伪造。
 * 气种解析单点 {@link QcmGasResolver}，未知参数 IAE 带原值；qcType 与分型不符 IAE。</p>
 *
 * @author coffee
 */
public final class MeasurementAssembler {

    private static final Logger log = LoggerFactory.getLogger(MeasurementAssembler.class);

    /** 无量纲单位（斜率/相关系数）：串由工厂产出，此常量仅是 of() 的输入单位声明。 */
    private static final NoConversionUnit UNITLESS = NoConversionUnit.of("unitless");

    /** composer 人工核查 checkTime 落库串格式（UTC 墙钟，AuditCheckFlow 语义）。 */
    private static final DateTimeFormatter AUDIT_CHECK_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private MeasurementAssembler() {
    }

    /**
     * 面向「已加载记录」的便捷装配（读面同源入口，SDK 与 REST 详情共用）：成功终态行按行质控类型
     * 构造；失败/运行中 null；历史遗留行（质控类型不在词汇域）null；参数在气种词汇外的存量行
     * （量契约只覆盖气态词汇）null 并 log 兜底——与遗留行同一处理层级；其余坏数据（非法分钟/
     * 坏 JSON）照常硬抛。device_coeffs 与 record_snapshot 由本入口解析（调用方免重复解析）。
     * 分型校验（查询分型与行形态不符）由调用方按需把关——本入口无分型上下文。
     * 配对零点记录查询面未提供（见 {@link #assembleFromRecord(QcmRecord, List, Function)}），
     * 跨度分型的 pairedZeroPass 如实 null。
     */
    public static SdkMeasurement assembleFromRecord(QcmRecord record, List<QcmRecordPoint> pointRows) {
        return assembleFromRecord(record, pointRows, null);
    }

    /**
     * 同上，另带配对零点记录查询面：跨度行配对零点记录 id 非空且来源为系统配对时，
     * 经本查询面装载配对零点记录行以取其判定结论（{@code pairedZeroPass}）——判定事实只在
     * 零点记录行上，跨度快照不复制。查询面返回 null（配对记录已删）pass 如实 null。
     *
     * @param pairedRecordLookup 配对零点记录 id → 记录行；null=调用方不提供（pairedZeroPass null）
     */
    public static SdkMeasurement assembleFromRecord(QcmRecord record, List<QcmRecordPoint> pointRows,
                                                    Function<Long, QcmRecord> pairedRecordLookup) {
        if (record == null) {
            return null;
        }
        if (executionStatusOf(record.getExecutionStatus()) != ExecutionStatusEnum.SUCCESS) {
            return null;
        }
        SdkQcType qcType = qcTypeOfRecordValue(record.getQualityControlType());
        if (qcType == null) {
            return null;
        }
        // 气种词汇外的存量行（历史 PM 质控）：头字段照常返回、measurement 如实 null，不整查询失败
        try {
            QcmGasResolver.fromParameter(record.getParameter());
        } catch (IllegalArgumentException e) {
            log.warn("记录 {} 气种词汇外，measurement 如实 null：{}", record.getId(), e.getMessage());
            return null;
        }
        return assemble(record, qcType, pointRows, record.getExecutionLog(),
                parseRecordSnapshot(record.getRecordSnapshot()),
                parseDeviceCoefficients(record.getDeviceCoeffs(), record.getId()),
                pairedRecordLookup);
    }

    /**
     * device_coeffs jsonb 数组串 → 设备校准系数 api 读面。NULL/空白 → null（无快照的存量记录
     * 如实为 null，不给空列表冒充「有」）；畸形 JSON/元素形态不符抛 IllegalStateException 带
     * recordId——系数错用比缺用更危险，坏行可见不吞。
     */
    public static List<SdkDeviceCoefficient> parseDeviceCoefficients(String deviceCoeffsJson, Long recordId) {
        if (deviceCoeffsJson == null || deviceCoeffsJson.trim().isEmpty()) {
            return null;
        }
        try {
            List<Object> rows = JsonUtils.parseList(deviceCoeffsJson, Object.class);
            List<SdkDeviceCoefficient> coefficients = new ArrayList<>(rows.size());
            for (Object row : rows) {
                Map<?, ?> coeff = (Map<?, ?>) row;
                coefficients.add(SdkDeviceCoefficient.builder()
                        .channel((String) coeff.get("channel"))
                        .slopeBefore(floatOf(coeff.get("slopeBefore")))
                        .interceptBefore(floatOf(coeff.get("interceptBefore")))
                        .slopeAfter(floatOf(coeff.get("slopeAfter")))
                        .interceptAfter(floatOf(coeff.get("interceptAfter")))
                        .reason((String) coeff.get("reason"))
                        .build());
            }
            return coefficients;
        } catch (RuntimeException e) {
            throw new IllegalStateException("device_coeffs 非法 JSON: recordId=" + recordId, e);
        }
    }

    /** jsonb 数值按 Jackson 缺省映射（整数 Integer/小数 Double）→ Float 原值转换，不修约（原值面）。 */
    private static Float floatOf(Object value) {
        return value == null ? null : ((Number) value).floatValue();
    }

    /** 记录执行状态码 → 内部枚举；空/未知编码 IAE（与读面出口翻译同一纪律）。 */
    private static ExecutionStatusEnum executionStatusOf(Integer code) {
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

    /** 记录侧数字码 → api 质控类型。历史遗留行（calibration_check）不在闭域词汇内，如实回 null
     *  而非整查询失败——它是代码明确证明的合法边界；其余译不出抛 IAE 带原值。 */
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

    /** record_snapshot JSON → Map；空白快照空表（存量缺键语义）。 */
    private static Map<String, Object> parseRecordSnapshot(String recordSnapshot) {
        if (recordSnapshot == null || recordSnapshot.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        return JsonUtils.parseMap(recordSnapshot, String.class, Object.class);
    }

    /**
     * 装配入口。executionLogJson 解析复用 {@link QualityControlExecutionLogHelper}
     * （运行中纯文本 log → 空 root/metrics，字段如实 null）。
     *
     * @param record             记录行（列兜底真相源 + 配对零点/仪器/标气冻结列）
     * @param qcType             记录质控类型（null 由调用方短路为 measurement=null，历史遗留行）
     * @param points             qcm_record_point 子表行（seq 升序；多点/精密度序列的日志兜底面）
     * @param executionLogJson   qcm_record.execution_log 原串
     * @param recordSnapshot     触发快照 Map（pointPercents/durationOverrides）
     * @param deviceCoefficients 已解析的系数快照读面（null=存量无快照）
     * @param pairedRecordLookup 配对零点记录查询面（跨度分型 pairedZeroPass 用；null=不查）
     * @return 分型 measurement（7 形态闭集之一）
     * @throws IllegalArgumentException qcType 无对应分型 / 参数码不可识别 / 判定限缺气种 / 词汇外值
     */
    public static SdkMeasurement assemble(QcmRecord record, SdkQcType qcType,
                                          List<QcmRecordPoint> points, String executionLogJson,
                                          Map<String, Object> recordSnapshot,
                                          List<SdkDeviceCoefficient> deviceCoefficients) {
        return assemble(record, qcType, points, executionLogJson, recordSnapshot,
                deviceCoefficients, null);
    }

    /** 全参装配（见六参重载说明；{@code pairedRecordLookup} 仅跨度分型消费）。 */
    public static SdkMeasurement assemble(QcmRecord record, SdkQcType qcType,
                                          List<QcmRecordPoint> points, String executionLogJson,
                                          Map<String, Object> recordSnapshot,
                                          List<SdkDeviceCoefficient> deviceCoefficients,
                                          Function<Long, QcmRecord> pairedRecordLookup) {
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(executionLogJson);
        Map<String, Object> metrics = QualityControlExecutionLogHelper.metricsForReport(executionLogJson);
        Map<String, Object> params = paramsOf(root);
        switch (qcType) {
            case ZERO_CHECK:
            case ZERO_CHECK_ONLY:
            case MULTI_ZERO_CHECK:
            case MULTI_ZERO_CHECK_ONLY:
                return zeroCheck(record, metrics, executionLogJson, deviceCoefficients);
            case SPAN_CHECK:
            case SPAN_CHECK_ONLY:
                return spanCheck(record, metrics, executionLogJson, deviceCoefficients, pairedRecordLookup);
            case MULTI_CHECK:
                return multiPoint(record, metrics, root, recordSnapshot, points);
            case PRECISION_CHECK:
                return precision(record, metrics, recordSnapshot, points);
            case ACCURACY_CHECK:
                return accuracy(record, metrics, root, recordSnapshot, points);
            case CONVERSION_CHECK:
                return conversion(record, metrics, params);
            case AUDIT_SPAN_CHECK:
                return auditSpan(record, root, params);
            default:
                throw new IllegalArgumentException("质控类型 " + qcType + " 无对应 measurement 分型");
        }
    }

    // ===== 零点族（ZERO_CHECK / ZERO_CHECK_ONLY / MULTI_ZERO_CHECK / MULTI_ZERO_CHECK_ONLY）=====

    private static SdkMeasurement zeroCheck(QcmRecord record, Map<String, Object> metrics,
                                            String executionLogJson,
                                            List<SdkDeviceCoefficient> deviceCoefficients) {
        QcGas gas = QcmGasResolver.fromParameter(record.getParameter());
        return ZeroCheckMeasurement.builder()
                .standardConcentration(conc(gas, logFirst(metrics.get("stdValue"), record.getStandardValue())))
                .reading(readingSlot(gas,
                        logFirst(metrics.get("deviceValue"), record.getMonitoringData()),
                        logFirst(metrics.get("deviceValueMinute"), record.getDeviceValueMinute())))
                .zeroDrift(conc(gas, logFirst(metrics.get("resultValue"), record.getCalculatedValue())))
                .passLimit(concLimit(gas, logFirst(metrics.get("checkPassLimit"), record.getCheckPassLimit())))
                .calibLimit(concLimit(gas, logFirst(metrics.get("checkCalibLimit"), record.getCheckCalibLimit())))
                .verification(verificationOf(executionLogJson, metrics, gas))
                .verificationStability(verificationStabilityOf(executionLogJson, metrics, gas))
                .stability(stabilityOf(metrics.get("deviceStability"), gas))
                .coefficients(coefficients(deviceCoefficients, isCheckOnlyStored(record)))
                .build();
    }

    // ===== 跨度族（SPAN_CHECK / SPAN_CHECK_ONLY）=====

    /**
     * 配对零点组（漂移值/记录 id/来源/公式）取冻结列为唯一真相（五列编排器完成时成组快照，
     * 类注释「取数规则」的例外边界）；配对零点记录的判定结论经查询面装载零点记录行取得，
     * 记录已删/未配对/人工录入/查询面缺失如实 null。
     */
    private static SdkMeasurement spanCheck(QcmRecord record, Map<String, Object> metrics,
                                            String executionLogJson,
                                            List<SdkDeviceCoefficient> deviceCoefficients,
                                            Function<Long, QcmRecord> pairedRecordLookup) {
        QcGas gas = QcmGasResolver.fromParameter(record.getParameter());
        return SpanCheckMeasurement.builder()
                .standardConcentration(conc(gas, logFirst(metrics.get("stdValue"), record.getStandardValue())))
                .reading(readingSlot(gas,
                        logFirst(metrics.get("deviceValue"), record.getMonitoringData()),
                        logFirst(metrics.get("deviceValueMinute"), record.getDeviceValueMinute())))
                .pairedZeroDrift(conc(gas, record.getZeroResponsePpb()))
                .pairedZeroRecordId(record.getZeroRecordId())
                .pairedZeroPass(pairedZeroPass(record, pairedRecordLookup))
                .pairedZeroSource(record.getZeroResponseSource() == null
                        ? null : SdkZeroDriftSource.fromStored(record.getZeroResponseSource()))
                .spanDrift(percentFirst(QcMetric.SPAN_DRIFT_PERCENT, metrics.get("resultValue"),
                        record.getCalculatedValue()))
                .driftFormula(record.getDriftFormula() == null
                        ? null : SdkDriftFormula.fromStored(record.getDriftFormula()))
                .passLimit(percentLimit(QcMetric.SPAN_DRIFT_PERCENT,
                        logFirst(metrics.get("checkPassLimit"), record.getCheckPassLimit())))
                .calibLimit(percentLimit(QcMetric.SPAN_DRIFT_PERCENT,
                        logFirst(metrics.get("checkCalibLimit"), record.getCheckCalibLimit())))
                .verification(verificationOf(executionLogJson, metrics, gas))
                .verificationStability(verificationStabilityOf(executionLogJson, metrics, gas))
                .stability(stabilityOf(metrics.get("deviceStability"), gas))
                .coefficients(coefficients(deviceCoefficients, isCheckOnlyStored(record)))
                .build();
    }

    /** 只检查族判定（台账码面，与记录详情读出同一谓词面）：校准后系数展示推导的适用族。 */
    private static boolean isCheckOnlyStored(QcmRecord record) {
        QualityControlTypeEnum type = QualityControlTypeEnum.fromCode(record.getQualityControlType());
        return type != null && type.isCheckOnlyFamily();
    }

    /** 配对零点记录的判定结论：仅系统配对（PAIRED）且带查询面时装载零点记录行取其 pass 列。 */
    private static Boolean pairedZeroPass(QcmRecord record, Function<Long, QcmRecord> pairedRecordLookup) {
        if (pairedRecordLookup == null || record.getZeroRecordId() == null) {
            return null;
        }
        if (record.getZeroResponseSource() == null
                || !SdkZeroDriftSource.PAIRED.name().equals(record.getZeroResponseSource().trim())) {
            return null;
        }
        QcmRecord paired = pairedRecordLookup.apply(record.getZeroRecordId());
        return paired == null ? null : paired.getIsPass();
    }

    // ===== 多点检查（MULTI_CHECK）=====

    private static SdkMeasurement multiPoint(QcmRecord record, Map<String, Object> metrics,
                                             Map<String, Object> root, Map<String, Object> snapshot,
                                             List<QcmRecordPoint> points) {
        QcGas gas = QcmGasResolver.fromParameter(record.getParameter());
        List<BigDecimal> percents = percentList(snapshot);
        List<Map<String, Object>> timelines = phaseTimelines(root);
        List<?> logStdValues = listOf(metrics.get("stdValues"));
        List<?> logDeviceValues = listOf(metrics.get("deviceValues"));
        List<?> minutes = listOf(metrics.get("deviceValueMinutes"));
        List<?> stabilities = listOf(metrics.get("stabilities"));
        // 子表有行按现规则（日志优先、点表按位兜底）；子表空（存量无行）由日志序列按位构造，内容不丢
        int pointCount = points != null && !points.isEmpty() ? points.size()
                : Math.max(logStdValues.size(), logDeviceValues.size());
        List<MultiPointMeasurement.Point> pointList = new ArrayList<>();
        for (int i = 0; i < pointCount; i++) {
            QcmRecordPoint row = points != null && i < points.size() ? points.get(i) : null;
            Object stdRaw = logFirst(element(logStdValues, i), row == null ? null : row.getStdValue());
            Object readingRaw = logFirst(element(logDeviceValues, i), row == null ? null : row.getDeviceValue());
            pointList.add(MultiPointMeasurement.Point.builder()
                    .percent(percentQuantity(i < percents.size() ? percents.get(i) : null))
                    .standardConcentration(conc(gas, stdRaw))
                    .reading(timedConc(gas, readingRaw, element(minutes, i)))
                    .phaseStatus(pointPhaseStatus(timelines, i))
                    .stability(stabilityOf(element(stabilities, i), gas))
                    .build());
        }
        return MultiPointMeasurement.builder()
                .points(pointList)
                .slope(unitless(QcMetric.CURVE_SLOPE, logFirst(metrics.get("slope"), record.getSlope())))
                .intercept(intercept(logFirst(metrics.get("intercept"), record.getIntercept())))
                .correlation(unitless(QcMetric.CURVE_CORRELATION,
                        logFirst(metrics.get("correlation"), record.getCorrelation())))
                .build();
    }

    // ===== 精密度检查（PRECISION_CHECK）=====

    /**
     * 轮分组依据（实现期取证：composer 精密度每轮恰取 1 条标气读数，deviceValues/stabilities/
     * deviceValueMinutes 三表等长按轮对齐）：优先快照 durationOverrides.precisionRounds 的轮数；
     * 快照缺失（存量）回退 stabilities 长度；快照与轨迹皆缺、或轮数与读数条数不符（等长不变量
     * 被破坏）→ rounds=null（不猜轮数、不硬切错位切片）。
     *
     * <p>来源规则特例（与「日志优先、列兜底」规则同向但更绝对）：精密度统计量（mean/standardDeviation/
     * rsd）、通过限（checkRsd20Max）与逐轮标气浓度（deviceStdGas）在记录列上不存在——composer 判定键
     * 不产 resultValue/checkPassLimit（PrecisionResult/PrecisionCheckFlow 全文无此两键），
     * ResultSnapshotWriter 落列恒 null——execution_log 是唯一事实源，本方法直取 metrics。</p>
     *
     * <p>读数序列的列兜底面=qcm_record_point 点表 device_value 列（秒写侧冻结），分钟/轨迹仅在 log。</p>
     */
    private static SdkMeasurement precision(QcmRecord record, Map<String, Object> metrics,
                                            Map<String, Object> snapshot, List<QcmRecordPoint> points) {
        QcGas gas = QcmGasResolver.fromParameter(record.getParameter());
        List<?> logDeviceValues = listOf(metrics.get("deviceValues"));
        List<?> minutes = listOf(metrics.get("deviceValueMinutes"));
        List<?> pointDeviceValues = pointValues(points);
        Integer rounds = precisionRounds(snapshot, metrics);
        List<PrecisionMeasurement.Round> roundList = null;
        List<SdkTimedQuantity> flatReadings = null;
        if (rounds != null && pointCount(pointDeviceValues, logDeviceValues) == rounds) {
            List<?> stabilities = listOf(metrics.get("stabilities"));
            roundList = new ArrayList<>(rounds);
            for (int r = 0; r < rounds; r++) {
                Object reading = logFirst(element(logDeviceValues, r), element(pointDeviceValues, r));
                roundList.add(PrecisionMeasurement.Round.builder()
                        .gasKind(SdkGasKind.STANDARD_GAS)
                        .standardConcentration(conc(gas, metrics.get("deviceStdGas")))
                        .readings(Collections.singletonList(timedConc(gas, reading, element(minutes, r))))
                        .mean(conc(gas, reading))
                        .stability(stabilityOf(element(stabilities, r), gas))
                        .build());
            }
        } else {
            // 轮数不可定：全量逐次读数平铺兜底（内容不丢），与 rounds 互斥
            int total = pointCount(pointDeviceValues, logDeviceValues);
            flatReadings = new ArrayList<>(total);
            for (int r = 0; r < total; r++) {
                Object reading = logFirst(element(logDeviceValues, r), element(pointDeviceValues, r));
                flatReadings.add(timedConc(gas, reading, element(minutes, r)));
            }
        }
        return PrecisionMeasurement.builder()
                .rounds(roundList)
                .readings(flatReadings)
                .mean(conc(gas, metrics.get("mean")))
                .standardDeviation(conc(gas, metrics.get("standardDeviation")))
                .rsd(percent(QcMetric.RSD_PERCENT, metrics.get("precision")))
                .passLimit(percentLimit(QcMetric.RSD_PERCENT, metrics.get("checkRsd20Max")))
                .build();
    }

    /** 轮数对齐面：log 读数序列非空取其长度，否则点表读数列长度（点表=日志缺失时的兜底序列面）。 */
    private static int pointCount(List<?> pointDeviceValues, List<?> logDeviceValues) {
        return !logDeviceValues.isEmpty() ? logDeviceValues.size() : pointDeviceValues.size();
    }

    /** 快照轮数 → 轮数；缺键回退 stabilities 长度（轨迹与读数等长对齐是 composer 不变量）。 */
    private static Integer precisionRounds(Map<String, Object> snapshot, Map<String, Object> metrics) {
        Integer fromSnapshot = durationOverrideInt(snapshot, "precisionRounds");
        if (fromSnapshot != null && fromSnapshot > 0) {
            return fromSnapshot;
        }
        List<?> stabilities = listOf(metrics.get("stabilities"));
        return stabilities.isEmpty() ? null : Integer.valueOf(stabilities.size());
    }

    // ===== 准确度检查（ACCURACY_CHECK）=====

    private static SdkMeasurement accuracy(QcmRecord record, Map<String, Object> metrics,
                                           Map<String, Object> root, Map<String, Object> snapshot,
                                           List<QcmRecordPoint> points) {
        QcGas gas = QcmGasResolver.fromParameter(record.getParameter());
        List<BigDecimal> percents = percentList(snapshot);
        List<Map<String, Object>> timelines = phaseTimelines(root);
        List<?> logStdValues = listOf(metrics.get("stdValues"));
        List<?> logDeviceValues = listOf(metrics.get("deviceValues"));
        List<?> minutes = listOf(metrics.get("deviceValueMinutes"));
        List<?> stabilities = listOf(metrics.get("stabilities"));
        // 子表有行按现规则（日志优先、点表按位兜底）；子表空（存量无行）由日志序列按位构造，内容不丢
        int pointCount = points != null && !points.isEmpty() ? points.size()
                : Math.max(logStdValues.size(), logDeviceValues.size());
        List<AccuracyMeasurement.Point> pointList = new ArrayList<>();
        for (int i = 0; i < pointCount; i++) {
            QcmRecordPoint row = points != null && i < points.size() ? points.get(i) : null;
            Object stdRaw = logFirst(element(logStdValues, i), row == null ? null : row.getStdValue());
            Object readingRaw = logFirst(element(logDeviceValues, i), row == null ? null : row.getDeviceValue());
            pointList.add(AccuracyMeasurement.Point.builder()
                    .percent(percentQuantity(i < percents.size() ? percents.get(i) : null))
                    .standardConcentration(conc(gas, stdRaw))
                    .reading(timedConc(gas, readingRaw, element(minutes, i)))
                    // 该点误差=读数−标气（设计稿语义）；哨兵读数/标气缺失则误差 null
                    .error(errorOf(gas, numberOrNull(readingRaw), numberOrNull(stdRaw)))
                    .phaseStatus(pointPhaseStatus(timelines, i))
                    .stability(stabilityOf(element(stabilities, i), gas))
                    .build());
        }
        return AccuracyMeasurement.builder()
                .points(pointList)
                .relativeError(percent(QcMetric.ACCURACY_ERROR_PERCENT, metrics.get("relativeError")))
                .slope(unitless(QcMetric.CURVE_SLOPE, logFirst(metrics.get("slope"), record.getSlope())))
                .intercept(intercept(logFirst(metrics.get("intercept"), record.getIntercept())))
                .correlation(unitless(QcMetric.CURVE_CORRELATION,
                        logFirst(metrics.get("correlation"), record.getCorrelation())))
                .zeroPointIncluded(zeroPointIncluded(logStdValues, points))
                .build();
    }

    /** 零点参与构线 = 首点为 0 浓度点（零点即 0 浓度，composer 构线口径）；序列与点表皆缺如实 null。 */
    private static Boolean zeroPointIncluded(List<?> logStdValues, List<QcmRecordPoint> points) {
        Object firstStd = !logStdValues.isEmpty()
                ? logStdValues.get(0)
                : (points != null && !points.isEmpty() && points.get(0) != null
                        ? points.get(0).getStdValue() : null);
        if (isMissing(firstStd)) {
            return null;
        }
        return new BigDecimal(String.valueOf(firstStd)).compareTo(BigDecimal.ZERO) == 0;
    }

    /** 该点误差（读数−标气，浓度量经工厂修约）；任一侧缺失/非有限为 null。 */
    private static SdkQuantity errorOf(QcGas gas, Number reading, Number std) {
        if (reading == null || std == null) {
            return null;
        }
        return conc(gas, reading.doubleValue() - std.doubleValue());
    }

    /** 日志/点表原值 → Number（null/非数值/非有限为 null，哨兵不进工厂）。 */
    private static Number numberOrNull(Object raw) {
        return isMissing(raw) ? null : (Number) raw;
    }

    // ===== 转换率检查（CONVERSION_CHECK）=====

    private static SdkMeasurement conversion(QcmRecord record, Map<String, Object> metrics,
                                             Map<String, Object> params) {
        QcGas gas = QcmGasResolver.fromParameter(record.getParameter());
        return ConversionMeasurement.builder()
                .standardConcentration(conversionStandardConcentration(record, params, gas))
                .orig(phaseOf(metrics, "orig", gas))
                .rem(phaseOf(metrics, "rem", gas))
                // 效率遗留键兜底集中于此（与报告同源）：现行键 efficiency，存量 legacy 键 conversionEfficiency
                .efficiency(percent(QcMetric.CONVERSION_EFFICIENCY_PERCENT,
                        firstNonNullMetric(metrics, "efficiency", "conversionEfficiency")))
                .build();
    }

    /** 多键取首非缺失（遗留键兜底的唯一原语，装配层一处做、两面同源）。 */
    private static Object firstNonNullMetric(Map<String, Object> metrics, String preferred, String legacy) {
        Object preferredValue = metrics.get(preferred);
        return isMissing(preferredValue) ? metrics.get(legacy) : preferredValue;
    }

    /**
     * 转换率标气浓度：execution_log 无 stdValue 键（ConversionResult 不落），落库 standard_value
     * 列随之恒 null——取钢瓶档案冻结列 gasConcentration（原值原单位）按其单位换算；单位缺失/
     * 不可识别（存量缺键）如实 null。
     */
    private static SdkQuantity conversionStandardConcentration(QcmRecord record,
                                                               Map<String, Object> params, QcGas gas) {
        BigDecimal gasConc = record.getGasConcentration();
        if (gasConc != null) {
            AirVolumeUnit unit = plainUnitOf(record.getGasConcentrationUnit());
            if (unit != null) {
                return concFrom(gas, gasConc.doubleValue(), unit);
            }
            // 档案单位缺失/其它：回落任务参数 concentrationPpb（ppb 口径），再缺则 null
        }
        Object concParam = params.get("concentrationPpb");
        if (!isMissing(concParam)) {
            return concFrom(gas, ((Number) concParam).doubleValue(), AirVolumeUnit.PPB);
        }
        return null;
    }

    /** 单段（orig/rem）NO/NOx 双通道读数与均值：execution_log 四组键按前缀提取。 */
    private static ConversionMeasurement.Phase phaseOf(Map<String, Object> metrics, String prefix, QcGas gas) {
        List<?> noMinutes = listOf(metrics.get(prefix + "NoMinutes"));
        List<?> noxMinutes = listOf(metrics.get(prefix + "NoxMinutes"));
        List<?> noStabilities = listOf(metrics.get(prefix + "NoStabilities"));
        return ConversionMeasurement.Phase.builder()
                .noReadings(timedSeries(gas, metrics.get(prefix + "NoDatas"), noMinutes))
                .noxReadings(timedSeries(gas, metrics.get(prefix + "NoxDatas"), noxMinutes))
                .noAverage(conc(gas, metrics.get(prefix + "NoAvg")))
                .noxAverage(conc(gas, metrics.get(prefix + "NoxAvg")))
                // 段稳定度取末条轨迹（轨迹逐次读数对齐，段结论以最后取值为准）
                .stability(stabilityOf(lastOf(noStabilities), gas))
                .build();
    }

    /** 逐分钟读数序列：与分钟表按位对齐；哨兵位 value null、minute 照给、条目不丢。 */
    private static List<SdkTimedQuantity> timedSeries(QcGas gas, Object valuesRaw, List<?> minutes) {
        List<?> values = listOf(valuesRaw);
        if (values.isEmpty()) {
            return new ArrayList<>();
        }
        List<SdkTimedQuantity> out = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            out.add(timedConc(gas, values.get(i), element(minutes, i)));
        }
        return out;
    }

    // ===== 人工核查（AUDIT_SPAN_CHECK）=====

    /**
     * 人工核查数据面：composer 核查链=execution_log（result 列表全条目 checkData/checkTime、
     * 任务参数 genGasConc/concentrationPpb）；REST 人工录入行（{@code QcmRecordController.add/edit}
     * 直写列、无 execution_log）走记录列兜底。旧扁平字段面取列不变（原值冻结），本面日志优先
     * 与全装配同一规则。composer 核查链不产漂移/判定限判定事实（AuditCheckResult 仅 deviceValues/
     * stabilities、AuditCheckFlow 无判定限逻辑）——spanDrift 取 calculatedValue 列（人工录入填写时
     * 有值，% 修约，与报告域该字段同一口径）、zeroDrift 取 zeroResponsePpb 列，两源皆无恒 null。
     */
    private static SdkMeasurement auditSpan(QcmRecord record, Map<String, Object> root,
                                            Map<String, Object> params) {
        QcGas gas = QcmGasResolver.fromParameter(record.getParameter());
        List<AuditSpanMeasurement.Check> checks = auditChecks(root, record, gas);
        return AuditSpanMeasurement.builder()
                .zeroDrift(conc(gas, record.getZeroResponsePpb()))
                .settingConcentration(auditSettingConcentration(params, gas))
                .standardConcentration(conc(gas, logFirst(params.get("concentrationPpb"),
                        record.getStandardValue())))
                .spanDrift(percent(QcMetric.SPAN_DRIFT_PERCENT, record.getCalculatedValue()))
                .passLimit(percentLimit(QcMetric.SPAN_DRIFT_PERCENT, record.getCheckPassLimit()))
                .checks(checks)
                .build();
    }

    /**
     * 逐次核查项全量：log result 列表全条目（checkData 哨兵保条、checkTime=UTC 墙钟串）；
     * log 无核查列表（REST 录入行）时列兜底为单条目（时刻未知 null）；两源皆无 null。
     */
    private static List<AuditSpanMeasurement.Check> auditChecks(Map<String, Object> root, QcmRecord record,
                                                                QcGas gas) {
        List<?> resultList = listOf(root.get("result"));
        if (!resultList.isEmpty()) {
            List<AuditSpanMeasurement.Check> checks = new ArrayList<>(resultList.size());
            for (Object item : resultList) {
                if (!(item instanceof Map)) {
                    throw new IllegalArgumentException("人工核查 result 项应为对象: " + item);
                }
                Map<?, ?> row = (Map<?, ?>) item;
                checks.add(AuditSpanMeasurement.Check.builder()
                        // 时刻并槽：checkTime（UTC 墙钟串）落 reading.minute，同一事实只有读数一个槽
                        .reading(timedConc(gas, row.get("checkData"), parseAuditCheckTime(row.get("checkTime"))))
                        .build());
            }
            return checks;
        }
        if (record.getMonitoringData() != null) {
            // REST 直写列的人工录入行：单条目，录入无时刻如实 null
            List<AuditSpanMeasurement.Check> checks = new ArrayList<>(1);
            checks.add(AuditSpanMeasurement.Check.builder()
                    .reading(timedConc(gas, record.getMonitoringData(), record.getDeviceValueMinute()))
                    .build());
            return checks;
        }
        return null;
    }

    /** 任务设定浓度（genGasConc，ppm 设定值经工厂按气种换算修约，与报告设定值格同一输入口径）。 */
    private static SdkQuantity auditSettingConcentration(Map<String, Object> params, QcGas gas) {
        Object genGasConc = params.get("genGasConc");
        return genGasConc instanceof Number
                ? concFrom(gas, ((Number) genGasConc).doubleValue(), AirVolumeUnit.PPM) : null;
    }

    /**
     * 核查时刻串 → Instant：composer 落 UTC 墙钟 {@code yyyy-MM-dd HH:mm:ss}（AuditCheckFlow 语义，
     * 消费方换算站点业务时区以该说明为唯一依据）；缺键如实 null；非法串=数据破坏，IAE 带原值不猜。
     */
    private static Instant parseAuditCheckTime(Object checkTime) {
        if (checkTime == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(String.valueOf(checkTime).trim(), AUDIT_CHECK_TIME_FORMAT)
                    .toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("人工核查时刻非合法 UTC 墙钟串: " + checkTime, e);
        }
    }

    // ===== 复测 / 稳定度 / 系数 =====

    /**
     * 校准后复测（execution_log verificationValue+verificationMinute，composer 落指标体，不在列）。
     * 适用门（与报告复测列同一门）：仅本记录「自动校准」相位实际执行并完成才出值——
     * 复测值只在校准语义下可读，未校准/按需跳过/存量记录为 null（不适用，不是没有读数）。
     */
    private static SdkTimedQuantity verificationOf(String executionLogJson, Map<String, Object> metrics,
                                                   QcGas gas) {
        if (!QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(executionLogJson)) {
            return null;
        }
        Object value = metrics.get("verificationValue");
        if (isMissing(value) && metrics.get("verificationMinute") == null) {
            return null;
        }
        return timedConc(gas, value, metrics.get("verificationMinute"));
    }

    /**
     * 复测读数的稳定度轨迹（日志 verificationStability 键）：与复测值同一适用门——校准相位未完成
     * （无复测）为 null，轨迹键缺失（存量/未产生评估）同为 null。
     */
    private static SdkStability verificationStabilityOf(String executionLogJson, Map<String, Object> metrics,
                                                        QcGas gas) {
        if (!QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(executionLogJson)) {
            return null;
        }
        return stabilityOf(metrics.get("verificationStability"), gas);
    }

    /**
     * 稳定度轨迹（StabilityTraceLog 落库词汇）→ {@link SdkStability}：末次评估承载波动 P/
     * 取值分钟/评估窗口（窗口第 i 值分钟 = atMinute−(n−1−i) 分钟，与读出展示推导同口径）；
     * 轨迹键缺失（存量/未产生评估）为 null；轨迹有结局但无逐次评估 → NOT_EVALUABLE（无可评估窗口）。
     */
    private static SdkStability stabilityOf(Object traceRaw, QcGas gas) {
        if (!(traceRaw instanceof Map)) {
            return null;
        }
        Map<?, ?> trace = (Map<?, ?>) traceRaw;
        Object outcome = trace.get("outcome");
        if (outcome == null) {
            throw new IllegalArgumentException("稳定度轨迹缺 outcome 键: " + trace.keySet());
        }
        // 结局折叠（词汇先验在折叠入口：原词外 IAE 带原值，不因「无评估窗口」吞掉漂移）
        List<?> evaluations = listOf(trace.get("evaluations"));
        SdkStabilityOutcome traceOutcome = SdkStabilityOutcome.fromTrace(
                String.valueOf(outcome), !evaluations.isEmpty());
        SdkQuantity fluctuation = null;
        Instant samplingMinute = null;
        List<SdkTimedQuantity> window = new ArrayList<>();
        if (!evaluations.isEmpty()) {
            Object last = evaluations.get(evaluations.size() - 1);
            if (!(last instanceof Map)) {
                throw new IllegalArgumentException("稳定度评估项应为对象: " + last);
            }
            Map<?, ?> evaluation = (Map<?, ?>) last;
            fluctuation = conc(gas, evaluation.get("p"));
            Object atMinute = evaluation.get("atMinute");
            samplingMinute = atMinute == null ? null : parseMinute(atMinute);
            List<?> windowValues = listOf(evaluation.get("windowValues"));
            for (int i = 0; i < windowValues.size(); i++) {
                Instant minute = samplingMinute != null
                        ? samplingMinute.minusSeconds((windowValues.size() - 1L - i) * 60L) : null;
                window.add(timedConc(gas, windowValues.get(i), minute));
            }
        }
        Object elapsedSeconds = trace.get("elapsedSeconds");
        return SdkStability.builder()
                .outcome(traceOutcome)
                .fluctuation(fluctuation)
                .elapsed(elapsedSeconds instanceof Number
                        ? Duration.ofSeconds(((Number) elapsedSeconds).longValue()) : null)
                .samplingMinute(samplingMinute)
                .window(window)
                .build();
    }

    /**
     * 系数快照 → 量面：斜率 unitless 2 位；截距按通道气种原生单位只修约——CO 通道
     * {@code of(CURVE_INTERCEPT, v, PPM)}（3 位、单位 ppm），其余 {@code of(CURVE_INTERCEPT, v, PPB)}
     * （3 位、ppb）。依据：composer 系数快照直读分析仪属性原值（AbstractCalibrationFlow
     * readDeviceCoefficients → AttrIdDevice.{CO,SO2,O3,NO,NOX}.SLOPE/INTERCEPT，Float 无单位元数据），
     * CO 分析仪原生口径为 ppm（composer 采集层 ×1000 归一 ppb 落库的镜像：ppbToReportNumber 对 CO
     * ÷1000 回 ppm 同一事实），故 CO 通道截距原生 ppm。注意与曲线拟合的 intercept 列不是一回事：
     * 拟合截距由 ppb 示值拟合（同落库口径，恒 ppb 只修约）。
     * modified 按<strong>原值</strong>判定（快照浮点逐对比较，防修约后假相等）：校准后未回填
     * （未触发校准语义）或前后逐对相等 → false，不伪造「已修改」；前值缺失而后值可读视为不可证等 → true。
     * unreadableReason 经结构化原因枚举（词汇 missing/unsupported/unreadable，词汇外 IAE）。
     */
    private static List<SdkCoefficient> coefficients(List<SdkDeviceCoefficient> raw, boolean checkOnly) {
        if (raw == null) {
            return null;
        }
        List<SdkCoefficient> out = new ArrayList<>(raw.size());
        for (SdkDeviceCoefficient c : raw) {
            QcGas channelGas = QcmGasResolver.fromCoefficientChannel(c.getChannel());
            AirVolumeUnit interceptUnit = channelGas == QcGas.CO ? AirVolumeUnit.PPM : AirVolumeUnit.PPB;
            SdkCurveCoefficient before = SdkCurveCoefficient.builder()
                    .slope(unitless(QcMetric.CURVE_SLOPE, c.getSlopeBefore()))
                    .intercept(intercept(c.getInterceptBefore(), interceptUnit))
                    .build();
            SdkCurveCoefficient after = SdkCurveCoefficient.builder()
                    .slope(unitless(QcMetric.CURVE_SLOPE, c.getSlopeAfter()))
                    .intercept(intercept(c.getInterceptAfter(), interceptUnit))
                    .build();
            // 只检查族（码 8/9）契约不下发自动校准：校准后系数快照 null 属「未发生校准、系数未动」
            // 而非不可读——展示推导（5.2.0 已发布行为，记录详情读出与 measurement 同一规则面）：
            // after 逐键取校准前值（斜率/截距各判各的，校准前也缺维持 null）。modified 不覆写：
            // 推导只发生在快照校准后缺失时，按原值判定天然为 false；异常数据（只检查记录
            // 校准后有值且≠前值）经原值比较如实报「已修改」，不伪造「（未修改）」
            if (checkOnly) {
                after = SdkCurveCoefficient.builder()
                        .slope(after.getSlope() != null ? after.getSlope() : before.getSlope())
                        .intercept(after.getIntercept() != null ? after.getIntercept() : before.getIntercept())
                        .build();
            }
            boolean modified = isModifiedByRawValue(c);
            out.add(SdkCoefficient.builder()
                    .channel(SdkGasChannel.fromStored(c.getChannel()))
                    .before(before)
                    .after(after)
                    .modified(modified)
                    .unreadableReason(SdkUnreadableReason.fromStored(c.getReason()))
                    .build());
        }
        return out;
    }

    /**
     * modified 的原值判定（快照浮点，不经修约）：校准后侧未齐 → false（未回填=未触发校准语义）；
     * 前后斜率与截距逐对 Float 同值 → false；前值缺失（不可证等）→ true。
     */
    private static boolean isModifiedByRawValue(SdkDeviceCoefficient c) {
        if (c.getSlopeAfter() == null || c.getInterceptAfter() == null) {
            return false;
        }
        if (c.getSlopeBefore() == null || c.getInterceptBefore() == null) {
            return true;
        }
        return Float.compare(c.getSlopeBefore(), c.getSlopeAfter()) != 0
                || Float.compare(c.getInterceptBefore(), c.getInterceptAfter()) != 0;
    }

    // ===== 头部结构化量（SdkExecutionResult 工况层，装配唯一入口的出层面）=====

    /**
     * 标气钢瓶快照量：受理定格成对列 gas_concentration + gas_concentration_unit（原值原单位，
     * 不换算——换算修约面在 measurement 各分型 standardConcentration）；值与单位齐才成量，
     * 单位体系串仅识别 ppm/ppb，其它存量单位串 unit 为 null、unitName 保留原文（存量缺键语义，
     * 不造单位体系串）；O₃ 无钢瓶/未录入整量 null。
     */
    public static SdkStandardGas standardGasOf(QcmRecord record) {
        if (record == null || (record.getGasSource() == null && record.getGasNo() == null
                && record.getGasConcentration() == null)) {
            return null;
        }
        return SdkStandardGas.builder()
                .source(record.getGasSource())
                .no(record.getGasNo())
                .concentration(plainConcQuantity(record.getGasConcentration(),
                        record.getGasConcentrationUnit()))
                .build();
    }

    /**
     * 满量程量：完成时冻结列统一 ppb 落列（ResultSnapshotWriter.fullScaleDecimalFor），
     * 结构化量附 ppb 单位成量；无冻结如实 null。
     */
    public static SdkQuantity fullScaleQuantityOf(QcmRecord record) {
        if (record == null || record.getFullScale() == null) {
            return null;
        }
        return SdkQuantity.builder()
                .value(record.getFullScale())
                .unit(AirVolumeUnit.PPB.getFullUnitString())
                .unitName(AirVolumeUnit.PPB.getName())
                // 值未修约：位数如实标落库原值自身标度
                .decimals(record.getFullScale().scale())
                .build();
    }

    /**
     * 失败/异常叙述细节（头字段出层面，读侧唯一入口与 SDK 同源）：只有判定不合格（isPass=FALSE）
     * 或异常（isException=TRUE）的记录才给三件；isPass 非 FALSE 且 isException 非 TRUE（成功、
     * 运行中两键未落、判定未落）一律 null——不产三样全 null 的非空 detail。statusMap 整体缺失
     * （运行中纯文本/存量/人工录入行）同 null；缺失设备键未产为 null，不给空列表冒充「有清单」。
     */
    public static SdkFailureDetail failureDetailOf(QcmRecord record) {
        return failureDetailOfExecutionLog(record == null ? null : record.getExecutionLog());
    }

    /** 状态图解析核（SDK 头装配与报告失败备注共用一份）：入参为执行日志原串。 */
    private static SdkFailureDetail failureDetailOfExecutionLog(String executionLogJson) {
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(executionLogJson);
        Object statusRaw = root.get("statusMap");
        if (!(statusRaw instanceof Map)) {
            return null;
        }
        Map<?, ?> status = (Map<?, ?>) statusRaw;
        boolean judgedFail = Boolean.FALSE.equals(status.get("isPass"));
        boolean exceptional = Boolean.TRUE.equals(status.get("isException"));
        if (!judgedFail && !exceptional) {
            return null;
        }
        List<String> missingDevices = null;
        Object raw = status.get("missingDevices");
        if (raw instanceof List) {
            missingDevices = new ArrayList<>();
            for (Object item : (List<?>) raw) {
                missingDevices.add(String.valueOf(item));
            }
        }
        return SdkFailureDetail.builder()
                .errorMessage(stringOrNull(status.get("errorMessage")))
                .resultMessage(stringOrNull(status.get("resultMessage")))
                .missingDevices(missingDevices)
                .build();
    }

    /** 空白消息如实 null（不落空串冒充「有消息」）。 */
    private static String stringOrNull(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * 不换算读出量（落库原值 + 冻结单位串成量，不经工厂换算——等价物语义）：
     * 值与单位齐才成量；decimals=不换算读出的统一展示位数口径（值本身为落库原值未修约，
     * 与报告域 ReportValue.concentration 同一先例）；单位体系串仅识别 ppm/ppb。
     */
    private static SdkQuantity plainConcQuantity(BigDecimal value, String unitKey) {
        if (value == null || unitKey == null || unitKey.trim().isEmpty()) {
            return null;
        }
        String trimmed = unitKey.trim();
        AirVolumeUnit unit = plainUnitOf(trimmed);
        return SdkQuantity.builder()
                .value(value)
                .unit(unit == null ? null : unit.getFullUnitString())
                .unitName(trimmed)
                // 值未修约：位数如实标落库原值自身标度，不谎报统一展示位数
                .decimals(value.scale())
                .build();
    }

    /** 冻结单位串 → 不换算读出的单位（ppm/ppb 闭集）；其它存量单位串 null（unit 体系串不造，unitName 保留原文）。 */
    private static AirVolumeUnit plainUnitOf(String unitKey) {
        if (unitKey == null) {
            return null;
        }
        if ("ppm".equalsIgnoreCase(unitKey.trim())) {
            return AirVolumeUnit.PPM;
        }
        if ("ppb".equalsIgnoreCase(unitKey.trim())) {
            return AirVolumeUnit.PPB;
        }
        return null;
    }

    // ===== 量构造原语（全部经工厂，值拷贝成 SdkQuantity）=====

    /**
     * 执行日志优先取数（读侧唯一入口定案：log 是 flow 的权威产物且带时间/明细；log 缺失=人工录入/
     * legacy 存量才回落记录列；多点/准确度的子表（点表）按位排在日志之后）。
     * 判据=键缺失（null）：落库 log 已由 jsonSafeMetricTree 净化（NaN/Infinity 写入前即 null），
     * 字符串值（分钟/公式）与数值哨兵都按 null 判缺失，不做数值形态判断。
     */
    private static Object logFirst(Object logValue, Object columnFallback) {
        return logValue == null ? columnFallback : logValue;
    }

    /** 日志优先百分比量（同 logFirst 判据：log 键 null 才回落列）。 */
    private static SdkQuantity percentFirst(QcMetric metric, Object logValue, Object columnFallback) {
        return percent(metric, logValue == null ? columnFallback : logValue);
    }

    /** 浓度量（ppb 落库输入 → 工厂按气种换算修约）；null/非有限 → null（哨兵不进工厂）。 */
    private static SdkQuantity conc(QcGas gas, Object value) {
        if (isMissing(value)) {
            return null;
        }
        return concFrom(gas, ((Number) value).doubleValue(), AirVolumeUnit.PPB);
    }

    /** 指定输入单位的浓度量（钢瓶档案原单位/任务参数面用）。 */
    static SdkQuantity concFrom(QcGas gas, double value, AirVolumeUnit sourceUnit) {
        QcQuantity q = QcQuantity.of(gas, value, sourceUnit);
        return toSdkQuantity(q);
    }

    /** 百分比指标量；null/非有限 → null。 */
    private static SdkQuantity percent(QcMetric metric, Object value) {
        if (isMissing(value)) {
            return null;
        }
        return toSdkQuantity(QcQuantity.of(metric, ((Number) value).doubleValue(), RatioUnit.PERCENT));
    }

    /** 无量纲指标量（斜率/相关系数）；null/非有限 → null。 */
    private static SdkQuantity unitless(QcMetric metric, Object value) {
        if (isMissing(value)) {
            return null;
        }
        return toSdkQuantity(QcQuantity.of(metric, ((Number) value).doubleValue(), UNITLESS));
    }

    /** 拟合截距（ppb 示值拟合的落库口径，浓度类只修约恒 ppb）；null/非有限 → null。 */
    private static SdkQuantity intercept(Object value) {
        return intercept(value, AirVolumeUnit.PPB);
    }

    /** 截距量：浓度类只修约（目标=输入单位），曲线拟合恒 ppb、设备系数按通道原生单位。 */
    private static SdkQuantity intercept(Object value, AirVolumeUnit unit) {
        if (isMissing(value)) {
            return null;
        }
        return toSdkQuantity(QcQuantity.of(QcMetric.CURVE_INTERCEPT,
                ((Number) value).doubleValue(), unit));
    }

    /** 浓度对称判定限（composer classify(|drift|, passLimit, calibLimit) 对称区间语义，形状 SYMMETRIC）。 */
    private static SdkLimit concLimit(QcGas gas, Object limit) {
        if (isMissing(limit)) {
            return null;
        }
        return SdkLimit.builder()
                .value(conc(gas, limit))
                .kind(SdkLimitKind.SYMMETRIC)
                .build();
    }

    /** 百分比判定限（跨度漂移/RSD 相对限，落库单标量=上界，形状 UPPER_ONLY）。 */
    private static SdkLimit percentLimit(QcMetric metric, Object limit) {
        if (isMissing(limit)) {
            return null;
        }
        return SdkLimit.builder()
                .value(percent(metric, limit))
                .kind(SdkLimitKind.UPPER_ONLY)
                .build();
    }

    /**
     * 计划设定的梯度点量：快照 0~1 小数口径 ×100 成百分比量。参数回显不经指标修约
     * （QcMetric 无「梯度点」键，按指标位修约属伪造规则）——BigDecimal 精确乘、decimals=
     * 去尾零后实际位数（值未修约的如实呈现）。
     */
    static SdkQuantity percentQuantity(BigDecimal fraction) {
        if (fraction == null) {
            return null;
        }
        BigDecimal stripped = fraction.multiply(BigDecimal.valueOf(100L)).stripTrailingZeros();
        if (stripped.scale() < 0) {
            stripped = stripped.setScale(0);
        }
        return SdkQuantity.builder()
                .value(stripped)
                .unit(RatioUnit.PERCENT.getFullUnitString())
                .unitName(RatioUnit.PERCENT.getName())
                .decimals(Math.max(0, stripped.scale()))
                .build();
    }

    /** 带分钟浓度读数：哨兵位 value null（单位照给）、minute 照给、条目不丢（序列等长是对齐前提）。 */
    private static SdkTimedQuantity timedConc(QcGas gas, Object value, Object minute) {
        SdkQuantity quantity = isMissing(value) ? nullValueConc(gas) : concFrom(gas,
                ((Number) value).doubleValue(), AirVolumeUnit.PPB);
        return SdkTimedQuantity.builder()
                .minute(minuteOrNull(minute))
                .value(quantity)
                .build();
    }

    /**
     * 单读数槽位（零点/跨度判定读数）：值与分钟皆缺（存量缺键）→ 整槽 null——单读数位无序列
     * 对齐需求，空槽不冒充「有一条无值读数」；任一存在 → 哨兵契约形态（value null 时 minute 照给）。
     */
    private static SdkTimedQuantity readingSlot(QcGas gas, Object value, Object minute) {
        if (isMissing(value) && minute == null) {
            return null;
        }
        return timedConc(gas, value, minute);
    }

    /** 哨兵槽位量：值 null、单位三元直取 composer 统一配置源的气种规则（不造量、不旁路真相源）。 */
    private static SdkQuantity nullValueConc(QcGas gas) {
        QcNumericRules rules = QcNumericRules.rules();
        UnitInfo unit = rules.concentrationUnit(gas);
        return SdkQuantity.builder()
                .value(null)
                .unit(unit.getFullUnitString())
                .unitName(unit.getName())
                .decimals(rules.concentrationDecimals(gas))
                .build();
    }

    static SdkQuantity toSdkQuantity(QcQuantity q) {
        return SdkQuantity.builder()
                .value(q.getValue())
                .unit(q.getUnit())
                .unitName(q.getUnitName())
                .decimals(q.getDecimals())
                .build();
    }

    // ===== 结构化提取原语 =====

    /** 缺失判定：null / 非数值 / NaN±∞（jsonSafeMetricTree 已净化，此处兜住直接传入的哨兵）。 */
    private static boolean isMissing(Object value) {
        if (!(value instanceof Number)) {
            return true;
        }
        double v = ((Number) value).doubleValue();
        return !Double.isFinite(v);
    }

    private static Instant minuteOrNull(Object minute) {
        return minute == null ? null : parseMinute(minute);
    }

    /** 分钟值（ISO-8601 时刻串/Instant）→ Instant；非法串=数据破坏，IAE 带原值不猜。 */
    private static Instant parseMinute(Object minute) {
        if (minute instanceof Instant) {
            return (Instant) minute;
        }
        try {
            return Instant.parse(String.valueOf(minute).trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("分钟值非合法 ISO-8601 时刻: " + minute, e);
        }
    }

    private static Map<String, Object> paramsOf(Map<String, Object> root) {
        Object params = root.get("params");
        @SuppressWarnings("unchecked")
        Map<String, Object> cast = params instanceof Map ? (Map<String, Object>) params : Collections.emptyMap();
        return cast;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> phaseTimelines(Map<String, Object> root) {
        Object raw = root.get(QualityControlExecutionLogHelper.QC_PHASE_TIMELINES_KEY);
        if (!(raw instanceof List)) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : (List<?>) raw) {
            if (item instanceof Map) {
                out.add((Map<String, Object>) item);
            }
        }
        return out;
    }

    /** 第 i 个构线点的相位状态：qcPhaseTimelines 中 phaseCode=point_i 的 phaseStatus
     *  （派生自头 phaseTimelines，锁测试保证一致；缺位 null，词汇外 IAE）。 */
    private static SdkPhaseStatus pointPhaseStatus(List<Map<String, Object>> timelines, int index) {
        String code = "point_" + index;
        for (Map<String, Object> row : timelines) {
            if (code.equalsIgnoreCase(String.valueOf(row.get("phaseCode")))) {
                Object status = row.get("phaseStatus");
                return status == null ? null : SdkPhaseStatus.fromStored(String.valueOf(status));
            }
        }
        return null;
    }

    /** 快照 pointPercents（0~1 小数口径序列）→ BigDecimal 列表；缺键（存量计划路径）空表。 */
    private static List<BigDecimal> percentList(Map<String, Object> snapshot) {
        Object raw = snapshot.get("pointPercents");
        if (!(raw instanceof List)) {
            return Collections.emptyList();
        }
        List<BigDecimal> out = new ArrayList<>();
        for (Object item : (List<?>) raw) {
            if (item instanceof Number) {
                out.add(new BigDecimal(String.valueOf(item)));
            } else {
                throw new IllegalArgumentException("快照 pointPercents 含非数值元素: " + item);
            }
        }
        return out;
    }

    /** 快照 durationOverrides 的整数参数（如 precisionRounds）；缺键/非数值为 null。 */
    private static Integer durationOverrideInt(Map<String, Object> snapshot, String key) {
        Object overrides = snapshot.get("durationOverrides");
        if (!(overrides instanceof Map)) {
            return null;
        }
        Object value = ((Map<?, ?>) overrides).get(key);
        return value instanceof Number ? Integer.valueOf(((Number) value).intValue()) : null;
    }

    /** 点表读数列（seq 序）；点表缺失（存量无子表）空表。 */
    private static List<?> pointValues(List<QcmRecordPoint> points) {
        if (points == null) {
            return Collections.emptyList();
        }
        List<Object> out = new ArrayList<>(points.size());
        for (QcmRecordPoint row : points) {
            out.add(row == null ? null : row.getDeviceValue());
        }
        return out;
    }

    private static List<?> listOf(Object raw) {
        return raw instanceof List ? (List<?>) raw : Collections.emptyList();
    }

    /** 第 i 位元素（越界/源表缺失为 null——哨兵轮/存量缺键语义）。 */
    private static Object element(List<?> list, int index) {
        return index < list.size() ? list.get(index) : null;
    }

    /** 末位元素（空表为 null——轨迹逐次对齐时「段/末次评估」语义取收尾位）。 */
    private static Object lastOf(List<?> list) {
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }
}
