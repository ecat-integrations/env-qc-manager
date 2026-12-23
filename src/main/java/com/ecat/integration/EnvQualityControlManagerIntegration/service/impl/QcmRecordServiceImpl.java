package com.ecat.integration.EnvQualityControlManagerIntegration.service.impl;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.DeviceCoefficientDisplaySupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmRecordService;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.QcmExecutionOrchestrator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.StopOutcome;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;

import static com.ruoyi.common.utils.SecurityUtils.getUsername;

/**
 * 质控记录Service业务层处理（qcm_record 换代：实体/Mapper 换新，方法名与语义沿用旧契约）
 *
 * @author caohongbo
 * @date 2025-05-26
 */
@Service
public class QcmRecordServiceImpl implements IQcmRecordService
{
    /** 读出塑形的坏数据告警（static 塑形方法引用，随类不随实例）。 */
    private static final Logger log = LoggerFactory.getLogger(QcmRecordServiceImpl.class);

    @Autowired
    private QcmRecordMapper qcmRecordMapper;

    /**
     * 停止决策核心在编排器（设计 §8 上移，REST 与 SDK 共用）。本服务与编排器互相依赖：
     * 编排器构造注入本服务做回调落库，本服务又引用编排器——构造器边使环无法靠单侧字段注入解开
     * （编排器先被创建时，其构造参数解析先于自身实例化，本服务拿不到编排器早期引用，
     * 容器抛 BeanCurrentlyInCreationException）。@Lazy 注入代理，首次调用才解析目标，
     * 与两个 bean 的创建顺序无关，环稳定解开。
     */
    @Autowired
    @Lazy
    private QcmExecutionOrchestrator orchestrator;

    public QcmRecordServiceImpl() {
    }

    /** Spring 用法走字段注入 + 默认构造；本构造仅供单测直接装配 mock。 */
    public QcmRecordServiceImpl(QcmRecordMapper qcmRecordMapper, QcmExecutionOrchestrator orchestrator) {
        this.qcmRecordMapper = qcmRecordMapper;
        this.orchestrator = orchestrator;
    }

    /**
     * 查询质控记录
     *
     * @param id 质控记录主键
     * @return 质控记录
     */
    @Override
    public QcmRecord selectQcmRecordById(Long id)
    {
        return qcmRecordMapper.selectById(id);
    }

    /**
     * 记录详情读出（详情弹窗族专用）：同源取数 + 读出展示塑形。SDK（QualityControlSdkImpl）与
     * 报告生成链共用 {@link #selectQcmRecordById} 的原值，塑形若落原值方法会外溢到外部契约；
     * 单列本方法把「给人看的详情面」与「判定证据面」分开。
     */
    @Override
    public QcmRecord selectQcmRecordDetailById(Long id)
    {
        return roundResultMetricsForDisplay(qcmRecordMapper.selectById(id));
    }

    /**
     * 查询质控记录列表
     *
     * @param qcmRecord 质控记录
     * @return 质控记录（execution_log 已按详情展示口径塑形；导出 VO 不含该大字段，落库原串不动）
     */
    @Override
    public List<QcmRecord> selectQcmRecordList(QcmRecord qcmRecord)
    {
        List<QcmRecord> records = qcmRecordMapper.selectList(qcmRecord);
        for (QcmRecord record : records) {
            roundResultMetricsForDisplay(record);
        }
        return records;
    }

    /**
     * 查询质控记录列表
     * @param  beginStartTime Instant
     * @param  endStartTime Instant
     * @param qualityControlType String
     * @param executionStatus Integer
     * @return 质控记录
     */
    @Override
    public List<QcmRecord> selectQcmRecordByTypeTime(Instant beginStartTime, Instant endStartTime, String qualityControlType, Integer executionStatus)
    {
        return qcmRecordMapper.selectByTypeTime(beginStartTime, endStartTime, qualityControlType, executionStatus);
    }

    /**
     * 新增质控记录
     *
     * @param qcmRecord 质控记录
     * @return 结果
     */
    @Override
    public int insertQcmRecord(QcmRecord qcmRecord)
    {
        qcmRecord.setCreateTime(Instant.now());
        return qcmRecordMapper.insert(qcmRecord);
    }

