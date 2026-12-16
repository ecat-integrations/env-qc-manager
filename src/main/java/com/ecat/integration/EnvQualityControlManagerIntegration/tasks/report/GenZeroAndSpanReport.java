package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.DeviceCoefficientDisplaySupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.PlanParamValidator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ZeroRecordPairingService;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.appendConcUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.appendDriftUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.appendRemarkLines;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.appendTimeoutRemarkLine;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.buildZeroSpanReportRemark;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.concMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.enrichKeyParameterRowsForReport;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.firstReadPhaseWindowForKeyParameters;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.fmtReportTime;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatCalibrationResponse;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatMinuteOffset;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatSpanDriftPercentDisplay;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.isCoReportGas;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.loggedParams;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.mergeKeyParameterSnapshotsFromRecords;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.minuteFromLogValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.pickVerificationValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.percentMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.reportConcUnitKey;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.stdGasMachineValue;

/**
 * GenZeroAndSpanReport
 * <p>生成仪器运行状况检查/校准记录表</p>
 * 生成零点及跨度检测报表：择优后的零点+跨度记录各至多一条，聚为单日单表。
 *
 * @author caohongbo
 * @version 1.0
 */
public class GenZeroAndSpanReport extends ReportGenerator {

    private final EcatCore core;

    private final LocalDate businessDay;

    /**
     * 取值分钟与超时说明数据（parseRecordToReport 解析定格，constructReportContent 只读）：
     * 存量记录无分钟键 = null（报告分钟键恒在、落 null）。
     */
    private Instant zeroDisplayMinute;
    private Instant zeroCalibrationMinute;
    private Instant span80DisplayMinute;
    private Instant span80CalibrationMinute;
    private List<String> timeoutRemarkLines = Collections.emptyList();

    @Getter
    private ZeroAndSpanReport report;

    public static final String FULL_SPAN = "500ppb";
    public static final String FULL_SPAN_CO = "50ppm";

    /**
     * @param businessDay   监管日（与记录 start_time 在同一时区下的日历日一致）
     * @param chosenRecords 择优后的 1～2 条记录（零点、跨度各至多一条）
     */
    public GenZeroAndSpanReport(EcatCore core, LocalDate businessDay, List<QcmRecord> chosenRecords) {
        this(core, businessDay, chosenRecords, null);
    }

    /** AC-C8：传入 generate() 预取的参数级设备缓存（可 null=逐条查询）。 */
    public GenZeroAndSpanReport(EcatCore core, LocalDate businessDay, List<QcmRecord> chosenRecords,
                                Map<String, DeviceBase> devicePrefetch) {
        super(core, devicePrefetch);
        this.core = core;
        this.businessDay = businessDay;
        report = new ZeroAndSpanReport();
        report = parseRecordToReport(chosenRecords);
        report.setComponent(ReportTypeEnum.ZERO_SPAN.getComponent());
        attachReportData(report);
    }

