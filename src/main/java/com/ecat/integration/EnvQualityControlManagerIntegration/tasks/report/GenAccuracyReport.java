package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.PlanParamValidator;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.appendConcUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.appendRemarkLines;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.convertToFloat;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.convertToFloatList;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.convertToFloatListCompressingMinutes;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.DISPLAY_DECIMALS;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.DISPLAY_ROUNDING;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.ensurePercentSuffix;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatFloatListWithConcUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatPpbInterceptForDisplay;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatRelativeStandardDeviationPercent;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.loggedParams;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.logListValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.metricString;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.minuteListFromLog;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.minuteOffsetListAligned;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.percentMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.ppbInterceptReportNumber;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineList;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.readingTimeoutRemarkLines;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.reportConcUnitKey;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.stdGasMachineValue;

/**
 * GenAccuracyReport
 * <p>生成仪器准确度审核记录表</p>
 * @author caohongbo
 * @version 1.0
 */
public class GenAccuracyReport extends ReportGenerator {

    private final EcatCore core;

    private final QcmRecord qcRecord;

    /** 读数取值分钟（与 deviceValues 逐位对齐，哨兵轮缺位 null）与超时说明行（parseRecordToReport 定格）。 */
    private List<Instant> responseMinutes = Collections.emptyList();
    /** 展示 _minute 用的分钟表：与压缩后读数等长逐位对齐（null 读数位连同分钟一起丢弃）；
     * 超时说明行按源位对齐仍用 responseMinutes，两表各事其主不混用。 */
    private List<Instant> responseDisplayMinutes = new ArrayList<>();
    private List<String> timeoutRemarkLines = Collections.emptyList();

    @Getter
    private AccuracyReport report;

    public GenAccuracyReport(EcatCore core, QcmRecord record) {
        this(core, record, null);
    }

    /** AC-C8：传入 generate() 预取的参数级设备缓存（可 null=逐条查询）。 */
    public GenAccuracyReport(EcatCore core, QcmRecord record, Map<String, DeviceBase> devicePrefetch) {
        super(core, devicePrefetch);
        this.core = core;
        this.qcRecord = record;
        report = new AccuracyReport();
        report = parseRecordToReport(record);
        report.setComponent(ReportTypeEnum.ACCURACY.getComponent());
        attachReportData(report);
    }

    /**
     * 解析质控记录中的用于报告的数据
     * @param record 质控记录
     * @return report 质控报告
     */
    private AccuracyReport parseRecordToReport(QcmRecord record) {
        report.setReportDate(ReportFormatSupport.reportDateOf(record.getStartTime()));
        applyReportFilerAndEmptyReviewer(report, record);
        report.setReportNote(record.getResultEvaluation());
        report.setGasType(record.getParameter());
        String param = ParameterEnum.getNameByCode(report.getGasType());
        report.setGasSource(param != null ? param : "");
        if (param != null) {
            applyStandardGasSourceAndNo(report, param, record);
            refreshReportGasSourceAndNoCombined(report);
        }
        DeviceBase device = param != null ? getDeviceInfo(param) : null;
        if (device != null) {
            report.setInstrumentName(device.getName() != null ? device.getName() : "");
            report.setInstrumentNo(device.getSn() != null ? device.getSn() : "");
            report.setInstrumentNameAndNo(
                    (device.getName() != null ? device.getName() : "") + (device.getSn() != null ? device.getSn() : ""));
            report.setReportName(device.getName() + report.getReportName());
        } else {
            report.setInstrumentName("");
            report.setInstrumentNo("");
            report.setInstrumentNameAndNo("");
            report.setReportName(report.getReportName());
        }
        String executionLog = record.getExecutionLog();
        Map<String, Object> executionLogMap = QualityControlExecutionLogHelper.metricsForReport(executionLog);
        report.setFormula("Y = aX + b");
        report.setA(metricString(executionLogMap, "slope"));
        report.setB(metricString(executionLogMap, "intercept"));
        report.setR(metricString(executionLogMap, "correlation"));
        report.setAverageRelativeError(metricString(executionLogMap, "relativeError"));
        // 平均相对误差机器值：与展示串赋值同源（同一 execution_log 键），经统一 3 位修约落孪生字段
        ReportValue relativeErrorMachine = percentMachineValue(executionLogMap.get("relativeError"));
        report.setAverageRelativeErrorNum(relativeErrorMachine.getNum());
        report.setAverageRelativeErrorUnit(relativeErrorMachine.getUnit());

        List<Float> gasConcentrationInput = convertToFloatList(executionLogMap.get("stdValues"));
        report.setGasConcentrationsInput(gasConcentrationInput);
        // 读数与分钟同步压缩（中间 null 哨兵位连同其分钟一起丢弃），展示 _minute 不错位
        List<Float> instrumentResponse = convertToFloatListCompressingMinutes("deviceValueMinutes",
                executionLogMap.get("deviceValues"), executionLogMap.get("deviceValueMinutes"), responseDisplayMinutes);
        report.setInstrumentResponses(instrumentResponse);
        // 超时说明行按源位对齐（轨迹含哨兵 null 轮），分钟用未压缩原表；等待秒数取本记录 params 留痕的有效配置值（单组无组名前缀）
        responseMinutes = minuteListFromLog("deviceValueMinutes", executionLogMap.get("deviceValueMinutes"));
        timeoutRemarkLines = readingTimeoutRemarkLines("",
                logListValue("stabilities", executionLogMap.get("stabilities")),
                responseMinutes,
                PlanParamValidator.effectiveStableMaxWaitSeconds(loggedParams(executionLog)));

        String cylinderConc = param != null ? resolveReportStdGasConcentration(record) : "";
        report.setGasConcentration(cylinderConc);

        boolean pass = QualityControlExecutionLogHelper.readBoolean(executionLogMap, "isPass");
        report.setCalibrationResult(pass ? "合格" : "不合格");

        return report;
    }