    /**
     * 批量新增质控记录（G-BUG-10）：N 行同 batch_id 单语句写入=单事务原子，id 回填入参。
     */
    @Override
    @Transactional
    public int insertQcmRecordBatch(List<QcmRecord> records)
    {
        if (records == null || records.isEmpty()) {
            throw new IllegalArgumentException("insertQcmRecordBatch requires at least one record");
        }
        Instant now = Instant.now();
        for (QcmRecord record : records) {
            record.setCreateTime(now);
        }
        int inserted = qcmRecordMapper.insertBatch(records);
        if (inserted != records.size()) {
            throw new IllegalStateException("批量写入质控记录不完整: 期望 " + records.size() + " 行，实际 " + inserted + " 行");
        }
        return inserted;
    }

    /**
     * 修改质控记录
     *
     * @param qcmRecord 质控记录
     * @return 结果
     */
    @Override
    public int updateQcmRecord(QcmRecord qcmRecord)
    {
        qcmRecord.setUpdateTime(Instant.now());
        return qcmRecordMapper.update(qcmRecord);
    }
     /**
     * 中止质控记录（FR-02-19/20/21）薄壳：批次定位、flow.stop、守卫 SQL 幂等、无执行器收敛等
     * 停止决策全部在 {@link QcmExecutionOrchestrator#stopExecution}（设计 §8 上移，REST 与 SDK 共用），
     * 本层只补 REST 侧来源（登录账号）并把统一结果翻成既有 Map 形态（code=200 受理 / 400 拒绝）。
     *
     * @param id 质控记录主键
     * @return 结果（code=200 已受理中止；code=400 记录不存在或批次已结算无需中止）
     */
    @Override
    public Map<String, Object> stopQcmRecord(Long id)
    {
        StopOutcome outcome = orchestrator.stopExecution(id, null, null, false, getUsername());
        Map<String, Object> result = new HashMap<>();
        result.put("code", outcome.getStatus() == StopOutcome.Status.INITIATED ? 200 : 400);
        result.put("msg", outcome.getMessage());
        return result;
    }

    /**
     * 批量删除质控记录
     *
     * @param ids 需要删除的质控记录主键
     * @return 结果
     */
    @Override
    public int deleteQcmRecordByIds(Long[] ids)
    {
        return qcmRecordMapper.deleteByIds(ids);
    }

    /**
     * 删除质控记录信息
     *
     * @param id 质控记录主键
     * @return 结果
     */
    @Override
    public int deleteQcmRecordById(Long id)
    {
        return qcmRecordMapper.deleteById(id);
    }

    @Override
    public int updateRecordsExecutionStatus(int newExecutionStatus, String resultEvaluation, Instant beginStartTime, Instant endStartTime) {
        return qcmRecordMapper.updateRecordsExecutionStatus(newExecutionStatus, resultEvaluation, beginStartTime, endStartTime);
    }

    @Override
    public Instant resolveTerminalEndTime(Long recordId) {
        Instant now = Instant.now();
        if (recordId == null) {
            return now;
        }
        QcmRecord db = qcmRecordMapper.selectById(recordId);
        if (db != null && db.getUpdateTime() != null) {
            Instant u = db.getUpdateTime();
            if (!now.isAfter(u)) {
                return u.plusSeconds(1L);
            }
        }
        return now;
    }

