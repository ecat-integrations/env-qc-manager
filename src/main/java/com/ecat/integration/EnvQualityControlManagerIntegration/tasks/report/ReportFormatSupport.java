package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Utils.DateTimeUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.AnalyzerOperatingStatusNormalRanges;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.LogicDeviceReportSupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcMath;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcNumericRules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 报表静态格式化工具集（G-STRUCT-3：自 ReportGenerator 拆出）。
 * <p>仅收无状态纯函数：单位后缀、数值/列表安全转换、关键参数快照合并与补全、备注构建。
 * 与报表子类同包 {@code tasks.report}，历史访问级别为基类 protected static。</p>
 *
 * @author coffee
 */
public final class ReportFormatSupport {

    private ReportFormatSupport() {
    }

    /**
     * 质控报告统一小数位与舍入模式（用户终裁：参考 ADM 默认显示精度统一 3 位、平局取偶 HALF_EVEN）。
     * 报告展示串、机器值以及后续面板/曲线等一切数值出口只认这两个常量，常量承载以便日后配置化；
     * 舍入对象固定为 {@code Double.toString} 的十进制串（{@code BigDecimal.valueOf}），
     * HALF_EVEN 平局语义样例：12.3445→12.344、12.3455→12.346。
     */
    /**
     * 报告域默认浓度位数/舍入模式：派生自 composer 统一配置源（SO₂ 等 ppb 族口径）。
     * 需要按气种分化的出口走 {@link ReportValue#reading}（CO 3 位 ppm）；百分比类走 {@link #PERCENT_DECIMALS}。
     *
     * @deprecated 位数真相源已迁至 composer {@code QcNumericRules}；新代码不要直引本常量，经 {@link ReportValue} 出口取位数。
     */
    @Deprecated
    public static final int DISPLAY_DECIMALS = rules().concentrationDecimals("so2");
    /** @deprecated 同 {@link #DISPLAY_DECIMALS}。 */
    @Deprecated
    public static final RoundingMode DISPLAY_ROUNDING = rules().roundingMode();
    /** 百分比类指标（跨度漂移/RSD/D/η）统一位数（1 位）。 */
    public static final int PERCENT_DECIMALS = rules().metricDecimals(QcMetric.SPAN_DRIFT_PERCENT);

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
     * 前端直接显示该串的本地时间部分、不依赖浏览器时区。execution_log 内仍存 UTC 形态，只有报告键经此转换。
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

    /**
     * execution_log 取值分钟键解析：null 如实返回（存量记录无键、哨兵轮缺位都是合法「没有」）；
     * 有值但非合法时刻串 = 数据破坏，硬抛不猜（与判定分钟冻结列的读出口径一致）。
     * 键名进异常消息：报告循环里多记录多键，无键名无法定位是哪个键坏了。
     */
    static Instant minuteFromLogValue(String key, Object v) {
        if (v == null) {
            return null;
        }
        try {
            return Instant.parse(String.valueOf(v));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("判定键 " + key + " 非合法时刻: " + v, e);
        }
    }

    /**
     * execution_log 列表键读出：键缺失返回 null（调用方按「未产生判定事实」处理）；有值但非数组 = 数据破坏硬抛。
     * 键名进异常消息，理由同 {@link #minuteFromLogValue}。
     */
    static List<?> logListValue(String key, Object v) {
        if (v == null) {
            return null;
        }
        if (!(v instanceof List)) {
            throw new IllegalArgumentException("execution_log 列表键 " + key + " 应为数组: " + v);
        }
        return (List<?>) v;
    }

    /** execution_log 分钟列表键读出：键缺失 ≡ 空表，元素 null（哨兵轮）保位对齐。 */
    static List<Instant> minuteListFromLog(String key, Object v) {
        List<?> raw = logListValue(key, v);
        if (raw == null) {
            return Collections.emptyList();
        }
        List<Instant> out = new ArrayList<>(raw.size());
        for (Object e : raw) {
            out.add(minuteFromLogValue(key, e));
        }
        return out;
    }

