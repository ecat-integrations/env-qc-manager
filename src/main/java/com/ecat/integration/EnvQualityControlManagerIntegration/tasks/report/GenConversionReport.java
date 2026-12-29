package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ConversionMeasurement;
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
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.phaseTimeoutRemarkLine;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineList;

/**
 * GenConversionReport
 * <p>生成氮氧化物转换效率测试记录表</p>
 * <p>数据格单一来源（D43/D47）：全部机器值与展示串从装配器（MeasurementAssembler）产出的
 * {@link ConversionMeasurement} 派生（{@code SdkQuantity.display()} 即报告文本）；序列格按 R3
 * 哨兵压缩渲染（value==null 位跳过，结构保条不变）。NO₂ 转换器遗留列已删除（D46：composer
 * 零产该数据路径，报告不再保留空壳列）。</p>
 * @author caohongbo
 * @version 1.0
 */
public class GenConversionReport extends ReportGenerator {

    private final EcatCore core;

    private final QcmRecord qcRecord;

    /** measurement（parseRecordToReport 装配定格，constructReportContent 消费）。 */
    private ConversionMeasurement measurement;

    /** 超时说明行（parseRecordToReport 定格）：四组读数各判一次，组名前缀区分同位超时。 */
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
        String[] instrument = resolveInstrumentNameAndNo(record, param);
        report.setInstrumentName(instrument[0]);
        report.setInstrumentNo(instrument[1]);
        report.setInstrumentNameAndNo(instrument[0] + instrument[1]);
        report.setReportName(instrument[0] + report.getReportName());

        // 受理定格钢瓶快照（SDK 头字段同一装配）：NO 与 NO₂ 同一 record 定格，展示同值
        SdkStandardGas stdGas = standardGasOfFirst(record);
        SdkQuantity gasConc = stdGas != null ? stdGas.getConcentration() : null;
        report.setGasConcentration(displayText(gasConc));
        report.setGasConcentrationNum(machineNum(gasConc));
        report.setGasConcentrationUnit(gasConc != null ? gasConc.getUnitName() : null);

        measurement = (ConversionMeasurement) measurementOf(record);
        applyTimeoutRemarkLines(record);

        boolean pass = Boolean.TRUE.equals(record.getIsPass());
        report.setCalibrationResult(pass ? "合格" : "不合格");

