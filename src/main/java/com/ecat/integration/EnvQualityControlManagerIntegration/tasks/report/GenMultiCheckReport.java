package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiPointMeasurement;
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
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineList;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.seriesTimeoutRemarkLines;

/**
 * GenMultiCheckReport
 * <p>生成仪器多点校准记录表</p>
 * <p>数据格单一来源（D43/D47）：表格与曲线全部从装配器产出的 {@link MultiPointMeasurement}
 * 派生（{@code SdkQuantity.display()} 即报告文本）；读数序列按 R3 哨兵压缩渲染
 * （value==null 位跳过，结构保条不变，_minute 同步压缩）。点表缺失的存量记录表格为空
 * （点表是序列的派生面，无点表无序列——存量语义，变化表已列）。</p>
 * @author caohongbo
 * @version 1.0
 */
public class GenMultiCheckReport extends ReportGenerator {

    private final EcatCore core;

    @Getter
    private MultiCheckReport report;

    private final QcmRecord record;

    /** measurement（parseRecordToReport 装配定格，constructReportContent 消费）。 */
    private MultiPointMeasurement measurement;

    /** 超时说明行（parseRecordToReport 定格）：读数各判一次，分钟按源位对齐。 */
    private List<String> timeoutRemarkLines = Collections.emptyList();

    public GenMultiCheckReport(EcatCore core, QcmRecord record) {
        this(core, record, null);
    }

    /** AC-C8：传入 generate() 预取的参数级设备缓存（可 null=逐条查询）。 */
    public GenMultiCheckReport(EcatCore core, QcmRecord record, Map<String, DeviceBase> devicePrefetch) {
        super(core, devicePrefetch);
        this.core = core;
        this.record = record;
        report = new MultiCheckReport();
        report = parseRecordToReport(record);
        report.setComponent(ReportTypeEnum.MULTI.getComponent());
        attachReportData(report);
    }

    /**
     * 解析质控记录中的用于报告的数据
     * @param record 质控记录
     * @return report 质控报告
     */
    private MultiCheckReport parseRecordToReport(QcmRecord record) {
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

        measurement = (MultiPointMeasurement) measurementOf(record);
        // 超时说明行按源位对齐（measurement 保条序列含哨兵位），判据=逐位稳定度结局；等待秒数取受理定格快照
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
        for (MultiPointMeasurement.Point point : measurement.getPoints()) {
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
        for (MultiPointMeasurement.Point point : measurement.getPoints()) {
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
        List<MultiPointMeasurement.Point> points = measurement != null && measurement.getPoints() != null
                ? measurement.getPoints() : Collections.<MultiPointMeasurement.Point>emptyList();
        // 标气浓度行：该点标气量 display()（缺点/缺量如实空格）；读数行：R3 哨兵压缩渲染
        List<String> conc = new ArrayList<>();
        for (MultiPointMeasurement.Point point : points) {
            conc.add(displayText(point != null ? point.getStandardConcentration() : null));
        }
        List<SdkTimedQuantity> readings = new ArrayList<>();
        for (MultiPointMeasurement.Point point : points) {
            readings.add(point != null ? point.getReading() : null);
        }
        List<String> resp = compressedDisplaySeries(readings);
        List<ReportValue> concMachine = new ArrayList<>();
        for (MultiPointMeasurement.Point point : points) {
            SdkQuantity std = point != null ? point.getStandardConcentration() : null;
            concMachine.add(std != null && std.getValue() != null ? ReportValue.of(std)
                    : ReportValue.empty(ReportFormatSupport.reportConcUnitKey(gasCode)));
        }
        List<ReportValue> respMachine = compressedMachineValues(readings);
        int n = Math.max(conc.size(), resp.size());
        if (n == 0) {
            n = 1;
        }
        int totalCols = Math.max(7, n + 1);
        int dataCols = totalCols - 1;
        while (conc.size() < dataCols) {
            conc.add("");
        }
        while (resp.size() < dataCols) {
            resp.add("");
        }
        // 机器值列表与展示列表等长、逐位对应：补空格落 empty(气体展示单位)（_num null、单位照常）
        putMachineList(reportContent, "gas_concentrations_input", padded(concMachine, conc.size(), gasCode));
        putMachineList(reportContent, "instrument_responses", padded(respMachine, resp.size(), gasCode));
        // 读数取值分钟键：与补空后的展示/_num 列表逐位等长，无分钟位补 null
        reportContent.put("instrument_responses_minute", alignedMinutes(readings, resp.size()));
        reportContent.put("table_total_column_count", totalCols);
        reportContent.put("instrument_meta_colspan", Math.max(1, totalCols - 4));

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
        boolean pass = record != null && Boolean.TRUE.equals(record.getIsPass());
        instrumentInfo.put("qc_stamp", pass ? "pass" : "fail");
        reportContent.put("instrument_info", instrumentInfo);

        reportContent.put("gas_concentrations_input", conc);
        reportContent.put("instrument_responses", resp);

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
        reportContent.put("calibration_result", report.getCalibrationResult());
        reportContent.put("audit_result", report.getCalibrationResult());
        // 备注只在末尾追加超时取值说明行，既有内容原样保留
        reportContent.put("remark", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }

    /** 机器值列表补空对齐：不足处落空占位（empty(气体展示单位)，_num null、单位照常）。 */
    private static List<ReportValue> padded(List<ReportValue> values, int size, String gasCode) {
        List<ReportValue> out = new ArrayList<>(values);
        while (out.size() < size) {
            out.add(ReportValue.empty(ReportFormatSupport.reportConcUnitKey(gasCode)));
        }
        return out;
    }

    /** 分钟列表补空对齐：与补空后的展示列表逐位等长，压缩后不足处补 null。 */
    private static List<String> alignedMinutes(List<SdkTimedQuantity> readings, int size) {
        List<String> minutes = new ArrayList<>(compressedMinuteSeries(readings));
        while (minutes.size() < size) {
            minutes.add(null);
        }
        return minutes;
    }
}