    /** 报告分钟列表与读数展示列表等长逐位对齐（补空后的长度）：无分钟位补 null；size 为 0 → 空表。 */
    static List<String> minuteOffsetListAligned(List<Instant> minutes, int size) {
        List<String> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            Instant minute = i < minutes.size() ? minutes.get(i) : null;
            out.add(minute != null ? formatMinuteOffset(minute) : null);
        }
        return out;
    }

    /**
     * execution_log 根级任务参数（时长覆盖留痕）读出：键缺失（存量记录）返回 null = 全按默认取值。
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> loggedParams(String executionLog) {
        Object p = QualityControlExecutionLogHelper.parseRootMap(executionLog).get("params");
        if (p == null) {
            return null;
        }
        if (!(p instanceof Map)) {
            throw new IllegalArgumentException("execution_log 任务参数 params 应为对象: " + p);
        }
        return (Map<String, Object>) p;
    }

    /**
     * 安全转换 Number 类型到 Float
     * JSON 解析时数字可能是 Double、Float、Integer 等类型
     * @param obj 待转换的对象
     * @return Float 值，如果无法转换则返回 null
     */
    public static Float convertToFloat(Object obj) {
        if (obj == null) {
            return null;
        }
        if (obj instanceof Number) {
            return ((Number) obj).floatValue();
        }
        if (obj instanceof String) {
            try {
                return Float.parseFloat((String) obj);
            } catch (NumberFormatException e) {
                ReportGenerator.logger.warn("Failed to convert string to float: " + obj, e);
                return null;
            }
        }
        ReportGenerator.logger.warn("Unexpected type for float conversion: " + obj.getClass().getName());
        return null;
    }

    /**
     * 安全转换 List 到 List&lt;Float&gt;
     * JSON 解析时列表中的数字可能是 Double 类型
     * @param obj 待转换的对象
     * @return List&lt;Float&gt;，如果无法转换则返回空列表
     */
    public static List<Float> convertToFloatList(Object obj) {
        List<Float> result = new ArrayList<>();
        if (obj == null) {
            return result;
        }
        if (obj instanceof List) {
            List<?> list = (List<?>) obj;
            for (Object item : list) {
                Float floatValue = convertToFloat(item);
                if (floatValue != null) {
                    result.add(floatValue);
                }
            }
        }
        return result;
    }

    /**
     * 读数与取值分钟同步压缩（四个列表型生成器共用）：读数按 {@link #convertToFloatList} 同一谓词
     * 压缩（null 哨兵轮/非数值位丢弃），分钟按同一保留位集同步取值——源值中间出现 null 哨兵位时，
     * 各自压缩会让其后所有读数的 _minute 依次错拿前一位分钟或 null（对读者错误陈述读数出处）。
     * 保留位在源分钟表缺位或越界按 null（哨兵轮本就无分钟）；分钟串非法仍经
     * {@link #minuteFromLogValue} 硬抛（数据破坏不猜）。压缩后分钟写入 minutesOut，
     * 与返回读数等长逐位对齐，仅供展示 _minute 键消费；超时说明行按源位对齐轨迹，
     * 仍用 {@link #minuteListFromLog} 原表——两表各事其主，不得混用。
     *
     * @param minutesKey 分钟键名（进非法时刻异常消息，与 minuteListFromLog 同口径）
     * @param values     execution_log 读数键原值（含 null 哨兵位）
     * @param minutesRaw execution_log 分钟键原值（ISO 串列表，可缺省）
     * @param minutesOut 出参：压缩后分钟表（调用方传空可变列表）
     */
    public static List<Float> convertToFloatListCompressingMinutes(String minutesKey, Object values,
                                                                    Object minutesRaw, List<Instant> minutesOut) {
        minutesOut.clear();
        List<Float> result = new ArrayList<>();
        if (!(values instanceof List)) {
            return result;
        }
        List<?> rawValues = (List<?>) values;
        List<?> rawMinutes = minutesRaw instanceof List ? (List<?>) minutesRaw : Collections.emptyList();
        for (int i = 0; i < rawValues.size(); i++) {
            Float floatValue = convertToFloat(rawValues.get(i));
            if (floatValue == null) {
                continue;   // 值不可解析位连同其分钟一起丢弃
            }
            result.add(floatValue);
            minutesOut.add(i < rawMinutes.size() ? minuteFromLogValue(minutesKey, rawMinutes.get(i)) : null);
        }
        return result;
    }

    /** 报表气种是否为 CO（记录字段存 ParameterEnum code，兼容名称）。 */
    public static boolean isCoReportGas(String gasTypeCode) {
        return ParameterEnum.CO.getCode().equals(gasTypeCode) || "CO".equalsIgnoreCase(gasTypeCode);
    }

    /**
     * 编排器 / execution_log 中的浓度一律为 ppb。
     * CO 报表展示 ppm，需 ÷1000；其余气种保持 ppb。
     * <p>钢瓶标气等已按展示单位读出的字段不要走此方法，只用 {@link #appendConcUnit}。
     */
    public static double ppbToReportNumber(double ppb, String gasTypeCode) {
        return isCoReportGas(gasTypeCode) ? ppb / 1000.0 : ppb;
    }

    /** 报告域统一规则实例（composer 的单一配置源，进程内单例语义）。 */
    public static QcNumericRules rules() {
        return QcNumericRules.rules();
    }

    /**
     * QCM 气种编码/名称 → composer 气种键（so2/co/no/o3）。NO₂ 在 composer 侧取 NOx 分析仪 NO 通道（既有归一）；
     * PM10/PM2.5 非质控参数，报告浓度位数按 SO₂ 同口径。
     */
    public static String composerGasKey(String gasTypeCode) {
        if (isCoReportGas(gasTypeCode)) return "co";
        String n = ParameterEnum.getNameByCode(gasTypeCode);
        if (n == null) n = String.valueOf(gasTypeCode);
        switch (n.toUpperCase(Locale.ROOT)) {
            case "SO2": return "so2";
            case "NO2":
            case "NO":
            case "NOX": return "no";
            case "O3": return "o3";
            default: return "so2";
        }
    }

    /** 统一修约原语：报告域一切给人看的数值经此按默认浓度位数、统一舍入模式收敛。 */
    public static double roundForDisplay(double v) {
        return QcMath.round(v, DISPLAY_DECIMALS, DISPLAY_ROUNDING);
    }

    /** 按气种位数修约（浓度类出口用）。 */
    public static double roundForDisplay(double v, String gasTypeCode) {
        return QcMath.round(v, rules().concentrationDecimals(composerGasKey(gasTypeCode)), DISPLAY_ROUNDING);
    }

    /** 报表浓度数值统一 3 位小数后去尾零；整数不补零，例如 {@code 40}、{@code 399.5}。 */
    public static String formatConcDisplayNumber(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return "";
        }
        return new BigDecimal(Double.toString(v)).setScale(DISPLAY_DECIMALS, DISPLAY_ROUNDING).stripTrailingZeros().toPlainString();
    }

    /** 将 ppb 数值转为报表单元格：CO → {@code 40 ppm}，其余 → {@code 400 ppb}；经 {@link ReportValue} 派生，与机器值同源。 */
    public static String formatPpbWithDisplayUnit(double ppb, String gasTypeCode) {
        return ReportValue.reading(ppb, gasTypeCode).display();
    }

    /**
     * 线性拟合截距 b 与浓度同单位（ppb）。CO 报表按 ppm 展示时同步 ÷1000；斜率 a、相关系数 r 无量纲，不换算。
     */
    public static String formatPpbInterceptForDisplay(String rawIntercept, String gasTypeCode) {
        if (rawIntercept == null || rawIntercept.trim().isEmpty()) {
            return "";
        }
        Double v = ppbInterceptReportNumber(rawIntercept, gasTypeCode);
        return v != null ? formatConcDisplayNumber(v) : rawIntercept;
    }

    /**
     * 多点曲线截距的报表数值（ppb 口径，CO 按 ppm 展示同步 ÷1000）：展示串与机器值共用的同一换算源；
     * 空白或不可解析返回 null（机器值落 null、展示串保留原文）。
     */
    public static Double ppbInterceptReportNumber(String rawIntercept, String gasTypeCode) {
        if (rawIntercept == null || rawIntercept.trim().isEmpty()) {
            return null;
        }
        try {
            double v = Double.parseDouble(rawIntercept.trim());
            return isCoReportGas(gasTypeCode) ? v / 1000.0 : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String appendConcUnit(String raw, String gasTypeCode) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String s = raw.trim();
        if (s.endsWith("%")) {
            return s;
        }
        String unit;
        String numPart;
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.endsWith("ppm")) {
            unit = " ppm";
            numPart = s.substring(0, s.length() - 3).trim();
        } else if (lower.endsWith("ppb")) {
            unit = " ppb";
            numPart = s.substring(0, s.length() - 3).trim();
        } else {
            unit = isCoReportGas(gasTypeCode) ? " ppm" : " ppb";
            numPart = s;
        }
        Double parsed = tryParseConcNumber(numPart);
        if (parsed != null) {
            return formatConcDisplayNumber(parsed) + unit;
        }
        return lower.endsWith("ppm") || lower.endsWith("ppb") ? s : s + unit;
    }

    public static String appendDriftUnit(String raw, String unit) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String s = raw.trim();
        if (s.endsWith("%")) {
            return s;
        }
        String unitNorm = unit == null ? "" : unit;
        String numPart = s;
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.endsWith("ppm")) {
            unitNorm = " ppm";
            numPart = s.substring(0, s.length() - 3).trim();
        } else if (lower.endsWith("ppb")) {
            unitNorm = " ppb";
            numPart = s.substring(0, s.length() - 3).trim();
        }
        Double parsed = tryParseConcNumber(numPart);
        if (parsed != null) {
            return formatConcDisplayNumber(parsed) + unitNorm;
        }
        if (lower.endsWith("ppm") || lower.endsWith("ppb")) {
            return s;
        }
        return s + unitNorm;
    }

    private static Double tryParseConcNumber(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            String stripped = stripNumericConcentration(raw);
            if (stripped.isEmpty()) {
                return null;
            }
            try {
                return Double.parseDouble(stripped);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }

    /**
     * 标定侧响应值：仅取编排器复测均值 {@code verificationValue}，已校准但缺失则空，不回退 {@code stdValue}。
     */
    public static Object pickVerificationValue(Map<String, Object> executionLogMap) {
        if (executionLogMap == null) {
            return null;
        }
        Object v = executionLogMap.get("verificationValue");
        if (v == null) {
            v = executionLogMap.get("verification_value");
        }
        if (v == null) {
            return null;
        }
        if (v instanceof String && ((String) v).trim().isEmpty()) {
            return null;
        }
        String s = String.valueOf(v).trim();
        if ("null".equalsIgnoreCase(s)) {
            return null;
        }
        return v;
    }

    /** 标定响应展示：无复测值为空；CO 从 ppb 换到 ppm。 */
    public static String formatCalibrationResponse(Object calSrc, String parameterCode) {
        if (calSrc == null) {
            return "";
        }
        if (isCoReportGas(parameterCode) && calSrc instanceof Number) {
            return ((Number) calSrc).doubleValue() / 1000 + "";
        }
        return String.valueOf(calSrc);
    }

    /**
     * 跨度漂移为相对百分比，不是浓度单位；可解析数值按统一 3 位修约（与机器值同源），非数值文本原样。
     */
    public static String formatSpanDriftPercentDisplay(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String s = raw.trim();
        if (s.endsWith("%")) {
            return s;
        }
        Double parsed = tryParseConcNumber(s);
        if (parsed != null) {
            // 跨度漂移为百分比类指标：按 PERCENT_DECIMALS（1 位）修约，与机器值 percentMachineValue 同源
            return new BigDecimal(Double.toString(parsed)).setScale(PERCENT_DECIMALS, DISPLAY_ROUNDING)
                    .stripTrailingZeros().toPlainString() + " %";
        }
        return s + " %";
    }

    public static List<String> formatFloatListWithConcUnit(List<Float> values, String gasTypeCode) {
        List<String> out = new ArrayList<>();
        if (values == null) {
            return out;
        }
        for (Float f : values) {
            if (f == null) {
                out.add("");
            } else {
                out.add(ReportValue.reading(f.doubleValue(), gasTypeCode).display());
            }
        }
        return out;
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

    /** 报告读数单位词（与 {@link ReportValue#reading} 同一口径）：CO 报表 ppm、其余 ppb。 */
    public static String reportConcUnitKey(String gasTypeCode) {
        return isCoReportGas(gasTypeCode) ? "ppm" : "ppb";
    }

    /**
     * 浓度读数机器值（源值为执行日志原始值）：以源值的十进制串为舍入对象（Number 走 doubleValue
     * 的最短串、数值串直接解析），与展示串同源，HALF_EVEN 平局不因 Float 桥接失真；
     * 不可解析（含 null）落空占位——机器值 null、单位仍由气种决定。
     */
    public static ReportValue concMachineValue(Object v, String gasTypeCode) {
        if (v instanceof Number) {
            return ReportValue.reading(((Number) v).doubleValue(), gasTypeCode);
        }
        if (v instanceof String) {
            Float f = convertToFloat(v);
            if (f != null) {
                return ReportValue.reading(Double.parseDouble(f.toString()), gasTypeCode);
            }
        }
        return ReportValue.empty(reportConcUnitKey(gasTypeCode));
    }

    /**
     * 百分比指标机器值（源值为执行日志原始值）：舍入对象同 {@link #concMachineValue}（十进制串），
     * 单位恒 {@code %}；不可解析落空占位（机器值 null、单位 % 照常）。
     */
    public static ReportValue percentMachineValue(Object v) {
        if (v instanceof Float) {
            // Float 以其最短十进制串为舍入对象（与展示串的 Float 桥一致），不引入 double 二进制展开误差
            return ReportValue.percent(Double.parseDouble(v.toString()));
        }
        if (v instanceof Number) {
            return ReportValue.percent(((Number) v).doubleValue());
        }
        if (v instanceof String) {
            Float f = convertToFloat(v);
            if (f != null) {
                return ReportValue.percent(Double.parseDouble(f.toString()));
            }
        }
        return ReportValue.empty("%");
    }

    /**
     * 报告「标气浓度」机器值（一本账受理定格成对表列）：选取序与基类展示读链
     * {@code ReportGenerator#resolveReportStdGasConcentration} 一致（按传入序取第一条值+单位齐的记录，
     * 档案缺失即没有）。单位键取展示串所用单位词：档案单位为 ppb/ppm 时取该词（与 appendConcUnit
     * 展示口径一致），其余档案单位按气体展示单位落键；档案缺失落 empty(null)（单位随档案缺失为 null）。
     */
    public static ReportValue stdGasMachineValue(String gasTypeCode, QcmRecord... records) {
        if (records != null) {
            for (QcmRecord r : records) {
                if (r == null || r.getGasConcentration() == null || r.getGasConcentrationUnit() == null) {
                    continue;
                }
                String unit = r.getGasConcentrationUnit().trim();
                if (unit.isEmpty()) {
                    continue;
                }
                String lower = unit.toLowerCase(Locale.ROOT);
                String unitKey;
                if (lower.endsWith("ppm")) {
                    unitKey = "ppm";
                } else if (lower.endsWith("ppb")) {
                    unitKey = "ppb";
                } else {
                    unitKey = reportConcUnitKey(gasTypeCode);
                }
                return ReportValue.concentration(r.getGasConcentration().doubleValue(), unitKey);
            }
        }
        return ReportValue.empty(null);
    }

    /** Float 源统一修约：以 {@code Float.toString} 的最短十进制串为舍入对象——不引入 double 二进制展开
     * 误差，HALF_EVEN 平局（如 0.8155 → 0.816）与展示串口径一致。 */
    private static BigDecimal roundFloatSource(Number v) {
        return roundFloatSource(v, DISPLAY_DECIMALS);
    }

    /** 以 Number 的最短十进制串为舍入对象按指定位数修约（Float 桥接不失真）。 */
    private static BigDecimal roundFloatSource(Number v, int decimals) {
        return new BigDecimal(v.toString()).setScale(decimals, DISPLAY_ROUNDING);
    }

    /** 相对标准偏差/平均相对误差展示：百分比类按 {@link #PERCENT_DECIMALS}（1 位）修约后补 {@code %}，与机器值同源；无值为空串。 */
    public static String formatRelativeStandardDeviationPercent(Float rsd) {
        if (rsd == null) {
            return "";
        }
        return roundFloatSource(rsd, PERCENT_DECIMALS).stripTrailingZeros().toPlainString() + " %";
    }

    /** 指标 Map 中按候选 key 顺序取第一个非空值（兼容历史 JSON 字段名）。 */
    public static Object firstNonNullMetric(Map<String, Object> m, String... keys) {
        if (m == null || keys == null) {
            return null;
        }
        for (String k : keys) {
            if (k != null && m.containsKey(k) && m.get(k) != null) {
                return m.get(k);
            }
        }
        return null;
    }

    public static String metricString(Map<String, Object> m, String key) {
        Object v = m == null || key == null ? null : m.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    /** 百分比补尾：数值可解析按百分比位数（{@link #PERCENT_DECIMALS}，与机器值同源）修约，非数值文本原样补 {@code %}。 */
    public static String ensurePercentSuffix(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String s = raw.trim();
        if (s.endsWith("%")) {
            return s;
        }
        Double parsed = tryParseConcNumber(s);
        return (parsed != null ? new BigDecimal(Double.toString(parsed)).setScale(PERCENT_DECIMALS, DISPLAY_ROUNDING)
                .stripTrailingZeros().toPlainString() : s) + " %";
    }

    /** 转换效率展示：百分比类按 {@link #PERCENT_DECIMALS}（1 位）修约后补 {@code %}，与机器值同源；无值为空串。 */
    public static String formatEfficiencyPercent(Float f) {
        if (f == null) {
            return "";
        }
        return roundFloatSource(f, PERCENT_DECIMALS).stripTrailingZeros().toPlainString() + " %";
    }

    /** 从「60 ppb」等字符串中抽出数值部分，便于再统一补单位。 */
    public static String stripNumericConcentration(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String s = raw.trim().replaceAll("[^0-9.Ee+-]", "");
        return s.isEmpty() ? raw.trim() : s;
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
     * 合并各质控记录 execution_log 根级 {@code keyParametersSnapshot}（顺序：先零后跨）；无快照时返回空列表。
     */
    public static List<Map<String, Object>> mergeKeyParameterSnapshotsFromRecords(QcmRecord zero, QcmRecord span) {
        List<Map<String, Object>> merged = new ArrayList<>();
        appendKeySnapshotRows(merged, zero);
        appendKeySnapshotRows(merged, span);
        return merged;
    }

    public static void appendKeySnapshotRows(List<Map<String, Object>> merged, QcmRecord r) {
        if (r == null || r.getExecutionLog() == null || r.getExecutionLog().trim().isEmpty()) {
            return;
        }
        Map<String, Object> root = QualityControlExecutionLogHelper.parseRootMap(r.getExecutionLog());
        Object raw = root.get("keyParametersSnapshot");
        if (!(raw instanceof List)) {
            return;
        }
        for (Object row : (List<?>) raw) {
            if (row instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) row);
                merged.add(copy);
            }
        }
    }

    public static Instant[] firstReadPhaseWindowForKeyParameters(QcmRecord... records) {
        for (QcmRecord r : records) {
            if (r == null) {
                continue;
            }
            Date[] w = QualityControlExecutionLogHelper.resolveReadPhaseWindowForKeyParameters(r.getExecutionLog());
            if (w != null) {
                return new Instant[]{w[0].toInstant(), w[1].toInstant()};
            }
        }
        return null;
    }

    /**
     * 关键参数「检查值」补单位：兼容仅有数值的 execution_log 快照行；并在 {@code tRange} 为空时填入分析仪运行状况参考正常范围。
     * 入口先剔除主浓度行（与本次质控通入标气无关，历史快照残留也不入表）。
     */
    public static void enrichKeyParameterRowsForReport(List<Map<String, Object>> rows, String gasTypeCode) {
        if (rows == null) {
            return;
        }
        LogicDeviceReportSupport.removePrimaryGasConcentrationRows(rows);
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            Object tv = row.get("tValue");
            String val = tv == null ? "" : String.valueOf(tv).trim();
            if (!val.isEmpty() && !keyParamValueLooksLikeHasUnit(val)) {
                Object tNameObj = row.get("tName");
                String suffix = inferKeyParameterUnitSuffix(String.valueOf(tNameObj == null ? "" : tNameObj), gasTypeCode);
                if (!suffix.isEmpty()) {
                    row.put("tValue", val + suffix);
                }
            }
            Object tr = row.get("tRange");
            String trs = tr == null ? "" : String.valueOf(tr).trim();
            if (trs.isEmpty()) {
                Object tNameObj = row.get("tName");
                String nr = AnalyzerOperatingStatusNormalRanges.lookupByParameterCode(
                        gasTypeCode, String.valueOf(tNameObj == null ? "" : tNameObj));
                if (nr != null && !nr.isEmpty()) {
                    row.put("tRange", nr);
                }
            }
        }
    }

    private static boolean keyParamValueLooksLikeHasUnit(String val) {
        String v = val.toLowerCase(Locale.ROOT);
        return v.endsWith("ppm")
                || v.endsWith("ppb")
                || v.endsWith("%")
                || v.contains("l/min")
                || v.contains("m³/h")
                || v.contains("m3/h")
                || v.endsWith("hpa")
                || v.endsWith("kpa")
                || v.endsWith(" pa")
                || v.endsWith("°c")
                || v.endsWith("℃");
    }

    private static String inferKeyParameterUnitSuffix(String name, String gasTypeCode) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        if (name.contains("流量")) {
            return " L/min";
        }
        if (name.contains("压力") || name.contains("气压") || name.contains("样气压力")) {
            return " hPa";
        }
        if (name.contains("温度") || name.contains("机箱") || name.contains("气室")) {
            return " °C";
        }
        if (name.contains("湿度")) {
            return " %";
        }
        if (name.contains("浓度") || name.contains("NO") || name.contains("SO") || name.contains("O₃") || name.contains("O3")
                || name.contains("CO")) {
            return isCoReportGas(gasTypeCode) ? " ppm" : " ppb";
        }
        return "";
    }

    /**
     * 零跨报表备注：仅在不通过时汇总可读原因，不拼接整段 execution_log JSON。
     */
    public static String buildZeroSpanReportRemark(QcmRecord zero, QcmRecord span) {
        List<String> lines = new ArrayList<>();
        if (zero != null && !QualityControlExecutionLogHelper.readIsPass(zero.getExecutionLog())) {
            Map<String, Object> rq = QualityControlExecutionLogHelper.parseRootMap(zero.getExecutionLog());
            String s = QualityControlExecutionLogHelper.remarkSummaryForFailedQC(zero.getExecutionLog(), "零点核查");
            if (s.isEmpty() && !rq.isEmpty()) {
                s = plainEvaluationIfNotJson(zero.getResultEvaluation());
            }
            if (!s.isEmpty()) {
                lines.add(s);
            }
        }
        if (span != null && !QualityControlExecutionLogHelper.readIsPass(span.getExecutionLog())) {
            Map<String, Object> rq = QualityControlExecutionLogHelper.parseRootMap(span.getExecutionLog());
            String s = QualityControlExecutionLogHelper.remarkSummaryForFailedQC(span.getExecutionLog(), "跨度核查");
            if (s.isEmpty() && !rq.isEmpty()) {
                s = plainEvaluationIfNotJson(span.getResultEvaluation());
            }
            if (!s.isEmpty()) {
                lines.add(s);
            }
        }
        return String.join("\n", lines);
    }

    /**
     * 超时取值的备注说明行（仅 outcome == TIMEOUT 追加）：「{读数名}：等待 {t} 秒未达稳定，取 {HH:mm} 均值」。
     * t 由调用方传该记录参数的有效配置值（覆盖值缺省取默认），不读轨迹 elapsedSeconds——轮询节拍使
     * elapsed 落在 [t, t+查询间隔)，展示与断言写死会闪红；实际耗时仍由轨迹 elapsedSeconds 留痕。
     * HH:mm 与报告其它时刻同源（站点业务时区）。TIMEOUT 轨迹必有取值分钟（超时同样完成取值冻结），
     * 分钟缺失即生产侧「值与分钟成对」契约破坏，硬抛不静默跳行。
     */
    static void appendTimeoutRemarkLine(List<String> lines, String readingName, Object trace,
                                        Instant minute, int waitSeconds) {
        if (!traceTimedOut(trace)) {
            return;
        }
        if (minute == null) {
            throw new IllegalStateException("超时轨迹缺少取值分钟（值与分钟应成对冻结）: " + readingName);
        }
        lines.add(readingName + "：等待 " + waitSeconds + " 秒未达稳定，取 "
                + REMARK_MINUTE_FORMATTER.withZone(reportZone()).format(minute) + " 均值");
    }

    /** 稳定度轨迹超时判定：轨迹 Map 的 outcome == TIMEOUT（与稳定结论冻结列同词汇）。 */
    private static boolean traceTimedOut(Object trace) {
        return trace instanceof Map && "TIMEOUT".equals(((Map<?, ?>) trace).get("outcome"));
    }

    /**
     * 列表型读数的超时说明行：轨迹与取值分钟按位对齐（哨兵轮两者同缺位），读数名 k 从 1 起；
     * 单组列表传空组名 → 「读数 k」，多组列表（如转换率四组）传页面行名组前缀（如 {@code [NO]orig}）
     * → 「{组名} 读数 k」，同位超时的各组行才可区分。
     */
    static List<String> readingTimeoutRemarkLines(String groupPrefix, List<?> traces,
                                                  List<Instant> minutes, int waitSeconds) {
        String namePrefix = groupPrefix == null || groupPrefix.isEmpty() ? "" : groupPrefix + " ";
        List<String> lines = new ArrayList<>();
        int size = Math.max(traces == null ? 0 : traces.size(), minutes.size());
        for (int i = 0; i < size; i++) {
            Object trace = traces == null || i >= traces.size() ? null : traces.get(i);
            Instant minute = i < minutes.size() ? minutes.get(i) : null;
            appendTimeoutRemarkLine(lines, namePrefix + "读数 " + (i + 1), trace, minute, waitSeconds);
        }
        return lines;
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

    /** 空关键参数行占位（与历史行为一致：无快照也无设备读数时为空列表）。 */
    public static List<Map<String, Object>> emptyKeyParameters() {
        return Collections.emptyList();
    }
}