    /**
     * 解析质控记录中的用于报告的数据
     * @param chosenRecords 择优后的记录列表
     * @return report 质控报告
     */
    private ZeroAndSpanReport parseRecordToReport(List<QcmRecord> chosenRecords) {
        QcmRecord zero = null;
        QcmRecord span = null;
        for (QcmRecord r : chosenRecords) {
            // 零/跨识别与配对选择器同口径：按落库码取族，只检查记录（8/9）进对应行
            QualityControlTypeEnum t = QualityControlTypeEnum.fromCode(r.getQualityControlType());
            if (t != null && t.isZeroFamily()) {
                zero = r;
            } else if (t != null && t.isSpanFamily()) {
                span = r;
            }
        }
        QcmRecord anchor = zero != null ? zero : span;
        if (anchor == null) {
            throw new IllegalArgumentException("Zero/span report requires at least one record");
        }

        report.setReportDate(businessDay);
        applyReportFilerAndEmptyReviewer(report, anchor, zero, span);
        report.setGasType(anchor.getParameter());
        String param = ParameterEnum.getNameByCode(report.getGasType());
        if (param == null) {
            logger.warn("Zero/span report: unknown parameter code {}, skip instrument / std gas resolution", report.getGasType());
        }
        report.setGasSource(param != null ? param : "");
        if (param != null) {
            applyStandardGasSourceAndNo(report, param, anchor);
            refreshReportGasSourceAndNoCombined(report);
        }
        DeviceBase device = param != null ? getDeviceInfo(param) : null;
        if (device != null) {
            report.setInstrumentName(device.getName() != null ? device.getName() : "");
            report.setReportName(device.getName() + report.getReportName());
            report.setInstrumentNo(device.getSn() != null ? device.getSn() : "");
            report.setInstrumentNameAndNo(
                    (device.getName() != null ? device.getName() : "") + (device.getSn() != null ? device.getSn() : ""));
        } else {
            report.setInstrumentName("");
            report.setReportName(report.getReportName());
            report.setInstrumentNo("");
            report.setInstrumentNameAndNo("");
        }
        String gasConcentration = param != null ? resolveReportStdGasConcentration(zero, span) : "";
        report.setGasConcentration(gasConcentration);

        if (zero != null) {
            report.setZeroStartTime(fmtTime(zero.getStartTime()));
            report.setZeroEndTime(fmtTime(zero.getEndTime() != null ? zero.getEndTime() : zero.getStartTime()));
            Map<String, Object> executionLogMap = QualityControlExecutionLogHelper.metricsForReport(zero.getExecutionLog());
            applyZeroMetrics(executionLogMap, zero.getParameter());
            boolean zp = QualityControlExecutionLogHelper.readBoolean(executionLogMap, "isPass");
            report.setZeroCalibrationResult(zp ? "合格" : "不合格");
        }
        if (span != null) {
            report.setSpan80StartTime(fmtTime(span.getStartTime()));
            report.setSpan80EndTime(fmtTime(span.getEndTime() != null ? span.getEndTime() : span.getStartTime()));
            Map<String, Object> resultEvaluation = QualityControlExecutionLogHelper.metricsForReport(span.getExecutionLog());
            applySpanMetrics(resultEvaluation, span.getParameter());
            boolean sp = QualityControlExecutionLogHelper.readBoolean(resultEvaluation, "isPass");
            report.setSpanCalibrationResult(sp ? "合格" : "不合格");
        }
        report.setReportNote(buildZeroSpanReportRemark(zero, span));

        Instant kpStart = null;
        Instant kpEnd = null;
        for (QcmRecord r : new QcmRecord[]{zero, span}) {
            if (r == null) {
                continue;
            }
            Instant s = r.getStartTime();
            Instant e = r.getEndTime() != null ? r.getEndTime() : r.getStartTime();
            if (s != null && (kpStart == null || s.isBefore(kpStart))) {
                kpStart = s;
            }
            if (e != null && (kpEnd == null || e.isAfter(kpEnd))) {
                kpEnd = e;
            }
        }
        if (kpStart == null) {
            kpStart = anchor.getStartTime();
        }
        if (kpEnd == null) {
            kpEnd = anchor.getEndTime() != null ? anchor.getEndTime() : anchor.getStartTime();
        }
        Instant[] readWin = firstReadPhaseWindowForKeyParameters(zero, span);
        if (readWin != null) {
            kpStart = readWin[0];
            kpEnd = readWin[1];
        }
        List<Map<String, Object>> keyParameters = mergeKeyParameterSnapshotsFromRecords(zero, span);
        if (keyParameters.isEmpty() && param != null && device != null) {
            keyParameters = queryKeyParameters(kpStart, kpEnd, param, device.getId());
        }
        report.setKeyParameters(keyParameters);
        enrichKeyParameterRowsForReport(report.getKeyParameters(), report.getGasType());
        appendDeviceCoefficientRows(report.getKeyParameters(), zero, span);
        report.setZeroCalibrationValueApplicable(
                zero != null && QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(zero.getExecutionLog()));
        report.setSpanCalibrationValueApplicable(
                span != null && QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(span.getExecutionLog()));
        applyMachineValues(zero, span);
        applyZeroRowShape(zero, span);
        applyReadingMinutes(zero, span);

        return report;
    }

