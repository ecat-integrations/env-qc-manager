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
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.concMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.convertToFloat;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.convertToFloatList;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.convertToFloatListCompressingMinutes;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.ensurePercentSuffix;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.firstNonNullMetric;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatEfficiencyPercent;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatFloatListWithConcUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatPpbWithDisplayUnit;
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
 * GenConversionReport
 * <p>生成氮氧化物转换效率测试记录表</p>
 * @author caohongbo
 * @version 1.0
 */
public class GenConversionReport extends ReportGenerator {

    private final EcatCore core;

    private final QcmRecord qcRecord;

    /** 四组读数的取值分钟（各组与 datas 逐位对齐，哨兵轮缺位 null）与超时说明行（parseRecordToReport 定格）。 */
    private List<Instant> origNoMinutes = Collections.emptyList();
    private List<Instant> origNoxMinutes = Collections.emptyList();
    private List<Instant> remNoMinutes = Collections.emptyList();
    private List<Instant> remNoxMinutes = Collections.emptyList();
    /** 展示 _minute 用的分钟表：与压缩后读数等长逐位对齐（null 读数位连同分钟一起丢弃）；
     * 超时说明行按源位对齐仍用上面四组原表，两套各事其主不混用。 */
    private List<Instant> origNoDisplayMinutes = new ArrayList<>();
    private List<Instant> origNoxDisplayMinutes = new ArrayList<>();
    private List<Instant> remNoDisplayMinutes = new ArrayList<>();
    private List<Instant> remNoxDisplayMinutes = new ArrayList<>();
    private List<String> timeoutRemarkLines = Collections.emptyList();

    @Getter
    private ConversionReport report;

    public GenConversionReport(EcatCore core, QcmRecord record) {
        this(core, record, null);
    }

    /** AC-C8：传入 generate() 预取的参数级设备缓存（可 null=逐条查询）。 */
    public GenConversionReport(EcatCore core, QcmRecord record, Map<String, DeviceBase> devicePrefetch) {
        super(core, devicePrefetch);
        this.core = core;
        this.qcRecord = record;
        report = new ConversionReport();
        report = parseRecordToReport(record);
        report.setComponent(ReportTypeEnum.CONVERSION.getComponent());
        attachReportData(report);
    }

