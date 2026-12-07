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
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatFloatListWithConcUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatPpbWithDisplayUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatRelativeStandardDeviationPercent;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.loggedParams;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.logListValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.minuteListFromLog;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.minuteOffsetListAligned;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.percentMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineList;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.readingTimeoutRemarkLines;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.stdGasMachineValue;

/**
 * GenPrecisionReport
 * <p>生成仪器精密度审核记录表</p>
 * @author caohongbo
 * @version 1.0
 */
public class GenPrecisionReport extends ReportGenerator {

    private final EcatCore core;

    private final QcmRecord qcRecord;

    /** 读数取值分钟（与 deviceValues 逐位对齐，哨兵轮缺位 null）与超时说明行（parseRecordToReport 定格）。 */
    private List<Instant> responseMinutes = Collections.emptyList();
    /** 展示 _minute 用的分钟表：与压缩后读数等长逐位对齐（null 读数位连同分钟一起丢弃）；
     * 超时说明行按源位对齐仍用 responseMinutes，两表各事其主不混用。 */
    private List<Instant> responseDisplayMinutes = new ArrayList<>();
    private List<String> timeoutRemarkLines = Collections.emptyList();

    @Getter
    private PrecisionReport report;

    public GenPrecisionReport(EcatCore core, QcmRecord record) {
        this(core, record, null);
    }

    /** AC-C8：传入 generate() 预取的参数级设备缓存（可 null=逐条查询）。 */
    public GenPrecisionReport(EcatCore core, QcmRecord record, Map<String, DeviceBase> devicePrefetch) {
        super(core, devicePrefetch);
        this.core = core;
        this.qcRecord = record;
        report = new PrecisionReport();
        report = parseRecordToReport(record);
        report.setComponent(ReportTypeEnum.PRECISION.getComponent());
        attachReportData(report);
    }

    /**
     * 解析质控记录中的用于报告的数据
     * @param record 质控记录
     * @return report 质控报告
     */
    private PrecisionReport parseRecordToReport(QcmRecord record) {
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
        Float precision = convertToFloat(executionLogMap.get("precision"));
        Float devicesStdGas = convertToFloat(executionLogMap.get("devicesStdGas"));
        report.setDevicesStdGasFromMetrics(devicesStdGas);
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
        report.setRelativeStandardDeviation(precision);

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

        Map<String, Object> instrumentInfo = new HashMap<>();
        instrumentInfo.put("instrument_name_and_no", report.getInstrumentNameAndNo());
        instrumentInfo.put("instrument_name", report.getInstrumentName());
        instrumentInfo.put("instrument_no", report.getInstrumentNo());
        instrumentInfo.put("report_date", report.getReportDate().toString());
        instrumentInfo.put("gas_source_and_no", report.getGasSourceAndNo());
        instrumentInfo.put("gas_source", report.getGasSource());
        instrumentInfo.put("gas_no", report.getGasNo());
        instrumentInfo.put("gas_concentration", appendConcUnit(report.getGasConcentration(), report.getGasType()));
        putMachineValue(instrumentInfo, "gas_concentration", stdGasMachineValue(report.getGasType(), qcRecord));
        boolean pass = qcRecord != null && QualityControlExecutionLogHelper.readIsPass(qcRecord.getExecutionLog());
        instrumentInfo.put("qc_stamp", pass ? "pass" : "fail");
        reportContent.put("instrument_info", instrumentInfo);

        String gasCode = report.getGasType();
        List<Float> resp = report.getInstrumentResponses();
        List<String> concCells = new ArrayList<>();
        if (resp != null) {
            for (int i = 0; i < resp.size(); i++) {
                if (report.getDevicesStdGasFromMetrics() != null) {
                    concCells.add(formatPpbWithDisplayUnit(report.getDevicesStdGasFromMetrics(), gasCode));
                } else {
                    concCells.add(appendConcUnit(report.getGasConcentration(), gasCode));
                }
            }
        }
        reportContent.put("gas_concentrations_input", concCells);
        putMachineList(reportContent, "gas_concentrations_input", concMachineCells(gasCode));
        reportContent.put("instrument_responses", formatFloatListWithConcUnit(resp, gasCode));
        putMachineList(reportContent, "instrument_responses", readingMachineCells(resp, gasCode));
        // 读数取值分钟键：与展示/_num 列表逐位等长（无补空），无分钟位补 null
        reportContent.put("instrument_responses_minute",
                minuteOffsetListAligned(responseDisplayMinutes, resp != null ? resp.size() : 0));
        reportContent.put("relative_standard_deviation", formatRelativeStandardDeviationPercent(report.getRelativeStandardDeviation()));
        putMachineValue(reportContent, "relative_standard_deviation", percentMachineValue(report.getRelativeStandardDeviation()));
        reportContent.put("audit_result", report.getCalibrationResult());
        // 备注只在末尾追加超时取值说明行，既有内容原样保留
        reportContent.put("remark", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }

    /**
     * 标气格机器值列表：与展示格逐一对应、6 格同源——设备标气浓度走
     * {@code ReportValue.reading}（气体展示单位，与展示串单位词一致）；档案浓度走受理定格对
     * （单位键取展示串所用单位词）。resp 为 null 时为空列表（整表空 → _num/_unit 皆 []）。
     */
    private List<ReportValue> concMachineCells(String gasCode) {
        List<ReportValue> machine = new ArrayList<>();
        List<Float> resp = report.getInstrumentResponses();
        if (resp == null) {
            return machine;
        }
        ReportValue perCell = report.getDevicesStdGasFromMetrics() != null
                ? ReportValue.reading(report.getDevicesStdGasFromMetrics(), gasCode)
                : stdGasMachineValue(gasCode, qcRecord);
        for (int i = 0; i < resp.size(); i++) {
            machine.add(perCell);
        }
        return machine;
    }

    /** 响应值机器值列表：逐值走 {@code ReportValue.reading}，与展示串同源同修约；null 入参为空列表。 */
    private static List<ReportValue> readingMachineCells(List<Float> resp, String gasCode) {
        List<ReportValue> machine = new ArrayList<>();
        if (resp == null) {
            return machine;
        }
        for (Float v : resp) {
            machine.add(ReportValue.reading(v, gasCode));
        }
        return machine;
    }
}