    /**
     * 零点行形态判定（报告顺序规则的呈现面）：跨度记录带漂移公式时，零点行按配对事实呈现——
     * 人工录入显示录入值其余横杠、配对零点已删与只做跨度全横杠、先跨后零照常显示并注明未扣、
     * 正常配对注明所减零点值与来源（零点不合格必注明：零点行展示检查读数、实际减的是复测值，
     * 不注明读者复算对不上）。存量跨度（漂移公式为空）零点行沿现状、无说明。
     * 须在 {@link #applyMachineValues} 之后执行：形态①的录入值直接落零点行机器值。
     */
    private void applyZeroRowShape(QcmRecord zero, QcmRecord span) {
        report.setZeroRowFromRecord(zero != null);
        if (span == null || span.getDriftFormula() == null) {
            return;
        }
        if (ZeroRecordPairingService.SOURCE_MANUAL.equals(span.getZeroResponseSource())) {
            // 形态①人工录入：零点行时间两格/标准浓度/标定值与结论画横杠，显示值与漂移写录入值（机器值同源）；
            // 录入值快照与公式同写、必非空，缺失即数据破坏，同⑤硬抛可定位
            BigDecimal entered = span.getZeroResponsePpb();
            if (entered == null) {
                throw new IllegalStateException("人工录入零点漂移的跨度记录缺少零点漂移快照: spanId=" + span.getId());
            }
            dashZeroRowPlaceholders();
            ReportValue enteredValue = ReportValue.reading(entered.doubleValue(), report.getGasType());
            report.setZeroDisplayResponse(enteredValue.display());
            report.setZeroDisplayResponseNum(enteredValue.getNum());
            report.setZeroDisplayResponseUnit(enteredValue.getUnit());
            report.setZeroDriftResult(enteredValue.display());
            report.setZeroDriftResultNum(enteredValue.getNum());
            report.setZeroDriftResultUnit(enteredValue.getUnit());
            report.setSpanZeroNote("零点漂移为人工录入");
        } else if (zero == null && span.getZeroRecordId() != null) {
            // 形态②配对零点已删：五格与结论全横杠（快照不回退另找零点）
            dashZeroRowPlaceholders();
            report.setSpanZeroNote("配对的零点记录已删除");
        } else if (zero == null) {
            // 形态③只做跨度：执行时未配到零点，漂移未减零点
            dashZeroRowPlaceholders();
            report.setSpanZeroNote("未配对零点记录，跨度漂移未减零点");
        } else if (zero.getStartTime() != null && span.getStartTime() != null
                && zero.getStartTime().isAfter(span.getStartTime())) {
            // 形态④先跨后零：零点行照常取零点记录，仅注明顺序
            report.setSpanZeroNote("先执行跨度后零点，跨度漂移未扣零点漂移");
        } else if (ZeroRecordPairingService.DRIFT_FORMULA_SPAN_MINUS_ZERO.equals(span.getDriftFormula())) {
            // 形态⑤正常配对：所减零点值只认跨度行完成时冻结的快照——快照列的意义就是零点记录被改/被删
            // 也不丢，保证「判定与报告是同一个数」；SPAN_MINUS_ZERO 必带快照，缺失即数据破坏，
            // 硬抛不重算（重算可能不是 composer 实际所减的数）
            BigDecimal snapshot = span.getZeroResponsePpb();
            if (snapshot == null) {
                throw new IllegalStateException("减过零点漂移的跨度记录缺少零点漂移快照: spanId=" + span.getId());
            }
            boolean calibrated = QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(zero.getExecutionLog());
            String source = calibrated ? "配对记录的校准后复测值" : "配对记录的检查读数";
            String note = "已减零点漂移 "
                    + ReportValue.reading(snapshot.doubleValue(), report.getGasType()).display()
                    + "（来源：" + source + "）";
            if (!QualityControlExecutionLogHelper.readIsPass(zero.getExecutionLog())) {
                note += "\n零点检查不合格";
            }
            report.setSpanZeroNote(note);
        } else {
            // SPAN_ONLY 跨度被报告按时间配到前零：跨度自身未配对、漂移未减零点，零点行照常显示
            report.setSpanZeroNote("未配对零点记录，跨度漂移未减零点");
        }
    }

    /**
     * 零点行占位：时间两格与结论置横杠（这三格直读模型字段）；标准浓度/显示值/标定值/漂移的横杠
     * 由 {@link #constructReportContent} 按占位形态落键——那几格经单位拼附，不能把横杠写进模型字段。
     */
    private void dashZeroRowPlaceholders() {
        report.setZeroStartTime("—");
        report.setZeroEndTime("—");
        report.setZeroCalibrationResult("—");
    }