    /**
     * 组装报表数据
     * return reportContent 对应到数据库字段 report_content
     */
    @Override
    public Map<String, Object> constructReportContent() {

        Map<String, Object> reportContent = new HashMap<>();
        reportContent.put("title", report.getReportName());
        reportContent.put("component", report.getComponent());
        reportContent.put("report_display_type", report.getReportDisplayType());
        reportContent.put("gas_type", report.getGasType());

        String gasCode = report.getGasType();
        Map<String, Object> instrumentInfo = new HashMap<>();
        instrumentInfo.put("instrument_name_and_no", report.getInstrumentNameAndNo());
        instrumentInfo.put("instrument_name", report.getInstrumentName());
        instrumentInfo.put("instrument_no", report.getInstrumentNo());
        instrumentInfo.put("report_date", report.getReportDate().toString());
        instrumentInfo.put("gas_source_and_no", report.getGasSourceAndNo());
        instrumentInfo.put("gas_source", report.getGasSource());
        instrumentInfo.put("gas_no", report.getGasNo());
        instrumentInfo.put("gas_concentration", appendConcUnit(report.getGasConcentration(), gasCode));
        putMachineValue(instrumentInfo, "gas_concentration", stdGasMachineValue(gasCode, qcRecord));
        boolean pass = qcRecord != null && QualityControlExecutionLogHelper.readIsPass(qcRecord.getExecutionLog());
        instrumentInfo.put("qc_stamp", pass ? "pass" : "fail");
        reportContent.put("instrument_info", instrumentInfo);

        reportContent.put("gas_concentrations_input", formatFloatListWithConcUnit(report.getGasConcentrationsInput(), gasCode));
        putMachineList(reportContent, "gas_concentrations_input", readingMachineList(report.getGasConcentrationsInput(), gasCode));
        reportContent.put("instrument_responses", formatFloatListWithConcUnit(report.getInstrumentResponses(), gasCode));
        putMachineList(reportContent, "instrument_responses", readingMachineList(report.getInstrumentResponses(), gasCode));
        // 读数取值分钟键：与展示/_num 列表逐位等长（无补空），无分钟位补 null
        reportContent.put("instrument_responses_minute", minuteOffsetListAligned(responseDisplayMinutes,
                report.getInstrumentResponses() != null ? report.getInstrumentResponses().size() : 0));

        Map<String, Object> calibrationCurve = new HashMap<>();
        calibrationCurve.put("formula", report.getFormula());
        calibrationCurve.put("a", report.getA());
        calibrationCurve.put("b", formatPpbInterceptForDisplay(report.getB(), gasCode));
        calibrationCurve.put("r", report.getR());
        // 曲线机器键：a/r 无量纲不配单位键；b 与展示串同一换算源（CO 已 ÷1000），单位键随展示口径
        calibrationCurve.put("a_num", parseCurveNumber(report.getA(), com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric.CURVE_SLOPE));
        calibrationCurve.put("b_num", curveInterceptNumber(report.getB(), gasCode));
        calibrationCurve.put("b_unit", reportConcUnitKey(gasCode));
        calibrationCurve.put("r_num", parseCurveNumber(report.getR(), com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric.CURVE_CORRELATION));
        reportContent.put("calibration_curve", calibrationCurve);

        Float relF = convertToFloat(report.getAverageRelativeError());
        String relDisp = relF != null
                ? formatRelativeStandardDeviationPercent(relF)
                : ensurePercentSuffix(report.getAverageRelativeError());
        reportContent.put("average_relative_error", relDisp);
        reportContent.put("average_relative_error_num", report.getAverageRelativeErrorNum());
        reportContent.put("average_relative_error_unit", report.getAverageRelativeErrorUnit());
        reportContent.put("calibration_result", report.getCalibrationResult());
        reportContent.put("audit_result", report.getCalibrationResult());
        // 备注只在末尾追加超时取值说明行，既有内容原样保留
        reportContent.put("remark", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }

    /** 读数列表机器值：逐值走 {@code ReportValue.reading}，与展示串同源同修约；null 入参为空列表。 */
    private static List<ReportValue> readingMachineList(List<Float> values, String gasTypeCode) {
        List<ReportValue> machine = new ArrayList<>();
        if (values == null) {
            return machine;
        }
        for (Float v : values) {
            machine.add(ReportValue.reading(v, gasTypeCode));
        }
        return machine;
    }

    /** 曲线无量纲系数机器值：按指标位数修约（斜率 a 2 位、相关系数 r 3 位——配置源 QcNumericRules），否则 null（不配单位键）。 */
    private static BigDecimal parseCurveNumber(String raw, com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric metric) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(Double.parseDouble(raw.trim()) + "")
                    .setScale(ReportFormatSupport.rules().metricDecimals(metric), DISPLAY_ROUNDING);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 曲线截距 b 机器值：与展示串同一换算源（ppbInterceptReportNumber，CO 已 ÷1000）再按 CURVE_INTERCEPT（3 位）修约。 */
    private static BigDecimal curveInterceptNumber(String raw, String gasTypeCode) {
        Double v = ppbInterceptReportNumber(raw, gasTypeCode);
        return v != null ? new BigDecimal(Double.toString(v))
                .setScale(ReportFormatSupport.rules().metricDecimals(com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric.CURVE_INTERCEPT), DISPLAY_ROUNDING) : null;
    }
}