        return report;
    }

    /**
     * 超时说明行（段级）：结构只承载段末轨迹结局，逐位不可区分 → 每段至多一行，行名=页面段名
     * （[NO]orig/[NOx]orig/[NO]rem/[NOx]rem），分钟取该段末次取值分钟（measurement 派生）；
     * 等待秒数取受理定格快照的时长覆盖。
     */
    private void applyTimeoutRemarkLines(QcmRecord record) {
        List<String> lines = new ArrayList<>();
        lines.addAll(phaseTimeoutRemarkLine(record, "[NO]orig",
                phaseStability(origPhase()), lastReadingMinute(origNoReadings())));
        lines.addAll(phaseTimeoutRemarkLine(record, "[NOx]orig",
                phaseStability(origPhase()), lastReadingMinute(origNoxReadings())));
        lines.addAll(phaseTimeoutRemarkLine(record, "[NO]rem",
                phaseStability(remPhase()), lastReadingMinute(remNoReadings())));
        lines.addAll(phaseTimeoutRemarkLine(record, "[NOx]rem",
                phaseStability(remPhase()), lastReadingMinute(remNoxReadings())));
        timeoutRemarkLines = lines;
    }

    private ConversionMeasurement.Phase origPhase() {
        return measurement != null ? measurement.getOrig() : null;
    }

    private ConversionMeasurement.Phase remPhase() {
        return measurement != null ? measurement.getRem() : null;
    }

    private SdkStability phaseStability(ConversionMeasurement.Phase phase) {
        return phase != null ? phase.getStability() : null;
    }

    /** 段末次取值分钟（末条非哨兵读数的分钟；哨兵整段/无分钟如实 null）。 */
    private static Instant lastReadingMinute(List<SdkTimedQuantity> readings) {
        if (readings == null) {
            return null;
        }
        for (int i = readings.size() - 1; i >= 0; i--) {
            SdkTimedQuantity r = readings.get(i);
            if (r != null && r.getMinute() != null) {
                return r.getMinute();
            }
        }
        return null;
    }

    private List<SdkTimedQuantity> origNoReadings() {
        return measurement != null && measurement.getOrig() != null ? measurement.getOrig().getNoReadings() : null;
    }

    private List<SdkTimedQuantity> origNoxReadings() {
        return measurement != null && measurement.getOrig() != null ? measurement.getOrig().getNoxReadings() : null;
    }

    private List<SdkTimedQuantity> remNoReadings() {
        return measurement != null && measurement.getRem() != null ? measurement.getRem().getNoReadings() : null;
    }

    private List<SdkTimedQuantity> remNoxReadings() {
        return measurement != null && measurement.getRem() != null ? measurement.getRem().getNoxReadings() : null;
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

        boolean pass = qcRecord != null && Boolean.TRUE.equals(qcRecord.getIsPass());
        reportContent.put("is_pass", pass);
        reportContent.put("calibration_result", report.getCalibrationResult());

        String gasCode = report.getGasType();

        Map<String, Object> instrumentInfo = new HashMap<>();
        instrumentInfo.put("instrument_name_and_no", report.getInstrumentNameAndNo());
        instrumentInfo.put("instrument_name", report.getInstrumentName());
        instrumentInfo.put("instrument_no", report.getInstrumentNo());
        instrumentInfo.put("report_date", report.getReportDate().toString());
        instrumentInfo.put("gas_source_and_no", report.getGasSourceAndNo());
        instrumentInfo.put("gas_source", report.getGasSource());
        instrumentInfo.put("gas_no", report.getGasNo());
        // 合格/不合格章：页面 ReportD6ConversionCheck.vue 按 qc_stamp 画章，缺键=章消失（5.2.0 行为，5.3.0 装配重构时误删）
        instrumentInfo.put("qc_stamp", pass ? "pass" : "fail");
        // 标气浓度两键：NO 与 NO₂ 同源同值（受理定格钢瓶快照；档案缺失 _num/_unit 为 null）
        instrumentInfo.put("no_concentration", report.getGasConcentration());
        instrumentInfo.put("no2_concentration", report.getGasConcentration());
        instrumentInfo.put("no_concentration_num", report.getGasConcentrationNum());
        instrumentInfo.put("no_concentration_unit", report.getGasConcentrationUnit());
        instrumentInfo.put("no2_concentration_num", report.getGasConcentrationNum());
        instrumentInfo.put("no2_concentration_unit", report.getGasConcentrationUnit());
        reportContent.put("instrument_info", instrumentInfo);

        ConversionMeasurement.Phase orig = measurement != null ? measurement.getOrig() : null;
        ConversionMeasurement.Phase rem = measurement != null ? measurement.getRem() : null;
        // 四组读数（R3 哨兵压缩渲染）与各自分钟逐位等长；均值/效率量格 display()+机器值直取
        reportContent.put("orig_no_datas", compressedDisplaySeries(orig != null ? orig.getNoReadings() : null));
        putMachineList(reportContent, "orig_no_datas",
                compressedMachineValues(orig != null ? orig.getNoReadings() : null));
        reportContent.put("orig_no_datas_minute",
                compressedMinuteSeries(orig != null ? orig.getNoReadings() : null));
        putAverageCell(reportContent, "orig_no_avg", orig != null ? orig.getNoAverage() : null, gasCode);
        reportContent.put("orig_nox_datas", compressedDisplaySeries(orig != null ? orig.getNoxReadings() : null));
        putMachineList(reportContent, "orig_nox_datas",
                compressedMachineValues(orig != null ? orig.getNoxReadings() : null));
        reportContent.put("orig_nox_datas_minute",
                compressedMinuteSeries(orig != null ? orig.getNoxReadings() : null));
        putAverageCell(reportContent, "orig_nox_avg", orig != null ? orig.getNoxAverage() : null, gasCode);
        reportContent.put("rem_no_datas", compressedDisplaySeries(rem != null ? rem.getNoReadings() : null));
        putMachineList(reportContent, "rem_no_datas",
                compressedMachineValues(rem != null ? rem.getNoReadings() : null));
        reportContent.put("rem_no_datas_minute",
                compressedMinuteSeries(rem != null ? rem.getNoReadings() : null));
        putAverageCell(reportContent, "rem_no_avg", rem != null ? rem.getNoAverage() : null, gasCode);
        reportContent.put("rem_nox_datas", compressedDisplaySeries(rem != null ? rem.getNoxReadings() : null));
        putMachineList(reportContent, "rem_nox_datas",
                compressedMachineValues(rem != null ? rem.getNoxReadings() : null));
        reportContent.put("rem_nox_datas_minute",
                compressedMinuteSeries(rem != null ? rem.getNoxReadings() : null));
        putAverageCell(reportContent, "rem_nox_avg", rem != null ? rem.getNoxAverage() : null, gasCode);

        SdkQuantity efficiency = measurement != null ? measurement.getEfficiency() : null;
        reportContent.put("efficiency", displayText(efficiency));
        reportContent.put("efficiency_num", machineNum(efficiency));
        reportContent.put("efficiency_unit", machineUnitPercent(efficiency));
        // 备注（结果评价）只在末尾追加超时取值说明行，既有内容原样保留
        reportContent.put("result_evaluation", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }

    /** 均值量格：展示串+机器值+单位键三元（量缺失空槽位单位按气种规则照常）。 */
    private void putAverageCell(Map<String, Object> reportContent, String key, SdkQuantity average, String gasCode) {
        reportContent.put(key, displayText(average));
        reportContent.put(key + "_num", machineNum(average));
        reportContent.put(key + "_unit", machineUnit(average, gasCode));
    }
}