    /**
     * 解析质控记录中的用于报告的数据
     * @param record 质控记录
     * @return report 质控报告
     */
    private ConversionReport parseRecordToReport(QcmRecord record) {
        report.setReportDate(ReportFormatSupport.reportDateOf(record.getStartTime())); // 报告日期 默认是质控记录开始时间
        applyReportFilerAndEmptyReviewer(report, record);
        report.setReportNote(record.getResultEvaluation()); // 备注 默认是质控记录结果评价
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

        String concUnitCode = ParameterEnum.NO2.getCode();
        List<String> gasConcentrations = new ArrayList<>(2);
        String noC = resolveReportStdGasConcentration(record);
        String no2C = resolveReportStdGasConcentration(record);
        gasConcentrations.add(noC == null ? "" : appendConcUnit(noC, concUnitCode));
        gasConcentrations.add(no2C == null ? "" : appendConcUnit(no2C, concUnitCode));
        report.setGasConcentration(gasConcentrations);

        String executionLog = record.getExecutionLog();
        Map<String, Object> executionLogMap = QualityControlExecutionLogHelper.metricsForReport(executionLog);

        report.setOrigNo2Datas(convertToFloatList(firstNonNullMetric(executionLogMap, "origNo2Datas", "remNo2Datas")));
        report.setOrigNo2Avg(convertToFloat(firstNonNullMetric(executionLogMap, "origNo2Avg", "remNo2Avg")));
        report.setNo2Efficiency(convertToFloat(firstNonNullMetric(executionLogMap, "no2Efficiency", "efficiency2")));

        // 四组读数与各自分钟同步压缩（中间 null 哨兵位连同其分钟一起丢弃），展示 _minute 不错位
        report.setRemNoDatas(convertToFloatListCompressingMinutes("remNoMinutes",
                firstNonNullMetric(executionLogMap, "remNoDatas"), executionLogMap.get("remNoMinutes"), remNoDisplayMinutes));
        report.setRemNoxDatas(convertToFloatListCompressingMinutes("remNoxMinutes",
                firstNonNullMetric(executionLogMap, "remNoxDatas"), executionLogMap.get("remNoxMinutes"), remNoxDisplayMinutes));
        report.setOrigNoDatas(convertToFloatListCompressingMinutes("origNoMinutes",
                firstNonNullMetric(executionLogMap, "origNoDatas"), executionLogMap.get("origNoMinutes"), origNoDisplayMinutes));
        report.setOrigNoxDatas(convertToFloatListCompressingMinutes("origNoxMinutes",
                firstNonNullMetric(executionLogMap, "origNoxDatas"), executionLogMap.get("origNoxMinutes"), origNoxDisplayMinutes));
        report.setRemNoAvg(convertToFloat(firstNonNullMetric(executionLogMap, "remNoAvg")));
        report.setRemNoxAvg(convertToFloat(firstNonNullMetric(executionLogMap, "remNoxAvg")));
        report.setOrigNoAvg(convertToFloat(firstNonNullMetric(executionLogMap, "origNoAvg")));
        report.setOrigNoxAvg(convertToFloat(firstNonNullMetric(executionLogMap, "origNoxAvg")));
        // 四组取值分钟与各自读数逐位对齐；超时说明行读数名带页面行名组前缀（原 NO/原 NOx/还原 NO/还原 NOx），
        // 同位超时的四组行才可区分；等待秒数取本记录 params 留痕的主段有效配置值（转换率无复测段）
        origNoMinutes = minuteListFromLog("origNoMinutes", executionLogMap.get("origNoMinutes"));
        origNoxMinutes = minuteListFromLog("origNoxMinutes", executionLogMap.get("origNoxMinutes"));
        remNoMinutes = minuteListFromLog("remNoMinutes", executionLogMap.get("remNoMinutes"));
        remNoxMinutes = minuteListFromLog("remNoxMinutes", executionLogMap.get("remNoxMinutes"));
        int waitSeconds = PlanParamValidator.effectiveStableMaxWaitSeconds(loggedParams(executionLog));
        List<String> timeoutLines = new ArrayList<>();
        timeoutLines.addAll(readingTimeoutRemarkLines("[NO]orig",
                logListValue("origNoStabilities", executionLogMap.get("origNoStabilities")),
                origNoMinutes, waitSeconds));
        timeoutLines.addAll(readingTimeoutRemarkLines("[NOx]orig",
                logListValue("origNoxStabilities", executionLogMap.get("origNoxStabilities")),
                origNoxMinutes, waitSeconds));
        timeoutLines.addAll(readingTimeoutRemarkLines("[NO]rem",
                logListValue("remNoStabilities", executionLogMap.get("remNoStabilities")),
                remNoMinutes, waitSeconds));
        timeoutLines.addAll(readingTimeoutRemarkLines("[NOx]rem",
                logListValue("remNoxStabilities", executionLogMap.get("remNoxStabilities")),
                remNoxMinutes, waitSeconds));
        timeoutRemarkLines = timeoutLines;

        Object effObj = firstNonNullMetric(executionLogMap, "efficiency", "conversionEfficiency");
        /* NO 路径转换效率：与入库 execution_log.result 中主字段一致（编排器写入后原样持久化）。 */
        report.setNoEfficiency(effObj == null ? "" : String.valueOf(effObj));
        // 转换效率机器值孪生字段：与展示串赋值同源（同一 execution_log 键），统一 3 位修约
        ReportValue noEfficiencyMachine = percentMachineValue(effObj);
        report.setNoEfficiencyNum(noEfficiencyMachine.getNum());
        report.setNoEfficiencyUnit(noEfficiencyMachine.getUnit());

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

        boolean pass = qcRecord != null && QualityControlExecutionLogHelper.readIsPass(qcRecord.getExecutionLog());
        reportContent.put("is_pass", pass);
        reportContent.put("calibration_result", report.getCalibrationResult());

        String concUnitCode = ParameterEnum.NO2.getCode();

        Map<String, Object> instrumentInfo = new HashMap<>();
        instrumentInfo.put("instrument_name_and_no", report.getInstrumentNameAndNo());
        instrumentInfo.put("instrument_name", report.getInstrumentName());
        instrumentInfo.put("instrument_no", report.getInstrumentNo());
        instrumentInfo.put("report_date", report.getReportDate().toString());
        instrumentInfo.put("gas_source_and_no", report.getGasSourceAndNo());
        instrumentInfo.put("gas_source", report.getGasSource());
        instrumentInfo.put("gas_no", report.getGasNo());
        instrumentInfo.put("qc_stamp", pass ? "pass" : "fail");
        if (report.getGasConcentration() != null && report.getGasConcentration().size() > 1) {
            instrumentInfo.put("no_concentration", report.getGasConcentration().get(0));
            instrumentInfo.put("no2_concentration", report.getGasConcentration().get(1));
        } else if (report.getGasConcentration() != null && report.getGasConcentration().size() > 0) {
            instrumentInfo.put("no_concentration", report.getGasConcentration().get(0));
            instrumentInfo.put("no2_concentration", "");
        } else {
            instrumentInfo.put("no_concentration", "");
            instrumentInfo.put("no2_concentration", "");
        }
        // 标气浓度两键机器值：NO 与 NO₂ 现同源同值，走受理定格档案对；档案缺失 _num/_unit 为 null
        ReportValue stdGasMachine = stdGasMachineValue(concUnitCode, qcRecord);
        instrumentInfo.put("no_concentration_num", stdGasMachine.getNum());
        instrumentInfo.put("no_concentration_unit", stdGasMachine.getUnit());
        instrumentInfo.put("no2_concentration_num", stdGasMachine.getNum());
        instrumentInfo.put("no2_concentration_unit", stdGasMachine.getUnit());
        reportContent.put("instrument_info", instrumentInfo);

        reportContent.put("orig_no2_datas", formatFloatListWithConcUnit(report.getOrigNo2Datas(), concUnitCode));
        putMachineList(reportContent, "orig_no2_datas", readingMachineList(report.getOrigNo2Datas(), concUnitCode));
        reportContent.put("orig_no2_avg", formatSingleConcForReport(report.getOrigNo2Avg(), concUnitCode));
        putMachineValue(reportContent, "orig_no2_avg", concMachineValue(report.getOrigNo2Avg(), concUnitCode));
        reportContent.put("no2_efficiency", formatEfficiencyPercent(report.getNo2Efficiency()));
        putMachineValue(reportContent, "no2_efficiency", percentMachineValue(report.getNo2Efficiency()));

        reportContent.put("rem_no_datas", formatFloatListWithConcUnit(report.getRemNoDatas(), concUnitCode));
        putMachineList(reportContent, "rem_no_datas", readingMachineList(report.getRemNoDatas(), concUnitCode));
        reportContent.put("rem_no_datas_minute",
                minuteOffsetListAligned(remNoDisplayMinutes, cellCount(report.getRemNoDatas())));
        reportContent.put("rem_no_avg", formatSingleConcForReport(report.getRemNoAvg(), concUnitCode));
        putMachineValue(reportContent, "rem_no_avg", concMachineValue(report.getRemNoAvg(), concUnitCode));
        reportContent.put("rem_nox_datas", formatFloatListWithConcUnit(report.getRemNoxDatas(), concUnitCode));
        putMachineList(reportContent, "rem_nox_datas", readingMachineList(report.getRemNoxDatas(), concUnitCode));
        reportContent.put("rem_nox_datas_minute",
                minuteOffsetListAligned(remNoxDisplayMinutes, cellCount(report.getRemNoxDatas())));
        reportContent.put("rem_nox_avg", formatSingleConcForReport(report.getRemNoxAvg(), concUnitCode));
        putMachineValue(reportContent, "rem_nox_avg", concMachineValue(report.getRemNoxAvg(), concUnitCode));
        reportContent.put("orig_no_datas", formatFloatListWithConcUnit(report.getOrigNoDatas(), concUnitCode));
        putMachineList(reportContent, "orig_no_datas", readingMachineList(report.getOrigNoDatas(), concUnitCode));
        // 读数取值分钟键：与展示/_num 列表逐位等长（无补空），无分钟位补 null
        reportContent.put("orig_no_datas_minute",
                minuteOffsetListAligned(origNoDisplayMinutes, cellCount(report.getOrigNoDatas())));
        reportContent.put("orig_no_avg", formatSingleConcForReport(report.getOrigNoAvg(), concUnitCode));
        putMachineValue(reportContent, "orig_no_avg", concMachineValue(report.getOrigNoAvg(), concUnitCode));
        reportContent.put("orig_nox_datas", formatFloatListWithConcUnit(report.getOrigNoxDatas(), concUnitCode));
        putMachineList(reportContent, "orig_nox_datas", readingMachineList(report.getOrigNoxDatas(), concUnitCode));
        reportContent.put("orig_nox_datas_minute",
                minuteOffsetListAligned(origNoxDisplayMinutes, cellCount(report.getOrigNoxDatas())));
        reportContent.put("orig_nox_avg", formatSingleConcForReport(report.getOrigNoxAvg(), concUnitCode));
        putMachineValue(reportContent, "orig_nox_avg", concMachineValue(report.getOrigNoxAvg(), concUnitCode));
        reportContent.put("efficiency", ensurePercentSuffix(report.getNoEfficiency()));
        reportContent.put("efficiency_num", report.getNoEfficiencyNum());
        reportContent.put("efficiency_unit", report.getNoEfficiencyUnit());
        // 备注（结果评价）只在末尾追加超时取值说明行，既有内容原样保留
        reportContent.put("result_evaluation", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }

    /** 列表键长度口径：null 与空列表同义（整表为空 → _minute 为空表，键恒在）。 */
    private static int cellCount(List<Float> values) {
        return values != null ? values.size() : 0;
    }

    private static String formatSingleConcForReport(Float f, String gasTypeCode) {
        if (f == null) {
            return "";
        }
        return formatPpbWithDisplayUnit(f.doubleValue(), gasTypeCode);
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
}