    /**
     * 关键参数表末尾追加设备系数行（分析仪自身斜率/截距快照，非浓度——不修约、不加单位、无参考范围，
     * 快照没有该值显示「无」）。必须追加在 {@code enrichKeyParameterRowsForReport} 之后：enrich 按
     * 行名关键字补单位，系数行名含「NO」会被错贴 ppb。零点与跨度两条记录都有系数时行名加「零点·」
     * 「跨度·」前缀；多通道（如 NOx 的 NO/NOX）行名加通道前缀。
     */
    private void appendDeviceCoefficientRows(List<Map<String, Object>> rows, QcmRecord zero, QcmRecord span) {
        List<Map<String, Object>> zeroCoeffs = parseDeviceCoeffs(zero);
        List<Map<String, Object>> spanCoeffs = parseDeviceCoeffs(span);
        if (zeroCoeffs.isEmpty() && spanCoeffs.isEmpty()) {
            return;
        }
        boolean bothSides = !zeroCoeffs.isEmpty() && !spanCoeffs.isEmpty();
        appendCoeffChannelRows(rows, zeroCoeffs, bothSides ? "零点·" : "");
        appendCoeffChannelRows(rows, spanCoeffs, bothSides ? "跨度·" : "");
    }

    private void appendCoeffChannelRows(List<Map<String, Object>> rows, List<Map<String, Object>> coeffs,
                                        String sidePrefix) {
        boolean multiChannel = coeffs.size() > 1;
        for (Map<String, Object> coeff : coeffs) {
            String channel = coeff.get("channel") != null ? String.valueOf(coeff.get("channel")) : "";
            String channelPrefix = multiChannel && !channel.isEmpty() ? channel + "·" : "";
            rows.add(deviceCoefficientValueRow(sidePrefix + channelPrefix + "校准前斜率", coeff.get("slopeBefore")));
            rows.add(deviceCoefficientValueRow(sidePrefix + channelPrefix + "校准前截距", coeff.get("interceptBefore")));
            rows.add(deviceCoefficientValueRow(sidePrefix + channelPrefix + "校准后斜率", coeff.get("slopeAfter"),
                    coeff.get("slopeBefore")));
            rows.add(deviceCoefficientValueRow(sidePrefix + channelPrefix + "校准后截距", coeff.get("interceptAfter"),
                    coeff.get("interceptBefore")));
        }
    }

    /** 系数行沿关键参数行形状 {tName, tValue, tRange}；值取最短十进制串（系数非浓度，不修约不加单位）。 */
    private Map<String, Object> deviceCoefficientValueRow(String name, Object value) {
        return deviceCoefficientValueRow(name, value, null);
    }

