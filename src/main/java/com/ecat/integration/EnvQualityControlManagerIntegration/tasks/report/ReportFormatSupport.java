package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Utils.DateTimeUtils;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcGas;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcNumericRules;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcMath;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkFailureDetail;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStability;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStabilityOutcome;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTimedQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.MeasurementAssembler;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.PlanParamValidator;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QcmGasResolver;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 报表静态格式化工具集（G-STRUCT-3：自 ReportGenerator 拆出）。
 * <p>报告改线（D43/R7）后本类只剩两类职责：measurement 量格的渲染原语（机器值/展示串/单位键
 * 同源直取、哨兵压缩渲染）与备注叙事域的记录喂入组装（不通过原因汇总、超时说明行、合并工具）。
 * 修约/换算/拼串链已收口到量工厂与 {@code SdkQuantity.display()}，本类不再自带任何数值修约出口
 * （详情读出面沿用的位数常量与 {@code roundForDisplay} 除外，服务面仍在引用）。</p>
 *
 * @author coffee
 */
public final class ReportFormatSupport {

    private ReportFormatSupport() {
    }

    /**
     * 空值占位（展示口径表 D 表，用户 2026-12-24 裁定）：全部空值格统一半角 {@code -}——
     * 占位形态单元格、量缺失格、参数行无值、系数不可读不再区分字面（原先混用 —/空串/「无」）。
     */
    public static final String PLACEHOLDER_DASH = "-";

    // ===== measurement 渲染原语（R7：机器值与展示串都从同一个 SdkQuantity 派生）=====

    /** 报告展示串：{@code SdkQuantity.display()} 即报告文本；量缺失（存量缺键/哨兵整槽 null）统一占位横杠。 */
    public static String displayText(SdkQuantity q) {
        return q == null || q.getValue() == null ? PLACEHOLDER_DASH : q.display();
    }

    /**
     * 系数类裸值文本（展示口径表 A 表，用户 2026-12-24「系数不带单位」裁定）：斜率/截距/相关系数
     * 按分析仪口径裸显——已修约值去尾零，不拼单位符号（{@code SdkQuantity.display()} 的报告侧
     * 姊妹出口，SDK 文本出口本身不改）；量缺失/无量值统一占位横杠。
     */
    public static String bareValueText(SdkQuantity q) {
        return q == null || q.getValue() == null ? PLACEHOLDER_DASH : q.getValue().stripTrailingZeros().toPlainString();
    }

    /** 报告机器值（{@code _num} 键）：已修约业务值原样直取，不再二次修约；量缺失 null。 */
    public static BigDecimal machineNum(SdkQuantity q) {
        return q == null ? null : q.getValue();
    }

    /** 报告单位键（{@code _unit} 键）：量缺失回落气种展示单位规则（空槽位单位照常的既有契约）。 */
    public static String machineUnit(SdkQuantity q, String gasTypeCode) {
        return q != null ? q.getUnitName() : reportConcUnitKey(gasTypeCode);
    }

    /** 百分比量的单位键（恒 {@code %}）；量缺失同值。 */
    public static String machineUnitPercent(SdkQuantity q) {
        return q != null ? q.getUnitName() : "%";
    }

    /**
     * 带时刻读数序列的哨兵压缩渲染（R3：渲染层跳过 {@code value==null} 的序列位，结构保条不变）——
     * 展示串列表，与 {@link #compressedMinuteSeries}/{@link #compressedMachineValues} 同一保留位集，
     * 三表逐位等长。哨兵位=内层量缺失或量为 null 值（{@code SdkTimedQuantity.getValue()} 是量对象，
     * 哨兵契约下量在而值为 null，判内层）。
     */
    public static List<String> compressedDisplaySeries(List<SdkTimedQuantity> readings) {
        List<String> out = new ArrayList<>();
        if (readings == null) {
            return out;
        }
        for (SdkTimedQuantity r : readings) {
            if (!hasValue(r)) {
                continue;
            }
            out.add(r.getValue().display());
        }
        return out;
    }

