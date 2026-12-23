package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AuditSpanMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStandardGas;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTimedQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.MeasurementAssembler;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.auditCheckTimeText;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.auditFailureRemark;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.displayText;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.fmtReportTime;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.isCoReportGas;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineNum;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.PLACEHOLDER_DASH;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum.AUDIT_SPAN_CHECK;

/**
 * GenAuditSpanReport
 * <p>生成人工零跨核查记录表：同一气体同批的全部人工核查记录聚合到一张报告。</p>
 * <p>数据格单一来源（D43/D47）：核查项/设定浓度/漂移全部从装配器产出的
 * {@link AuditSpanMeasurement} 派生（{@code SdkQuantity.display()} 即报告文本）。
 * 聚合行为沿现状：逐条记录累计不通过备注，展示格取末条记录（与既有覆盖写语义一致）。</p>
 * @version 1.0
 *
 * @author coffee
 */
public class GenAuditSpanReport extends ReportGenerator {

    private final EcatCore core;

    @Getter
    private AuditSpanReport report;

    /** 满量程展示常量（legacy 存量记录无完成时冻结列时的回落口径；新记录走 fullScaleQuantity 冻结量）。 */
    public static final String FULL_SPAN = "500 ppb";
    public static final String FULL_SPAN_CO = "50 ppm";

    /** 末条记录的 measurement（聚合行为沿现状：展示格取末条）。 */
    private AuditSpanMeasurement measurement;

    /**
     * 实际执行此方法 生成报告
     * @param records 同参数的人工核查记录列表
     */
    public GenAuditSpanReport(EcatCore core, List<QcmRecord> records) {
        this(core, records, null);
    }

    /** AC-C8：传入 generate() 预取的参数级设备缓存（可 null=逐条查询）。 */
    public GenAuditSpanReport(EcatCore core, List<QcmRecord> records, Map<String, DeviceBase> devicePrefetch) {
        super(core, devicePrefetch);
        this.core = core;
        report = new AuditSpanReport();
        report = parseRecordToReport(records);
        report.setComponent(ReportTypeEnum.AUDIT_SPAN.getComponent());
        attachReportData(report);
    }

    /**
     * 解析质控记录中的用于报告的数据
     * @param records 质控记录
     * @return report 质控报告
     */
    private AuditSpanReport parseRecordToReport(List<QcmRecord> records) {
        QcmRecord records_0 = records.get(0);

        report.setReportDate(ReportFormatSupport.reportDateOf(records_0.getCreateTime()));
        applyReportFilerAndEmptyReviewer(report, records_0);
        report.setGasType(records_0.getParameter());
        String param = ParameterEnum.getNameByCode(report.getGasType());
        report.setGasSource(param);
        applyStandardGasSourceAndNo(report, param, records_0);
        refreshReportGasSourceAndNoCombined(report);
        String[] instrument = resolveInstrumentNameAndNo(records_0, param);
        report.setInstrumentName(instrument[0]);
        report.setInstrumentNo(instrument[1]);
        report.setInstrumentNameAndNo(instrument[0] + instrument[1]);
        report.setReportName(instrument[0] + report.getReportName());

        // 受理定格钢瓶快照（SDK 头字段同一装配）
        SdkStandardGas stdGas = standardGasOfFirst(records_0);
        SdkQuantity gasConc = stdGas != null ? stdGas.getConcentration() : null;
        report.setGasConcentration(displayText(gasConc));
        report.setGasConcentrationNum(machineNum(gasConc));
        report.setGasConcentrationUnit(gasConc != null ? gasConc.getUnitName() : null);

        List<String> auditRemarkLines = new ArrayList<>();
        QcmRecord last = records_0;
        for (QcmRecord record : records) {
            String ar = auditFailureRemark(record);
            if (!ar.isEmpty()) {
                auditRemarkLines.add(ar);
            }
            if (!AUDIT_SPAN_CHECK.getCode().equals(record.getQualityControlType())) {
                throw new RuntimeException("Invalid report type for AuditSpanReport: " + record.getQualityControlType());
            }
            last = record;
        }
        lastRecord = last;
        report.setSpanStartTime(fmtReportTime(last.getStartTime()));
        report.setSpanEndTime(fmtReportTime(last.getEndTime()));
        measurement = (AuditSpanMeasurement) measurementOf(last);
        report.setReportNote(String.join("\n", auditRemarkLines));

        keyParameterRows = recordKeyParameterRows(records_0);

        return report;
    }