    /**
     * 带参照值的系数行：校准后有值且与校准前数值相等（{@code BigDecimal.compareTo}，不走包装类
     * equals/==）→「数值（未修改）」——校准后系数与前值相同说明仪器系数未被改动，标注让读者
     * 不把同值误读成漏报；不等只显示值；无值（含参照缺失）维持「无」。
     */
    private Map<String, Object> deviceCoefficientValueRow(String name, Object value, Object referenceValue) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("tName", name);
        row.put("tValue", coefficientDisplayValue(value, referenceValue));
        row.put("tRange", "");
        return row;
    }

    private static String coefficientDisplayValue(Object value, Object referenceValue) {
        if (value == null) {
            return "无";
        }
        String shortest = BigDecimal.valueOf(((Number) value).doubleValue()).stripTrailingZeros().toPlainString();
        if (referenceValue != null && coefficientEquals(value, referenceValue)) {
            return shortest + "（未修改）";
        }
        return shortest;
    }

    /** 系数数值等值比较：经 double 统一口径后按 BigDecimal 数值比（1.0 与 1.00 同值）。 */
    private static boolean coefficientEquals(Object value, Object referenceValue) {
        return BigDecimal.valueOf(((Number) value).doubleValue())
                .compareTo(BigDecimal.valueOf(((Number) referenceValue).doubleValue())) == 0;
    }

    /**
     * device_coeffs 快照解析（含只检查记录的校准后系数展示推导）：NULL 列与空白都算「没有系数」
     * 不出行；畸形 JSON 硬抛不猜。推导规则唯一面在 {@link DeviceCoefficientDisplaySupport}，
     * 详情读出与报告共用，不各写一套。
     */
    private static List<Map<String, Object>> parseDeviceCoeffs(QcmRecord record) {
        return DeviceCoefficientDisplaySupport.forDisplay(record);
    }

    /**
     * 机器值落模型（与既有展示串赋值同源）：源值读 execution_log 原始键与钢瓶档案成对表列，
     * 经 ReportValue 工厂统一修约，供报告 JSON 的 _num/_unit 兄弟键读取；不读展示串字段。
     * 无记录的行与「不适用/无复测值」的标定值列按契约落空占位（机器值 null、单位照常）。
     */
    private void applyMachineValues(QcmRecord zero, QcmRecord span) {
        String gasCode = report.getGasType();
        ReportValue gasMachine = stdGasMachineValue(gasCode, zero, span);
        report.setGasConcentrationNum(gasMachine.getNum());
        report.setGasConcentrationUnit(gasMachine.getUnit());

        Map<String, Object> zeroMetrics = zero != null
                ? QualityControlExecutionLogHelper.metricsForReport(zero.getExecutionLog())
                : Collections.emptyMap();
        ReportValue zeroStdMachine = concMachineValue(zeroMetrics.get("stdValue"), gasCode);
        report.setZeroStandardConcentrationNum(zeroStdMachine.getNum());
        report.setZeroStandardConcentrationUnit(zeroStdMachine.getUnit());
        ReportValue zeroDisplayMachine = concMachineValue(zeroMetrics.get("deviceValue"), gasCode);
        report.setZeroDisplayResponseNum(zeroDisplayMachine.getNum());
        report.setZeroDisplayResponseUnit(zeroDisplayMachine.getUnit());
        ReportValue zeroCalMachine = report.isZeroCalibrationValueApplicable()
                ? concMachineValue(pickVerificationValue(zeroMetrics), gasCode)
                : ReportValue.empty(reportConcUnitKey(gasCode));
        report.setZeroCalibrationResponseNum(zeroCalMachine.getNum());
        report.setZeroCalibrationResponseUnit(zeroCalMachine.getUnit());
        ReportValue zeroDriftMachine = concMachineValue(zeroMetrics.get("resultValue"), gasCode);
        report.setZeroDriftResultNum(zeroDriftMachine.getNum());
        report.setZeroDriftResultUnit(zeroDriftMachine.getUnit());

        Map<String, Object> spanMetrics = span != null
                ? QualityControlExecutionLogHelper.metricsForReport(span.getExecutionLog())
                : Collections.emptyMap();
        ReportValue spanStdMachine = concMachineValue(spanMetrics.get("stdValue"), gasCode);
        report.setSpan80StandardConcentrationNum(spanStdMachine.getNum());
        report.setSpan80StandardConcentrationUnit(spanStdMachine.getUnit());
        ReportValue spanDisplayMachine = concMachineValue(spanMetrics.get("deviceValue"), gasCode);
        report.setSpan80DisplayResponseNum(spanDisplayMachine.getNum());
        report.setSpan80DisplayResponseUnit(spanDisplayMachine.getUnit());
        ReportValue spanCalMachine = report.isSpanCalibrationValueApplicable()
                ? concMachineValue(pickVerificationValue(spanMetrics), gasCode)
                : ReportValue.empty(reportConcUnitKey(gasCode));
        report.setSpan80CalibrationResponseNum(spanCalMachine.getNum());
        report.setSpan80CalibrationResponseUnit(spanCalMachine.getUnit());
        ReportValue spanDriftMachine = percentMachineValue(spanMetrics.get("resultValue"));
        report.setSpan80DriftResultNum(spanDriftMachine.getNum());
        report.setSpan80DriftResultUnit(spanDriftMachine.getUnit());
    }

    private String fmtTime(Instant d) {
        return fmtReportTime(d);
    }

    /**
     * 取值分钟与超时说明的定格：分钟读 execution_log 判定键（键缺失 = 存量或无数据 → 报告键落 null）；
     * 复测分钟仅在该侧标定值适用时取（与标定值机器值同一适用口径）。超时说明行按轨迹 outcome 生成，
     * 等待秒数取各记录 params 留痕的有效配置值（检查读数用主段、复测读数用复测段）。
     * 须在 {@link #applyMachineValues} 之后执行：标定值适用标记已定格。
     */
    private void applyReadingMinutes(QcmRecord zero, QcmRecord span) {
        // 字段初值为不可变空表（无记录实例沿用），进入解析即换可变表承载超时说明行
        timeoutRemarkLines = new ArrayList<>();
        if (zero != null) {
            Map<String, Object> metrics = QualityControlExecutionLogHelper.metricsForReport(zero.getExecutionLog());
            zeroDisplayMinute = minuteFromLogValue("deviceValueMinute", metrics.get("deviceValueMinute"));
            // 复测分钟只解析一次：字段赋值（按适用口径）与复测超时说明行共用同一 Instant
            Instant zeroVerificationMinute =
                    minuteFromLogValue("verificationMinute", metrics.get("verificationMinute"));
            if (report.isZeroCalibrationValueApplicable()) {
                zeroCalibrationMinute = zeroVerificationMinute;
            }
            collectTimeoutRemarkLines(zero, metrics, zeroDisplayMinute, zeroVerificationMinute, "零点");
        }
        if (span != null) {
            Map<String, Object> metrics = QualityControlExecutionLogHelper.metricsForReport(span.getExecutionLog());
            span80DisplayMinute = minuteFromLogValue("deviceValueMinute", metrics.get("deviceValueMinute"));
            Instant spanVerificationMinute =
                    minuteFromLogValue("verificationMinute", metrics.get("verificationMinute"));
            if (report.isSpanCalibrationValueApplicable()) {
                span80CalibrationMinute = spanVerificationMinute;
            }
            collectTimeoutRemarkLines(span, metrics, span80DisplayMinute, spanVerificationMinute, "跨度");
        }
    }

    /** 单条记录的超时说明行：检查读数与复测读数各判一次（分钟复用已解析的 Instant），等待秒数分别取主段/复测段有效配置值。 */
    private void collectTimeoutRemarkLines(QcmRecord record, Map<String, Object> metrics,
                                           Instant deviceMinute, Instant verificationMinute, String readingName) {
        Map<String, Object> params = loggedParams(record.getExecutionLog());
        appendTimeoutRemarkLine(timeoutRemarkLines, readingName, metrics.get("deviceStability"),
                deviceMinute, PlanParamValidator.effectiveStableMaxWaitSeconds(params));
        appendTimeoutRemarkLine(timeoutRemarkLines, readingName, metrics.get("verificationStability"),
                verificationMinute, PlanParamValidator.effectiveVerificationMaxWaitSeconds(params));
    }

    /** 分钟键落 JSON：无分钟落 null（键恒在）；有分钟经 {@link #formatMinuteOffset} 产出带偏移串。 */
    private static String minuteOffsetOrNull(Instant minute) {
        return minute != null ? formatMinuteOffset(minute) : null;
    }

    private void applyZeroMetrics(Map<String, Object> executionLogMap, String parameterCode) {
        if (executionLogMap == null || executionLogMap.isEmpty()) {
            return;
        }
        Object calSrc = pickVerificationValue(executionLogMap);
        if (isCoReportGas(parameterCode)) {
            try {
                report.setZeroStandardConcentration(((Number) executionLogMap.get("stdValue")).doubleValue() / 1000 + "");
                report.setZeroDisplayResponse(((Number) executionLogMap.get("deviceValue")).doubleValue() / 1000 + "");
                report.setZeroCalibrationResponse(formatCalibrationResponse(calSrc, parameterCode));
                report.setZeroDriftResult(((Number) executionLogMap.get("resultValue")).doubleValue() / 1000 + "");
            } catch (Exception e) {
                report.setZeroStandardConcentration(String.valueOf(executionLogMap.get("stdValue")));
                report.setZeroDisplayResponse(String.valueOf(executionLogMap.get("deviceValue")));
                report.setZeroCalibrationResponse(formatCalibrationResponse(calSrc, parameterCode));
                report.setZeroDriftResult(String.valueOf(executionLogMap.get("resultValue")));
            }
        } else {
            report.setZeroStandardConcentration(String.valueOf(executionLogMap.get("stdValue")));
            report.setZeroDisplayResponse(String.valueOf(executionLogMap.get("deviceValue")));
            report.setZeroCalibrationResponse(formatCalibrationResponse(calSrc, parameterCode));
            report.setZeroDriftResult(String.valueOf(executionLogMap.get("resultValue")));
        }
    }

    private void applySpanMetrics(Map<String, Object> resultEvaluation, String parameterCode) {
        if (resultEvaluation == null || resultEvaluation.isEmpty()) {
            return;
        }
        report.setSpan80DriftResult(String.valueOf(resultEvaluation.get("resultValue")));
        Object calSrc = pickVerificationValue(resultEvaluation);
        if (isCoReportGas(parameterCode)) {
            try {
                report.setSpan80StandardConcentration(((Number) resultEvaluation.get("stdValue")).doubleValue() / 1000 + "");
                report.setSpan80DisplayResponse(((Number) resultEvaluation.get("deviceValue")).doubleValue() / 1000 + "");
                report.setSpan80CalibrationResponse(formatCalibrationResponse(calSrc, parameterCode));
            } catch (Exception e) {
                report.setSpan80StandardConcentration(String.valueOf(resultEvaluation.get("stdValue")));
                report.setSpan80DisplayResponse(String.valueOf(resultEvaluation.get("deviceValue")));
                report.setSpan80CalibrationResponse(formatCalibrationResponse(calSrc, parameterCode));
            }
        } else {
            report.setSpan80StandardConcentration(String.valueOf(resultEvaluation.get("stdValue")));
            report.setSpan80DisplayResponse(String.valueOf(resultEvaluation.get("deviceValue")));
            report.setSpan80CalibrationResponse(formatCalibrationResponse(calSrc, parameterCode));
        }
    }

    /**
     * 组装报表数据
     * return reportContent 对应到数据库字段 report_content
     */
    @Override
    public Map<String, Object> constructReportContent() {

        Map<String, Object> reportContent = new HashMap<>();

        // 标题
        reportContent.put("title", report.getReportName());
        reportContent.put("component", report.getComponent());
        reportContent.put("report_display_type", report.getReportDisplayType());
        reportContent.put("gas_type", report.getGasType());

        Map<String, Object> instrumentInfo = new HashMap<>();
        // 设备名称及编号
        instrumentInfo.put("instrument_name_and_no", report.getInstrumentNameAndNo());
        instrumentInfo.put("instrument_name", report.getInstrumentName());
        instrumentInfo.put("instrument_no", report.getInstrumentNo());
        // 校准日期
        LocalDate reportDate = report.getReportDate();
        instrumentInfo.put("report_date", reportDate != null ? reportDate.toString() : "");
        // 标气来源及编号
        instrumentInfo.put("gas_source_and_no", report.getGasSourceAndNo());
        instrumentInfo.put("gas_source", report.getGasSource());
        instrumentInfo.put("gas_no", report.getGasNo());
        // 标气浓度
        instrumentInfo.put("gas_concentration", appendConcUnit(report.getGasConcentration(), report.getGasType()));
        instrumentInfo.put("gas_concentration_num", report.getGasConcentrationNum());
        instrumentInfo.put("gas_concentration_unit", report.getGasConcentrationUnit());
        boolean hasSpan = report.getSpan80StartTime() != null && !report.getSpan80StartTime().trim().isEmpty();
        boolean passOverall = true;
        if (report.isZeroRowFromRecord()) {
            // 合格章只计有结论的一侧：零点行占位形态（人工录入/已删/只做跨度）不参与 overall
            passOverall &= "合格".equals(report.getZeroCalibrationResult());
        }
        if (hasSpan) {
            passOverall &= "合格".equals(report.getSpanCalibrationResult());
        }
        instrumentInfo.put("qc_stamp", passOverall ? "pass" : "fail");
        reportContent.put("instrument_info", instrumentInfo);
        // 零点和跨度结果
        List<Map<String, Object>> calibrationPoints = new ArrayList<>();
        final boolean zeroApplicable = report.isZeroCalibrationValueApplicable();
        final boolean spanApplicable = report.isSpanCalibrationValueApplicable();
        // 零点行占位形态（人工录入/已删/只做跨度）：无真实零点记录且带新公式说明；存量单边报告说明为空、沿现状空串
        final boolean zeroPlaceholder = !report.isZeroRowFromRecord() && !report.getSpanZeroNote().isEmpty();
        calibrationPoints.add(
                new LinkedHashMap<String, Object>() {{
                    put("point_name", "零点");
                    put("start_time", report.getZeroStartTime());
                    put("end_time", report.getZeroEndTime());
                    put("standard_concentration", zeroPlaceholder ? "—"
                            : appendConcUnit(report.getZeroStandardConcentration(), report.getGasType()));
                    put("standard_concentration_num", report.getZeroStandardConcentrationNum());
                    put("standard_concentration_unit", report.getZeroStandardConcentrationUnit());
                    put("display_value", zeroPlaceholder && report.getZeroDisplayResponseNum() == null ? "—"
                            : appendConcUnit(report.getZeroDisplayResponse(), report.getGasType()));
                    put("display_value_num", report.getZeroDisplayResponseNum());
                    put("display_value_unit", report.getZeroDisplayResponseUnit());
                    put("calibration_value", zeroPlaceholder ? "—"
                            : (zeroApplicable
                            ? appendConcUnit(report.getZeroCalibrationResponse(), report.getGasType()) : ""));
                    put("calibration_value_num", zeroPlaceholder ? null : report.getZeroCalibrationResponseNum());
                    put("calibration_value_unit", report.getZeroCalibrationResponseUnit());
                    // 取值分钟键（与读数成对可追溯）：无复测/存量记录落 null，键恒在
                    put("display_value_minute", minuteOffsetOrNull(zeroDisplayMinute));
                    put("calibration_value_minute", minuteOffsetOrNull(zeroCalibrationMinute));
                }}
        );
        calibrationPoints.add(
                new LinkedHashMap<String, Object>() {{
                    put("point_name", "满量程的80%");
                    put("start_time", report.getSpan80StartTime());
                    put("end_time", report.getSpan80EndTime());
                    put("standard_concentration", appendConcUnit(report.getSpan80StandardConcentration(), report.getGasType()));
                    put("standard_concentration_num", report.getSpan80StandardConcentrationNum());
                    put("standard_concentration_unit", report.getSpan80StandardConcentrationUnit());
                    put("display_value", appendConcUnit(report.getSpan80DisplayResponse(), report.getGasType()));
                    put("display_value_num", report.getSpan80DisplayResponseNum());
                    put("display_value_unit", report.getSpan80DisplayResponseUnit());
                    put("calibration_value", spanApplicable
                            ? appendConcUnit(report.getSpan80CalibrationResponse(), report.getGasType()) : "");
                    put("calibration_value_num", report.getSpan80CalibrationResponseNum());
                    put("calibration_value_unit", report.getSpan80CalibrationResponseUnit());
                    put("display_value_minute", minuteOffsetOrNull(span80DisplayMinute));
                    put("calibration_value_minute", minuteOffsetOrNull(span80CalibrationMinute));
                }}
        );
        reportContent.put("calibration_points", calibrationPoints);
        String gasCode = report.getGasType();
        String fullSpan = isCoReportGas(gasCode) ? FULL_SPAN_CO : FULL_SPAN;
        reportContent.put("full_span", fullSpan);
        // 满量程机器值：与展示串常量（500ppb / 50ppm）同源，同处三元产出
        ReportValue fullSpanMachine = isCoReportGas(gasCode)
                ? ReportValue.concentration(50, "ppm") : ReportValue.concentration(500, "ppb");
        putMachineValue(reportContent, "full_span", fullSpanMachine);
        String driftUnit = isCoReportGas(gasCode) ? " ppm" : " ppb";
        reportContent.put("zero_drift_result", zeroPlaceholder && report.getZeroDriftResultNum() == null
                ? "—" : appendDriftUnit(report.getZeroDriftResult(), driftUnit));
        reportContent.put("zero_drift_result_num", report.getZeroDriftResultNum());
        reportContent.put("zero_drift_result_unit", report.getZeroDriftResultUnit());
        reportContent.put("span_80_drift_result", formatSpanDriftPercentDisplay(report.getSpan80DriftResult()));
        reportContent.put("span_80_drift_result_num", report.getSpan80DriftResultNum());
        reportContent.put("span_80_drift_result_unit", report.getSpan80DriftResultUnit());
        reportContent.put("key_parameters", report.getKeyParameters());
        reportContent.put("span_calibration_result", report.getSpanCalibrationResult());
        reportContent.put("zero_calibration_result", report.getZeroCalibrationResult());
        // 备注只在末尾追加超时取值说明行，既有内容（不通过原因汇总）原样保留
        reportContent.put("remark", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("span_zero_note", report.getSpanZeroNote());
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }
}