    /** 哨兵压缩渲染的取值分钟串列表（ISO 带站点偏移，与展示串同保留位集）。 */
    public static List<String> compressedMinuteSeries(List<SdkTimedQuantity> readings) {
        List<String> out = new ArrayList<>();
        if (readings == null) {
            return out;
        }
        for (SdkTimedQuantity r : readings) {
            if (!hasValue(r)) {
                continue;
            }
            out.add(r.getMinute() != null ? formatMinuteOffset(r.getMinute()) : null);
        }
        return out;
    }

    /** 哨兵压缩渲染的机器值列表（值+单位直取，不再二次修约），与展示串同保留位集。 */
    public static List<ReportValue> compressedMachineValues(List<SdkTimedQuantity> readings) {
        List<ReportValue> out = new ArrayList<>();
        if (readings == null) {
            return out;
        }
        for (SdkTimedQuantity r : readings) {
            if (!hasValue(r)) {
                continue;
            }
            out.add(ReportValue.of(r.getValue()));
        }
        return out;
    }

    /** 序列位有值判定：槽位在、量在、量值为 null 三层判（哨兵位=量在而值 null）。 */
    private static boolean hasValue(SdkTimedQuantity slot) {
        return slot != null && slot.getValue() != null && slot.getValue().getValue() != null;
    }

    /** 序列源位取值分钟（超时说明行按源位对齐轨迹用，哨兵位照取——与压缩展示面各事其主）。 */
    public static Instant sourceMinuteAt(List<SdkTimedQuantity> readings, int index) {
        return readings != null && index < readings.size() && readings.get(index) != null
                ? readings.get(index).getMinute() : null;
    }

    // ===== 备注叙事域（生成上下文：轨迹/参数留痕不在 v2 结构，由本类喂记录组装）=====

    /**
     * 零跨单记录双轨迹（检查读数+复测读数）的超时说明行：判据=measurement 稳定度结局
     * （TIMEOUT/UNSTABLE 同为轨迹原词 TIMEOUT——前者无逐次评估、后者有），取值分钟由调用方
     * 从 measurement 传入；等待秒数从记录受理定格快照的时长覆盖推导（与执行留痕同值）。
     */
    static List<String> zeroSpanTimeoutRemarkLines(QcmRecord record, String readingName,
                                                   SdkStability readingStability, Instant readingMinute,
                                                   SdkStability verificationStability, Instant verificationMinute) {
        Map<String, Object> overrides = durationOverridesOf(record);
        List<String> lines = new ArrayList<>();
        appendTimeoutRemarkLine(lines, readingName, stabilityOutcome(readingStability), readingMinute,
                PlanParamValidator.effectiveStableMaxWaitSeconds(overrides));
        appendTimeoutRemarkLine(lines, readingName, stabilityOutcome(verificationStability), verificationMinute,
                PlanParamValidator.effectiveVerificationMaxWaitSeconds(overrides));
        return lines;
    }

    /** 量面稳定度 → 结局（空面如实 null）。 */
    static SdkStabilityOutcome stabilityOutcome(SdkStability stability) {
        return stability != null ? stability.getOutcome() : null;
    }

    /**
     * 列表型读数的超时说明行：逐位判据=measurement 逐位稳定度（TIMEOUT/UNSTABLE 触发），分钟由
     * 调用方按源位传入（哨兵位照取，与压缩展示面各事其主）；单组传空组名 → 「读数 k」。
     */
    static List<String> seriesTimeoutRemarkLines(QcmRecord record, String groupPrefix,
                                                 List<SdkStability> stabilities, List<Instant> sourceMinutes) {
        List<SdkStability> traces = stabilities == null ? Collections.<SdkStability>emptyList() : stabilities;
        List<Instant> minutes = sourceMinutes == null ? Collections.<Instant>emptyList() : sourceMinutes;
        String namePrefix = groupPrefix == null || groupPrefix.isEmpty() ? "" : groupPrefix + " ";
        List<String> lines = new ArrayList<>();
        int size = Math.max(traces.size(), minutes.size());
        for (int i = 0; i < size; i++) {
            SdkStability trace = i < traces.size() ? traces.get(i) : null;
            Instant minute = i < minutes.size() ? minutes.get(i) : null;
            appendTimeoutRemarkLine(lines, namePrefix + "读数 " + (i + 1), stabilityOutcome(trace), minute,
                    PlanParamValidator.effectiveStableMaxWaitSeconds(durationOverridesOf(record)));
        }
        return lines;
    }