    /** 末条记录（满量程冻结列取自它；parseRecordToReport 定格）。 */
    private QcmRecord lastRecord;

    /** 关键参数冻结行（parseRecordToReport 定格）。 */
    private List<Map<String, Object>> keyParameterRows = new ArrayList<>();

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
        reportContent.put("instrument_info", instrumentInfo);
        reportContent.put("start_time", report.getSpanStartTime());
        reportContent.put("end_time", report.getSpanEndTime());

        String gasCode = report.getGasType();
        // 设定浓度（genGasConc 任务参数，装配面已按 ppm 设定口径成量）与标气浓度同源同格
        SdkQuantity setpoint = measurement != null ? measurement.getSettingConcentration() : null;
        String checkConcentration = displayText(setpoint);
        BigDecimal checkConcentrationNum = machineNum(setpoint);
        String checkConcentrationUnit = machineUnit(setpoint, gasCode);
        List<Map<String, Object>> calibrationPoints = new ArrayList<>();
        List<AuditSpanMeasurement.Check> checks = measurement != null ? measurement.getChecks() : null;
        if (checks != null) {
            for (AuditSpanMeasurement.Check check : checks) {
                SdkTimedQuantity reading = check != null ? check.getReading() : null;
                SdkQuantity checkData = reading != null ? reading.getValue() : null;
                Instant checkedAt = reading != null ? reading.getMinute() : null;
                calibrationPoints.add(
                        new LinkedHashMap<String, Object>() {{
                            put("point_name", "自定义标点");
                            put("check_concentration", checkConcentration);
                            put("check_concentration_num", checkConcentrationNum);
                            put("check_concentration_unit", checkConcentrationUnit);
                            put("check_time", auditCheckTimeText(checkedAt));
                            put("check_data", displayText(checkData));
                            put("check_data_num", machineNum(checkData));
                            put("check_data_unit", machineUnit(checkData, gasCode));
                            put("standard_concentration", checkConcentration);
                            put("standard_concentration_num", checkConcentrationNum);
                            put("standard_concentration_unit", checkConcentrationUnit);
                            put("calibration_value", PLACEHOLDER_DASH);
                        }}
                );
            }
        }
        reportContent.put("calibration_points", calibrationPoints);
        // 满量程（R5 冻结列）：完成时冻结的 fullScale 列成量；存量无冻结回落展示常量（历史口径）
        SdkQuantity fullScaleQuantity = MeasurementAssembler.fullScaleQuantityOf(lastRecord);
        reportContent.put("full_span", fullScaleQuantity != null ? fullScaleQuantity.display()
                : (isCoReportGas(gasCode) ? FULL_SPAN_CO : FULL_SPAN));
        ReportValue fullSpanMachine = fullScaleQuantity != null ? ReportValue.of(fullScaleQuantity)
                : (isCoReportGas(gasCode) ? ReportValue.concentration(50, "ppm") : ReportValue.concentration(500, "ppb"));
        putMachineValue(reportContent, "full_span", fullSpanMachine);
        SdkQuantity spanDrift = measurement != null ? measurement.getSpanDrift() : null;
        reportContent.put("span_drift_result", displayText(spanDrift));
        reportContent.put("span_drift_result_num", machineNum(spanDrift));
        // 人工核查链路不产漂移（无源恒 null）：契约「_num/_unit 双 null」——空占位不给 % 充单位
        reportContent.put("span_drift_result_unit", spanDrift != null ? spanDrift.getUnitName() : null);
        reportContent.put("key_parameters", keyParameterRows);

        return reportContent;
    }
}
