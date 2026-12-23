package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.PrecisionMeasurement;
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
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.compressedDisplaySeries;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.compressedMachineValues;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.compressedMinuteSeries;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.displayText;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineNum;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineUnitPercent;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineList;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.seriesTimeoutRemarkLines;

/**
 * GenPrecisionReport
 * <p>生成仪器精密度审核记录表</p>
 * <p>数据格单一来源（D43/D47）：读数/RSD 全部从装配器产出的 {@link PrecisionMeasurement}
 * 派生（{@code SdkQuantity.display()} 即报告文本）；读数序列按 R3 哨兵压缩渲染。
 * 逐轮标气格取轮标气量（判定键 deviceStdGas，装配面已取其为唯一事实源）；
 * 轮序列无法定格（存量快照与轨迹皆缺/轮数与读数不符）时标气格回落受理定格钢瓶快照、
 * 读数表为空（存量语义，变化表已列）。</p>
 * @author caohongbo
 * @version 1.0
 */
public class GenPrecisionReport extends ReportGenerator {

    private final EcatCore core;

    private final QcmRecord qcRecord;

    /** measurement（parseRecordToReport 装配定格，constructReportContent 消费）。 */
    private PrecisionMeasurement measurement;

    /** 超时说明行（parseRecordToReport 定格）。 */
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
        String[] instrument = resolveInstrumentNameAndNo(record, param);
        report.setInstrumentName(instrument[0]);
        report.setInstrumentNo(instrument[1]);
        report.setInstrumentNameAndNo(instrument[0] + instrument[1]);
        report.setReportName(instrument[0] + report.getReportName());

        // 受理定格钢瓶快照（SDK 头字段同一装配）
        SdkStandardGas stdGas = standardGasOfFirst(record);
        SdkQuantity gasConc = stdGas != null ? stdGas.getConcentration() : null;
        report.setGasConcentration(displayText(gasConc));
        report.setGasConcentrationNum(machineNum(gasConc));
        report.setGasConcentrationUnit(gasConc != null ? gasConc.getUnitName() : null);

        measurement = (PrecisionMeasurement) measurementOf(record);
        timeoutRemarkLines = seriesTimeoutRemarkLines(record, "", roundStabilities(), sourceMinutes());

        boolean pass = Boolean.TRUE.equals(record.getIsPass());
        report.setCalibrationResult(pass ? "合格" : "不合格");

        return report;
    }

    /**
     * 轮读数拍平（轮序即读数序，composer 每轮恰一条）；轮数不可定（rounds 为 null）时渲染
     * 结构的平铺读数面（L2「内容不丢」兜底在报告面兑现，无轮结构如实无轮）。
     */
    private List<SdkTimedQuantity> roundReadings() {
        if (measurement == null) {
            return new ArrayList<>();
        }
        if (measurement.getRounds() == null || measurement.getRounds().isEmpty()) {
            return measurement.getReadings() != null
                    ? new ArrayList<>(measurement.getReadings()) : new ArrayList<>();
        }
        List<SdkTimedQuantity> out = new ArrayList<>();
        for (PrecisionMeasurement.Round round : measurement.getRounds()) {
            if (round != null && round.getReadings() != null) {
                out.addAll(round.getReadings());
            }
        }
        return out;
    }

    /** 逐轮稳定度面（超时说明行判据，与读数同源同位）。 */
    private List<SdkStability> roundStabilities() {
        List<SdkStability> out = new ArrayList<>();
        if (measurement == null || measurement.getRounds() == null) {
            return out;
        }
        for (PrecisionMeasurement.Round round : measurement.getRounds()) {
            out.add(round != null ? round.getStability() : null);
        }
        return out;
    }

    /** 读数源位分钟表（含哨兵位）：超时说明行按源位对齐轨迹，与压缩展示面各事其主。 */
    private List<Instant> sourceMinutes() {
        List<Instant> out = new ArrayList<>();
        for (SdkTimedQuantity reading : roundReadings()) {
            out.add(reading != null ? reading.getMinute() : null);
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

        String gasCode = report.getGasType();
        List<SdkTimedQuantity> readings = roundReadings();
        List<String> resp = compressedDisplaySeries(readings);
        // 标气格：逐轮标气量（每轮同一标气，取首轮；判定键唯一事实源在装配面）；
        // 轮序列缺失时回落受理定格钢瓶快照（存量语义，注释保留）
        SdkQuantity roundStdGas = firstRoundStandardConcentration();
        SdkQuantity perCell = roundStdGas != null ? roundStdGas : headerStandardGasQuantity();
        List<String> concCells = new ArrayList<>();
        for (int i = 0; i < resp.size(); i++) {
            concCells.add(displayText(perCell));
        }
        reportContent.put("gas_concentrations_input", concCells);
        List<ReportValue> concMachine = new ArrayList<>();
        for (int i = 0; i < resp.size(); i++) {
            concMachine.add(perCell != null && perCell.getValue() != null ? ReportValue.of(perCell)
                    : ReportValue.empty(ReportFormatSupport.reportConcUnitKey(gasCode)));
        }
        putMachineList(reportContent, "gas_concentrations_input", concMachine);
        reportContent.put("instrument_responses", resp);
        putMachineList(reportContent, "instrument_responses", compressedMachineValues(readings));
        // 读数取值分钟键：与展示/_num 列表逐位等长（无补空），无分钟位补 null
        reportContent.put("instrument_responses_minute", compressedMinuteSeries(readings));
        SdkQuantity rsd = measurement != null ? measurement.getRsd() : null;
        reportContent.put("relative_standard_deviation", displayText(rsd));
        reportContent.put("relative_standard_deviation_num", machineNum(rsd));
        reportContent.put("relative_standard_deviation_unit", machineUnitPercent(rsd));
        reportContent.put("audit_result", report.getCalibrationResult());
        // 备注只在末尾追加超时取值说明行，既有内容原样保留
        reportContent.put("remark", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }

    /** 首轮标气量（每轮同一标气，取首轮承载；轮缺失如实 null）。 */
    private SdkQuantity firstRoundStandardConcentration() {
        if (measurement == null || measurement.getRounds() == null || measurement.getRounds().isEmpty()) {
            return null;
        }
        PrecisionMeasurement.Round first = measurement.getRounds().get(0);
        return first != null ? first.getStandardConcentration() : null;
    }

    /** 受理定格钢瓶快照量（标气格回落面）。 */
    private SdkQuantity headerStandardGasQuantity() {
        SdkStandardGas stdGas = standardGasOfFirst(qcRecord);
        return stdGas != null ? stdGas.getConcentration() : null;
    }
}