    /**
     * 段级读数的超时说明行（转换率四段：结构只承载段末轨迹结局，逐位不可区分→按段渲染）：
     * 判据=段稳定度结局（TIMEOUT/UNSTABLE），分钟取该段末次取值分钟；行名=页面段名（如 [NO]orig）。
     */
    static List<String> phaseTimeoutRemarkLine(QcmRecord record, String phaseLabel,
                                               SdkStability stability, Instant lastReadingMinute) {
        Map<String, Object> overrides = durationOverridesOf(record);
        List<String> lines = new ArrayList<>();
        Instant minute = stability != null && stability.getSamplingMinute() != null
                ? stability.getSamplingMinute() : lastReadingMinute;
        appendTimeoutRemarkLine(lines, phaseLabel, stabilityOutcome(stability), minute,
                PlanParamValidator.effectiveStableMaxWaitSeconds(overrides));
        return lines;
    }

    /** 人工核查单记录的不通过原因摘要（备注叙事域）：来源=完成时写入 statusMap 的叙述细节（failureDetail 三样）；无叙述且判定不合格回落结果评价原文。 */
    static String auditFailureRemark(QcmRecord record) {
        String remark = failureSummaryText(MeasurementAssembler.failureDetailOf(record), "人工核查");
        if (remark.isEmpty() && !Boolean.TRUE.equals(record.getIsPass())) {
            remark = plainEvaluationIfNotJson(record.getResultEvaluation());
        }
        return remark;
    }

    /** 记录受理定格快照的时长覆盖（列源）：快照缺失/无覆盖为 null（全按默认取值）。 */
    static Map<String, Object> durationOverridesOf(QcmRecord record) {
        if (record == null || record.getRecordSnapshot() == null || record.getRecordSnapshot().trim().isEmpty()) {
            return null;
        }
        Map<String, Object> snapshot;
        try {
            snapshot = JsonUtils.parseMap(record.getRecordSnapshot(), String.class, Object.class);
        } catch (RuntimeException e) {
            throw new IllegalStateException("记录受理定格快照非合法 JSON: recordId=" + record.getId(), e);
        }
        Object overrides = snapshot.get("durationOverrides");
        @SuppressWarnings("unchecked")
        Map<String, Object> cast = overrides instanceof Map ? (Map<String, Object>) overrides : null;
        return cast;
    }

    /**
     * 零跨报表备注：仅在不通过（判定结论非合格）时汇总叙述细节——来源=完成时写入 statusMap
     * 的叙述三样（failureDetail：异常消息/结果消息/缺失设备措辞），无叙述回落结果评价原文；
     * 不拼接整段执行日志 JSON。
     */
    public static String buildZeroSpanReportRemark(QcmRecord zero, QcmRecord span) {
        List<String> lines = new ArrayList<>();
        addFailureRemarkLine(lines, zero, "零点核查");
        addFailureRemarkLine(lines, span, "跨度核查");
        return String.join("\n", lines);
    }

    /** 单侧失败备注行：判定结论非合格才出（合格/null 不出，null=存量无结论沿旧口径尝试摘要）。 */
    private static void addFailureRemarkLine(List<String> lines, QcmRecord record, String sectionTitle) {
        if (record == null || Boolean.TRUE.equals(record.getIsPass())) {
            return;
        }
        String s = failureSummaryText(MeasurementAssembler.failureDetailOf(record), sectionTitle);
        if (s.isEmpty()) {
            s = plainEvaluationIfNotJson(record.getResultEvaluation());
        }
        if (!s.isEmpty()) {
            lines.add(s);
        }
    }

