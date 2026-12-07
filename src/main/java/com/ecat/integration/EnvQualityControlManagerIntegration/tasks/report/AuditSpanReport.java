package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmReport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Data;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.ArrayList;

import java.util.List;
import java.util.Map;
import java.time.LocalDate;

/**
 * AuditSpanReport
 * 用于生成 人工核查 记录表
 *
 * @author coffee
 */
@Data
public class AuditSpanReport extends QcmReport {
    // 报告标题
    private String reportName = "人工核查记录表";
    // 报告类型
    private String reportType = ReportTypeEnum.AUDIT_SPAN.getCode();
    // 报告类型中文
    private String reportDisplayType = ReportTypeEnum.AUDIT_SPAN.getDisplayName();
    // 报表组件
    private String component = ReportTypeEnum.AUDIT_SPAN.getComponent();
    // 报表内容，需要组装
    private Map<String, Object> reportData = new HashMap<>();
    // 报表内容，用于数据库存储
    private String reportContent = "";
    // 校准日期
    private LocalDate reportDate;
    // 设备名称及编号
    private String instrumentNameAndNo = "";
    // 标气来源及编号
    private String gasSourceAndNo = "";
    // 标气浓度
    /**
     * @deprecated 机器值见同名 gasConcentrationNum/gasConcentrationUnit 字段与报告
     * JSON 的 gas_concentration_num/gas_concentration_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String gasConcentration = "";
    // 标气浓度机器值（受理定格档案对，统一 3 位 HALF_EVEN 修约）
    private BigDecimal gasConcentrationNum;
    // 标气浓度单位键（取展示串所用单位；档案缺失为 null）
    private String gasConcentrationUnit;
    // 使用满量程
    private String fullSpan = "";

    // 开始时间
    private String spanStartTime = "";
    // 结束时间
    private String spanEndTime = "";
    // 标准浓度
    /**
     * @deprecated 机器值见同名 spanStandardConcentrationNum/spanStandardConcentrationUnit 字段与报告
     * JSON 的 standard_concentration_num/standard_concentration_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String spanStandardConcentration = "";
    // 标准浓度机器值（与核查浓度同源，统一 3 位 HALF_EVEN 修约）
    private BigDecimal spanStandardConcentrationNum;
    // 标准浓度单位键（取展示串所用单位）
    private String spanStandardConcentrationUnit;
    // 核查浓度
    /**
     * @deprecated 机器值见同名 checkConcentrationNum/checkConcentrationUnit 字段与报告
     * JSON 的 check_concentration_num/check_concentration_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String checkConcentration = "";
    // 核查浓度机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal checkConcentrationNum;
    // 核查浓度单位键（取展示串所用单位）
    private String checkConcentrationUnit;
    // 显示值
    private List<Map<String, String>> spanDisplayResponses = new ArrayList<>();
    // 标定值
    /**
     * @deprecated 与核查浓度同源同值（checkConcentration），机器值见 checkConcentrationNum/
     * checkConcentrationUnit 字段；报告 calibration_value 列恒为空串，无独立机器键；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String spanCalibrationResponse = "";
    // 漂移
    private String spanDriftResult = "";

    // 关键参数
    private List< Map<String, Object> > keyParameters = new ArrayList<>();
    // 备注
    private String reportNote = "";
    // 填表人
    private String filer = "";
    // 复核人
    private String reviewer = "";

}
