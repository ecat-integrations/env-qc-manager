package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AccuracyMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStability;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStandardGas;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTimedQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Getter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.appendRemarkLines;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.bareValueText;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.compressedDisplaySeries;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.compressedMachineValues;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.compressedMinuteSeries;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.displayText;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineNum;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineUnitPercent;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineList;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.seriesTimeoutRemarkLines;

/**
 * GenAccuracyReport
 * <p>生成仪器准确度审核记录表</p>
 * <p>数据格单一来源（D43/D47）：表格/曲线/平均相对误差全部从装配器产出的
 * {@link AccuracyMeasurement} 派生（{@code SdkQuantity.display()} 即报告文本）；读数序列按 R3
 * 哨兵压缩渲染（value==null 位跳过，结构保条不变，_minute 同步压缩）。点表缺失的存量记录
 * 表格为空（点表是序列的派生面——存量语义，变化表已列）。</p>
 * @author caohongbo
 * @version 1.0
 */
public class GenAccuracyReport extends ReportGenerator {

    private final EcatCore core;

    private final QcmRecord qcRecord;

    /** measurement（parseRecordToReport 装配定格，constructReportContent 消费）。 */
    private AccuracyMeasurement measurement;

    /** 超时说明行（parseRecordToReport 定格）。 */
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
        String[] instrument = resolveInstrumentNameAndNo(record, param);
        report.setInstrumentName(instrument[0]);
        report.setInstrumentNo(instrument[1]);
        report.setInstrumentNameAndNo(instrument[0] + instrument[1]);
        report.setReportName(instrument[0] + report.getReportName());
        report.setFormula("Y = aX + b");

        // 受理定格钢瓶快照（SDK 头字段同一装配）
        SdkStandardGas stdGas = standardGasOfFirst(record);
        SdkQuantity gasConc = stdGas != null ? stdGas.getConcentration() : null;
        report.setGasConcentration(displayText(gasConc));
        report.setGasConcentrationNum(machineNum(gasConc));
        report.setGasConcentrationUnit(gasConc != null ? gasConc.getUnitName() : null);

        measurement = (AccuracyMeasurement) measurementOf(record);
        timeoutRemarkLines = seriesTimeoutRemarkLines(record, "", pointStabilities(), sourceMinutes());

        boolean pass = Boolean.TRUE.equals(record.getIsPass());
        report.setCalibrationResult(pass ? "合格" : "不合格");

        return report;
    }

    /** 逐位稳定度面（超时说明行判据，与读数同源同位）。 */
    private List<SdkStability> pointStabilities() {
        List<SdkStability> out = new ArrayList<>();
        if (measurement == null || measurement.getPoints() == null) {
            return out;
        }
        for (AccuracyMeasurement.Point point : measurement.getPoints()) {
            out.add(point != null ? point.getStability() : null);
        }
        return out;
    }

    /** 读数源位分钟表（含哨兵位）：超时说明行按源位对齐轨迹，与压缩展示面各事其主。 */
    private List<Instant> sourceMinutes() {
        List<Instant> out = new ArrayList<>();
        if (measurement == null || measurement.getPoints() == null) {
            return out;
        }
        for (AccuracyMeasurement.Point point : measurement.getPoints()) {
            out.add(point != null && point.getReading() != null ? point.getReading().getMinute() : null);
        }
        return out;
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
        instrumentInfo.put("gas_concentration", report.getGasConcentration());
        instrumentInfo.put("gas_concentration_num", report.getGasConcentrationNum());
        instrumentInfo.put("gas_concentration_unit", report.getGasConcentrationUnit());
        boolean pass = qcRecord != null && Boolean.TRUE.equals(qcRecord.getIsPass());
        instrumentInfo.put("qc_stamp", pass ? "pass" : "fail");
        reportContent.put("instrument_info", instrumentInfo);

        List<AccuracyMeasurement.Point> points = measurement != null && measurement.getPoints() != null
                ? measurement.getPoints() : Collections.<AccuracyMeasurement.Point>emptyList();
        List<String> conc = new ArrayList<>();
        List<SdkTimedQuantity> readings = new ArrayList<>();
        for (AccuracyMeasurement.Point point : points) {
            conc.add(displayText(point != null ? point.getStandardConcentration() : null));
            readings.add(point != null ? point.getReading() : null);
        }
        reportContent.put("gas_concentrations_input", conc);
        putMachineList(reportContent, "gas_concentrations_input", machineList(points));
        reportContent.put("instrument_responses", compressedDisplaySeries(readings));
        putMachineList(reportContent, "instrument_responses", compressedMachineValues(readings));
        // 读数取值分钟键：与展示/_num 列表逐位等长（无补空），无分钟位补 null
        reportContent.put("instrument_responses_minute", compressedMinuteSeries(readings));

        // 拟合曲线量格（R7+展示口径 A 表）：a/b/r 裸值（系数按分析仪口径不带单位，已修约值去尾零），
        // 机器键=量值；机器值键 _num 不变（a/b/r 均不配单位键）
        SdkQuantity slope = measurement != null ? measurement.getSlope() : null;
        SdkQuantity intercept = measurement != null ? measurement.getIntercept() : null;
        SdkQuantity correlation = measurement != null ? measurement.getCorrelation() : null;
        Map<String, Object> calibrationCurve = new HashMap<>();
        calibrationCurve.put("formula", report.getFormula());
        calibrationCurve.put("a", bareValueText(slope));
        calibrationCurve.put("b", bareValueText(intercept));
        calibrationCurve.put("r", bareValueText(correlation));
        calibrationCurve.put("a_num", machineNum(slope));
        calibrationCurve.put("b_num", machineNum(intercept));
        calibrationCurve.put("r_num", machineNum(correlation));
        reportContent.put("calibration_curve", calibrationCurve);

        SdkQuantity relativeError = measurement != null ? measurement.getRelativeError() : null;
        reportContent.put("average_relative_error", displayText(relativeError));
        reportContent.put("average_relative_error_num", machineNum(relativeError));
        reportContent.put("average_relative_error_unit", machineUnitPercent(relativeError));
        reportContent.put("calibration_result", report.getCalibrationResult());
        reportContent.put("audit_result", report.getCalibrationResult());
        // 备注只在末尾追加超时取值说明行，既有内容原样保留
        reportContent.put("remark", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }

    /** 标气浓度行机器值列表：逐点量直取（缺点/缺量落空占位，单位照常）。 */
    private List<ReportValue> machineList(List<AccuracyMeasurement.Point> points) {
        String gasCode = report.getGasType();
        List<ReportValue> machine = new ArrayList<>();
        for (AccuracyMeasurement.Point point : points) {
            SdkQuantity std = point != null ? point.getStandardConcentration() : null;
            machine.add(std != null && std.getValue() != null ? ReportValue.of(std)
                    : ReportValue.empty(ReportFormatSupport.reportConcUnitKey(gasCode)));
        }
        return machine;
    }
}