    /**
     * 叙述细节 → 备注摘要：【段题】+ 异常消息 + 结果消息 + 缺失设备人工措辞（去重保序）。
     * 缺失设备词表=流程写入的枚举名（闭域外原样回显，让词汇漂移可见）。
     */
    public static String failureSummaryText(SdkFailureDetail detail, String sectionTitle) {
        if (detail == null) {
            return "";
        }
        LinkedHashSet<String> parts = new LinkedHashSet<>();
        if (sectionTitle != null && !sectionTitle.trim().isEmpty()) {
            parts.add("【" + sectionTitle.trim() + "】");
        }
        addTrimmedUnique(parts, detail.getErrorMessage());
        addTrimmedUnique(parts, detail.getResultMessage());
        if (detail.getMissingDevices() != null) {
            for (String missing : detail.getMissingDevices()) {
                addTrimmedUnique(parts, missingDeviceText(missing));
            }
        }
        parts.removeIf(s -> s == null || s.trim().isEmpty());
        return String.join(" ", parts);
    }

    private static void addTrimmedUnique(LinkedHashSet<String> parts, String s) {
        if (s == null) {
            return;
        }
        String t = s.trim();
        if (!t.isEmpty() && !parts.contains(t)) {
            parts.add(t);
        }
    }

    /**
     * 缺失设备标记 → 备注段（人工操作/人工视检措辞，非故障语义）。闭域外值原样回显：
     * 值只会来自流程写入的枚举名，越界即词汇漂移，回显让漂移可见。
     */
    private static String missingDeviceText(String missingName) {
        if ("TARGET_ANALYZER".equals(missingName)) {
            return "监测仪未配置（人工视检，数据无效）";
        }
        if ("CALIBRATOR".equals(missingName)) {
            return "校准仪未配置（产气人工操作）";
        }
        return "缺失设备未识别：" + missingName;
    }

    /** 人工核查取值时刻的展示串：composer 落 UTC 墙钟，原样呈现（与执行记录同形态）；无时刻统一占位横杠。 */
    public static String auditCheckTimeText(Instant checkedAt) {
        return checkedAt != null ? REPORT_TIME_FORMATTER.withZone(ZoneOffset.UTC).format(checkedAt) : PLACEHOLDER_DASH;
    }

    /**
     * 质控报告统一小数位与舍入模式（用户终裁：参考 ADM 默认显示精度统一 3 位、平局取偶 HALF_EVEN）。
     * 报告展示串、机器值以及后续面板/曲线等一切数值出口只认这两个常量，常量承载以便日后配置化；
     * 舍入对象固定为 {@code Double.toString} 的十进制串（{@code BigDecimal.valueOf}），
     * HALF_EVEN 平局语义样例：12.3445→12.344、12.3455→12.346。
     */
    /**
     * 报告域默认浓度位数/舍入模式：派生自 composer 统一配置源（SO₂ 等 ppb 族口径）。
     * 需要按气种分化的出口走 {@link ReportValue#concentration}；百分比类走 {@link #PERCENT_DECIMALS}。
     *
     * @deprecated 位数真相源已迁至 composer 统一配置源；新代码不要直引本常量，经量对象出口取位数。
     */
    @Deprecated
    public static final int DISPLAY_DECIMALS = rules().concentrationDecimals(QcGas.SO2);
    /** @deprecated 同 {@link #DISPLAY_DECIMALS}。 */
    @Deprecated
    public static final RoundingMode DISPLAY_ROUNDING = rules().roundingMode();
    /** 百分比类指标（跨度漂移/RSD/D）统一位数（1 位）。 */
    public static final int PERCENT_DECIMALS = rules().metricDecimals(QcMetric.SPAN_DRIFT_PERCENT);

    /** 转换效率位数（2 位，composer 规则源 CONVERSION_EFFICIENCY_PERCENT）：SDK/报告/详情三面同源。 */
    public static final int EFFICIENCY_DECIMALS = rules().metricDecimals(QcMetric.CONVERSION_EFFICIENCY_PERCENT);

    /** 相关系数展示位（记录详情读出的 correlation 与曲线 r 等）：沿现状 4 位，与 DISPLAY_DECIMALS 同处定义便于对照。 */
    public static final int CORRELATION_DECIMALS = 4;