    /** 详情读出塑形的指标键（execution_log 内，详情弹窗实际渲染的浓度结果与计算结果全量）：标量与数值列表同名同修约。
     * 浓度键之外含 slope/intercept/standardDeviation/relativeError——composer 裸 float 统计量，前端已去除写死位数、
     * 只展示下发值，读出不修约则浮点长尾直达界面（弹窗所有计算结果统一 3 位）。
     * deviceStdGas 为展示键、devicesStdGas 为不展示的兼容孪生键（落库双写同值），两键同修约避免口径分叉。 */
    private static final Set<String> CONCENTRATION_METRIC_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "deviceValue", "deviceValues", "stdValue", "stdValues", "resultValue", "checkPassLimit",
            "checkCalibLimit", "verificationValue", "mean", "deviceStdGas", "devicesStdGas",
            "checkData", "standardDeviation")));
    /** 百分比类指标键（读出按 PERCENT_DECIMALS 1 位）：精密度 RSD / 平均相对误差。 */
    private static final Set<String> PERCENT_METRIC_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "precision", "relativeError")));
    /** 转换效率键（读出按效率规则 2 位，与报告格/SDK measurement 同源——效率位数与其它百分比指标分档）。 */
    private static final Set<String> EFFICIENCY_METRIC_KEYS = Collections.unmodifiableSet(new HashSet<>(Collections.singletonList(
            "efficiency")));
    /** 曲线指标键：斜率 2 位、截距 3 位（与报告机器值同源 QcNumericRules）。 */
    private static final Set<String> SLOPE_METRIC_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "slope", "slopeBefore", "slopeAfter")));
    private static final Set<String> INTERCEPT_METRIC_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "intercept", "interceptBefore", "interceptAfter")));

    /** 浓度读数/均值列表键前缀：origNo 与 remNo 开头的键（含 Nox/No2 变体）各轮读数与均值。 */
    private static final String[] CONCENTRATION_METRIC_KEY_PREFIXES = {"origNo", "remNo"};

    /** 设备系数快照的数值展示键：四个校准系数按统一 3 位修约；channel/reason 等文本键不动。 */
    private static final Set<String> DEVICE_COEFF_NUMERIC_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "slopeBefore", "interceptBefore", "slopeAfter", "interceptAfter")));

    /**
     * 详情读出塑形（设计 §3.8：修约只在后端，前端只展示）：execution_log 的浓度类指标按统一 3 位
     * HALF_EVEN 收敛、相关系数保 4 位后随返回值下发。根级与 result 分支都过一遍（判定日志两种落串形态并存），
     * 非数值/布尔/文本键一律不动；只改返回值，落库原串与判定证据不动。非 JSON 历史串无结构可塑，原样返回。
     * 设备系数快照（deviceCoeffs）与所减零点漂移（zeroResponsePpb）同在展示面修约，先于 execution_log
     * 判空——存量记录无判定日志也可能有系数快照。
     * 日志来源的取值分钟键（params/result/稳定度轨迹）由 UTC ISO 串改写为站点时区展示串，与记录列
     * @JsonFormat 的本地时间上屏同口径；稳定度评估轨迹（单轨迹与轨迹数组）里的窗口值与波动 P 同口径修约。
     */
    private static QcmRecord roundResultMetricsForDisplay(QcmRecord record) {
        if (record == null) {
            return record;
        }
        record.setDeviceCoeffs(roundDeviceCoeffsForDisplay(record));
        if (record.getZeroResponsePpb() != null) {
            record.setZeroResponsePpb(record.getZeroResponsePpb()
                    .setScale(ReportFormatSupport.DISPLAY_DECIMALS, ReportFormatSupport.DISPLAY_ROUNDING));
        }
        if (record.getExecutionLog() == null || record.getExecutionLog().trim().isEmpty()) {
            return record;
        }
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(record.getExecutionLog());
        if (root.isEmpty()) {
            return record;
        }
        // 窗口分钟推导须在分钟读出改写前执行：以 atMinute 落库 UTC ISO 串锚定，产出的 windowMinutes
        // 随后与 atMinute 同经分钟键改写转站点时区展示串（单一格式化路径，展示串必然同款）
        attachWindowMinutesInPlace(root);
        formatLogMinuteKeysForDisplayInPlace(root);
        roundMetricsInPlace(root);
        roundStabilityTracesInPlace(root);
        Object result = root.get("result");
        if (result instanceof Map) {
            roundMetricsInPlace(castMap(result));
        } else if (result instanceof List) {
            for (Object row : (List<?>) result) {
                if (row instanceof Map) {
                    roundMetricsInPlace(castMap(row));
                }
            }
        }
        record.setExecutionLog(JsonUtils.toJsonString(root));
        return record;
    }

    /** 设备系数读出塑形（详情展示面；存储与 SDK 走 {@link #selectQcmRecordById} 的原值不动）：
     * 先经 {@link DeviceCoefficientDisplaySupport#forDisplay} 应用只检查记录的校准后系数展示推导
     * （规则唯一面与报告共用），再对四个数值字段按指标位数修约（斜率 2 位、截距 3 位），
     * channel/reason 文本不动。NULL/空白原样返回（无快照的存量记录如实为 null）。畸形 JSON/
     * 元素形态不符回退原串并带 recordId 告警——读出口（列表+单条详情）一条坏行不得让整页 500、
     * 坏行反而不可见；原串回退保证坏行可见、系数错用风险由告警暴露
     * （SDK 契约面 parseDeviceCoefficients 维持硬抛）。 */
    private static String roundDeviceCoeffsForDisplay(QcmRecord record) {
        String deviceCoeffsJson = record.getDeviceCoeffs();
        if (deviceCoeffsJson == null || deviceCoeffsJson.trim().isEmpty()) {
            return deviceCoeffsJson;
        }
        try {
            List<Map<String, Object>> rows = DeviceCoefficientDisplaySupport.forDisplay(record);
            List<Object> shaped = new ArrayList<>(rows.size());
            for (Map<String, Object> coeff : rows) {
                // 解析 Map 保持写入侧六键序：重塑串键序与落库串一致，展示/比对确定性不降级
                Map<String, Object> shapedRow = new LinkedHashMap<>(coeff.size());
                for (Map.Entry<String, Object> entry : coeff.entrySet()) {
                    String key = entry.getKey();
                    // 系数键位数与结果区同规则：斜率 2 位、截距 3 位（配置源 QcNumericRules）——两个展示面对同一系数位数一致
                    shapedRow.put(key, DEVICE_COEFF_NUMERIC_KEYS.contains(key) && entry.getValue() instanceof Number
                            ? roundScaled(entry.getValue(), scaleForMetricKey(key))
                            : entry.getValue());
                }
                shaped.add(shapedRow);
            }
            return JsonUtils.toJsonString(shaped);
        } catch (RuntimeException e) {
            log.warn("device_coeffs 非法 JSON，读出回退原串（坏行可见不拖垮整页）: recordId={}", record.getId(), e);
            return deviceCoeffsJson;
        }
    }

    /** 就地修约一个结果分支：命中浓度键的数值/数值列表按 DISPLAY_DECIMALS 收敛（列表 null 位保留），
     * correlation 与 calibration_curve.r 按 CORRELATION_DECIMALS 保 4 位，其余键原样。 */
    private static void roundMetricsInPlace(Map<String, Object> metrics) {
        for (Map.Entry<String, Object> entry : metrics.entrySet()) {
            String key = entry.getKey();
            if ("correlation".equals(key)) {
                entry.setValue(roundScaled(entry.getValue(), ReportFormatSupport.CORRELATION_DECIMALS));
                continue;
            }
            if ("calibration_curve".equals(key) && entry.getValue() instanceof Map) {
                Map<String, Object> curve = castMap(entry.getValue());
                curve.put("r", roundScaled(curve.get("r"), ReportFormatSupport.CORRELATION_DECIMALS));
                continue;
            }
            if (!isConcentrationMetricKey(key)) {
                continue;
            }
            int scale = scaleForMetricKey(key);
            Object value = entry.getValue();
            if (value instanceof Number) {
                entry.setValue(roundScaled(value, scale));
            } else if (value instanceof List) {
                List<?> values = (List<?>) value;
                List<Object> rounded = new ArrayList<>(values.size());
                for (Object item : values) {
                    rounded.add(item instanceof Number ? roundScaled(item, scale) : item);
                }
                entry.setValue(rounded);
            }
        }
    }

    /** 指标键对应读出位数：转换效率 2 位、百分比 1 位、斜率 2 位、截距 3 位、其余（浓度类）按默认浓度位数。 */
    private static int scaleForMetricKey(String key) {
        if (EFFICIENCY_METRIC_KEYS.contains(key)) return ReportFormatSupport.EFFICIENCY_DECIMALS;
        if (PERCENT_METRIC_KEYS.contains(key)) return ReportFormatSupport.PERCENT_DECIMALS;
        if (SLOPE_METRIC_KEYS.contains(key)) return rules().metricDecimals(QcMetric.CURVE_SLOPE);
        if (INTERCEPT_METRIC_KEYS.contains(key)) return rules().metricDecimals(QcMetric.CURVE_INTERCEPT);
        return ReportFormatSupport.DISPLAY_DECIMALS;
    }

    private static com.ecat.integration.EnvCalibrationComposerIntegration.QcNumericRules rules() {
        return ReportFormatSupport.rules();
    }

    private static boolean isConcentrationMetricKey(String key) {
        if (CONCENTRATION_METRIC_KEYS.contains(key) || PERCENT_METRIC_KEYS.contains(key)
                || SLOPE_METRIC_KEYS.contains(key) || INTERCEPT_METRIC_KEYS.contains(key)) {
            return true;
        }
        for (String prefix : CONCENTRATION_METRIC_KEY_PREFIXES) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 稳定度轨迹评估项补 windowMinutes（详情展示面）：窗口=截至 atMinute 的连续 x 条有值分钟
     * （composer 侧窗口取注册前缀的末 x 条，第 i 个窗口值对应 atMinute−(x−1−i) 分钟、末位即
     * atMinute），前端渲染「分钟→窗口值」需要逐值分钟而落库契约没有该键，读出按 windowValues
     * 长度推导补齐；存量无轨迹自然不落键。须在分钟读出改写前执行（以 atMinute 落库 UTC ISO 串
     * 锚定）；atMinute 非 ISO 时刻串或 windowValues 缺失的评估项不落键，不猜形态。
     * 递归下钻与 {@link #roundStabilityTracesInPlace} 同构：单轨迹与轨迹数组同一代码路径一并覆盖。
     */
    private static void attachWindowMinutesInPlace(Map<String, Object> metrics) {
        for (Object value : metrics.values()) {
            attachWindowMinutesValueInPlace(value);
        }
    }

    private static void attachWindowMinutesValueInPlace(Object value) {
        if (value instanceof Map) {
            Map<String, Object> map = castMap(value);
            Object evaluations = map.get("evaluations");
            if (evaluations instanceof List) {
                for (Object evaluation : (List<?>) evaluations) {
                    if (evaluation instanceof Map) {
                        attachWindowMinutesToEvaluation(castMap(evaluation));
                    }
                }
            }
            for (Object child : map.values()) {
                attachWindowMinutesValueInPlace(child);
            }
        } else if (value instanceof List) {
            for (Object item : (List<?>) value) {
                attachWindowMinutesValueInPlace(item);
            }
        }
    }

    /** 单评估项窗口分钟推导：产出与 windowValues 等长同序的 UTC ISO 串列表，随分钟键改写统一转展示串。 */
    private static void attachWindowMinutesToEvaluation(Map<String, Object> evaluation) {
        Object atMinute = evaluation.get("atMinute");
        Object windowValues = evaluation.get("windowValues");
        if (!(atMinute instanceof String) || !(windowValues instanceof List)) {
            return;
        }
        Instant anchor;
        try {
            anchor = Instant.parse((String) atMinute);
        } catch (DateTimeParseException e) {
            return;
        }
        int windowSize = ((List<?>) windowValues).size();
        List<String> windowMinutes = new ArrayList<>(windowSize);
        for (int i = 0; i < windowSize; i++) {
            windowMinutes.add(anchor.minusSeconds((windowSize - 1 - i) * 60L).toString());
        }
        evaluation.put("windowMinutes", windowMinutes);
    }

    /**
     * 稳定度轨迹读出修约（递归下钻）：轨迹容器形态有单轨迹（deviceStability/verificationStability）与
     * 轨迹数组（多点/精密度/准确度 stabilities[]、转换率四组 *Stabilities[]），不穷举容器键、只认
     * evaluations 载荷——命中轨迹即逐评估项修约 windowValues[]（逐元素，null 位保留）与 p，
     * 与读数列表同口径（DISPLAY_DECIMALS）；评估项的 atMinute 分钟串由
     * {@link #formatLogMinuteKeysForDisplayInPlace} 先行改写为站点时区展示串（本步不重复处理），
     * elapsedSeconds/bucketsSeen/stable/valid/statusesSummary/outcome 等轨迹键一律原样。
     * 只改读出展示，落库原串不动。
     */
    private static void roundStabilityTracesInPlace(Map<String, Object> metrics) {
        for (Object value : metrics.values()) {
            roundStabilityValueInPlace(value);
        }
    }

    private static void roundStabilityValueInPlace(Object value) {
        if (value instanceof Map) {
            Map<String, Object> map = castMap(value);
            Object evaluations = map.get("evaluations");
            if (evaluations instanceof List) {
                for (Object evaluation : (List<?>) evaluations) {
                    if (evaluation instanceof Map) {
                        roundEvaluationInPlace(castMap(evaluation));
                    }
                }
            }
            for (Object child : map.values()) {
                roundStabilityValueInPlace(child);
            }
        } else if (value instanceof List) {
            for (Object item : (List<?>) value) {
                roundStabilityValueInPlace(item);
            }
        }
    }

    /** 单评估项修约：只动 windowValues（逐元素）与 p 两个键，其余键原样。 */
    private static void roundEvaluationInPlace(Map<String, Object> evaluation) {
        Object windowValues = evaluation.get("windowValues");
        if (windowValues instanceof List) {
            List<?> values = (List<?>) windowValues;
            List<Object> rounded = new ArrayList<>(values.size());
            for (Object item : values) {
                rounded.add(item instanceof Number
                        ? ReportFormatSupport.roundForDisplay(((Number) item).doubleValue()) : item);
            }
            evaluation.put("windowValues", rounded);
        }
        Object p = evaluation.get("p");
        if (p instanceof Number) {
            evaluation.put("p", ReportFormatSupport.roundForDisplay(((Number) p).doubleValue()));
        }
    }

    /** 相关系数位修约：与 DISPLAY_DECIMALS 同一舍入模式（HALF_EVEN），仅位数不同；非数值原样返回。 */
    private static Object roundScaled(Object value, int scale) {
        if (!(value instanceof Number)) {
            return value;
        }
        return new BigDecimal(Double.toString(((Number) value).doubleValue()))
                .setScale(scale, ReportFormatSupport.DISPLAY_ROUNDING).doubleValue();
    }

    /**
     * 日志来源分钟键的读出显示改写：params.zeroResponseMinute、result 的 *Minute/*Minutes、
     * 稳定度轨迹 evaluations[].atMinute 落库为 UTC ISO 串（契约定的存储形态，composer/报告/冻结解析共用），
     * 详情弹窗与记录列同屏对照时差整时区且按轨迹分钟回查 ADM 落空——读出统一改写为站点时区
     * 「yyyy-MM-dd HH:mm:ss」（时区同源 {@link ReportFormatSupport#reportZone()}，与记录列 @JsonFormat
     * 上屏口径一致）。递归下钻根级/结果分支/轨迹容器；改写只命中键名为 *Minute/*Minutes 且值为 ISO 时刻串
     * 的入口：标量串直转、列表逐元素同转（非串/不可解析元素与其它键一律原样，不猜形态）；只改返回值，
     * 落库原串与 SDK 契约面（selectQcmRecordById）不动。
     */
    private static void formatLogMinuteKeysForDisplayInPlace(Map<String, Object> metrics) {
        for (Map.Entry<String, Object> entry : metrics.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (isMinuteKey(key)) {
                if (value instanceof String) {
                    entry.setValue(displayMinuteOrSame((String) value));
                } else if (value instanceof List) {
                    List<?> items = (List<?>) value;
                    List<Object> formatted = new ArrayList<>(items.size());
                    for (Object item : items) {
                        formatted.add(item instanceof String ? displayMinuteOrSame((String) item) : item);
                    }
                    entry.setValue(formatted);
                }
                // 分钟值是展示串或串列表，无结构可下钻
                continue;
            }
            if (value instanceof Map) {
                formatLogMinuteKeysForDisplayInPlace(castMap(value));
            } else if (value instanceof List) {
                for (Object item : (List<?>) value) {
                    if (item instanceof Map) {
                        formatLogMinuteKeysForDisplayInPlace(castMap(item));
                    }
                }
            }
        }
    }

    /** 分钟键名匹配：evaluations[].atMinute 以 Minute 结尾自然命中，列表键以 Minutes 结尾。 */
    private static boolean isMinuteKey(String key) {
        return key.endsWith("Minute") || key.endsWith("Minutes");
    }

    /** ISO-8601 时刻串 → 站点时区展示串；非时刻串（历史/非 ISO 值）不是分钟语义，原样返回不猜。 */
    private static String displayMinuteOrSame(String raw) {
        try {
            return ReportFormatSupport.formatMinuteDisplay(Instant.parse(raw));
        } catch (DateTimeParseException e) {
            return raw;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }
}