    /** 报表时刻展示格式（与旧 SimpleDateFormat 行为一致）。时区不在此固化：
     * 平台时区 volatile 可变（启动时从配置加载），格式化时动态挂 {@code DateTimeUtils.getZone()}。 */
    private static final DateTimeFormatter REPORT_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 超时说明行里的取值时刻（HH:mm）。时区不在此固化：格式化时动态挂 {@link #reportZone()}，与报告其它时刻同源。 */
    private static final DateTimeFormatter REMARK_MINUTE_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    public static String fmtReportTime(Instant t) {
        return t != null ? REPORT_TIME_FORMATTER.withZone(DateTimeUtils.getZone()).format(t) : "";
    }

    /** 报告日期归日：记录时刻在平台时区下的日历日。 */
    public static LocalDate reportDateOf(Instant t) {
        return t.atZone(DateTimeUtils.getZone()).toLocalDate();
    }

    /** 报告归日时区直取（子类分桶用），与计划调度/查询窗/导出展示同源。 */
    public static ZoneId reportZone() {
        return DateTimeUtils.getZone();
    }

    /**
     * 报告内「取值分钟」串的唯一定义：ISO-8601 带时区偏移（偏移取 {@link #reportZone()} 即站点业务时区），
     * 前端直接显示该串的本地时间部分、不依赖浏览器时区。判定日志内仍存 UTC 形态，只有报告键经此转换。
     */
    public static String formatMinuteOffset(Instant minute) {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx").withZone(reportZone()).format(minute);
    }

    /** 详情弹窗「取值分钟」的读出显示串：日志来源的 UTC ISO 分钟串（契约定的存储形态）在记录详情
     * 读出塑形统一转站点时区「yyyy-MM-dd HH:mm:ss」，与记录列 @JsonFormat 的本地时间上屏同口径——
     * 同屏对照不差时区、按轨迹分钟回查 ADM 可对上。仅读出塑形消费；报告键仍走 {@link #formatMinuteOffset}
     * （ISO 带偏移），落库仍为 UTC 原串。 */
    public static String formatMinuteDisplay(Instant minute) {
        return REPORT_TIME_FORMATTER.withZone(reportZone()).format(minute);
    }

    /** 报表气种是否为 CO（实现单点委托 {@link QcmGasResolver}，码/名兼容）。 */
    public static boolean isCoReportGas(String gasTypeCode) {
        return QcmGasResolver.fromParameter(gasTypeCode) == QcGas.CO;
    }

    /** 报告域统一规则实例（composer 的单一配置源，进程内单例语义）。 */
    public static QcNumericRules rules() {
        return QcNumericRules.rules();
    }

    /**
     * QCM 气种编码/名称 → composer 气种键（so2/co/no/o3）。
     *
     * @deprecated 仅为二进制兼容保留，删除时点=下个 major；气种解析已单点收编
     *             {@link QcmGasResolver}（码/名 → QcGas 枚举闭集），新代码不要调用本方法。
     */
    @Deprecated
    public static String composerGasKey(String gasTypeCode) {
        return QcmGasResolver.fromParameter(gasTypeCode).name().toLowerCase(Locale.ROOT);
    }

    /** 统一修约原语：报告域一切给人看的数值经此按默认浓度位数、统一舍入模式收敛。 */
    public static double roundForDisplay(double v) {
        return QcMath.round(v, DISPLAY_DECIMALS, DISPLAY_ROUNDING);
    }

    /**
     * 按气种位数修约（浓度类出口用）：源值已是展示单位（只修约不换算），位数直取 composer 统一配置源的气种规则。
     */
    public static double roundForDisplay(double v, String gasTypeCode) {
        return QcMath.round(v, rules().concentrationDecimals(QcmGasResolver.fromParameter(gasTypeCode)),
                DISPLAY_ROUNDING);
    }

    /**
     * 报告机器值落 JSON：在展示串键 {@code K} 旁补 {@code K_num}/{@code K_unit} 两个兄弟键；
     * 展示串本身仍由生成器既有行写入，本方法不碰 {@code K}。标量无值时 {@code K_num} 为 null。
     */
    public static void putMachineValue(Map<String, Object> target, String key, ReportValue v) {
        target.put(key + "_num", v.getNum());
        target.put(key + "_unit", v.getUnit());
    }

    /**
     * 列表型机器值落 JSON：{@code K_num}/{@code K_unit} 两个等长数组，逐元素与展示列表位置对应；
     * {@code values} 为空或 null 时落两个空数组（契约「整表为空 → []」）。
     */
    public static void putMachineList(Map<String, Object> target, String key, List<ReportValue> values) {
        List<Object> nums = new ArrayList<>();
        List<String> units = new ArrayList<>();
        if (values != null) {
            for (ReportValue v : values) {
                nums.add(v.getNum());
                units.add(v.getUnit());
            }
        }
        target.put(key + "_num", nums);
        target.put(key + "_unit", units);
    }

    /** 报告读数单位词：composer 统一配置源按气种规则产出（CO 报表 ppm、其余 ppb），不留本地三元。 */
    public static String reportConcUnitKey(String gasTypeCode) {
        return rules().concentrationUnit(QcmGasResolver.fromParameter(gasTypeCode)).getName();
    }

    /** 取第一个非空白字符串；全空则返回空串（{@code null} 段跳过）。 */
    public static String firstNonBlank(String... parts) {
        if (parts == null) {
            return "";
        }
        for (String p : parts) {
            if (p == null) {
                continue;
            }
            String t = p.trim();
            if (!t.isEmpty()) {
                return t;
            }
        }
        return "";
    }

    /** 质控记录创建人引用：QcmRecord 仅 {@code createdBy} 单通道（旧 BaseEntity 双通道已随实体换代移除）。 */
    public static String recordCreatorRef(QcmRecord r) {
        return r == null ? "" : firstNonBlank(r.getCreatedBy());
    }

    /** 质控记录更新人引用：QcmRecord 仅 {@code updatedBy} 单通道。 */
    public static String recordUpdaterRef(QcmRecord r) {
        return r == null ? "" : firstNonBlank(r.getUpdatedBy());
    }

    /**
     * 超时取值的备注说明行（结局为 TIMEOUT/UNSTABLE 时追加——两者同为轨迹原词 TIMEOUT：
     * 前者无逐次评估、后者有）：「{读数名}：等待 {t} 秒未达稳定，取 {HH:mm} 均值」。
     * t 由调用方传该记录参数的有效配置值（覆盖值缺省取默认），不读轨迹耗时——轮询节拍使
     * elapsed 落在 [t, t+查询间隔)，展示与断言写死会闪红。HH:mm 与报告其它时刻同源（站点业务时区）。
     * 超时结局必有取值分钟（超时同样完成取值冻结），分钟缺失即生产侧「值与分钟成对」契约破坏，硬抛不静默跳行。
     */
    static void appendTimeoutRemarkLine(List<String> lines, String readingName, SdkStabilityOutcome outcome,
                                        Instant minute, int waitSeconds) {
        if (outcome != SdkStabilityOutcome.TIMEOUT && outcome != SdkStabilityOutcome.UNSTABLE) {
            return;
        }
        if (minute == null) {
            throw new IllegalStateException("超时轨迹缺少取值分钟（值与分钟应成对冻结）: " + readingName);
        }
        lines.add(readingName + "：等待 " + waitSeconds + " 秒未达稳定，取 "
                + REMARK_MINUTE_FORMATTER.withZone(reportZone()).format(minute) + " 均值");
    }

    /**
     * 备注末尾按行追加（既有换行约定 = 逐行 \n join）：无追加行时既有备注原样（null 归一空串）；
     * 有追加行时既有非空备注保留在首行，只追加不改写。
     */
    static String appendRemarkLines(String existing, List<String> lines) {
        if (lines.isEmpty()) {
            return existing != null ? existing : "";
        }
        List<String> all = new ArrayList<>(lines.size() + 1);
        if (existing != null && !existing.isEmpty()) {
            all.add(existing);
        }
        all.addAll(lines);
        return String.join("\n", all);
    }

    /** 结果评价字段：若非 JSON 则作为备注兜底展示。 */
    public static String plainEvaluationIfNotJson(String evaluation) {
        if (evaluation == null) {
            return "";
        }
        String t = evaluation.trim();
        if (t.isEmpty()) {
            return "";
        }
        if ((t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]"))) {
            return "";
        }
        return t;
    }
}
