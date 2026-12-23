package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmReport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Data;

import java.math.BigDecimal;
import java.util.HashMap;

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
    // 标气浓度（受理定格档案，值+单位齐才显）
    private String gasConcentration = "";
    // 标气浓度机器值（受理定格档案对，落库原值）
    private BigDecimal gasConcentrationNum;
    // 标气浓度单位键（档案原单位；档案缺失为 null）
    private String gasConcentrationUnit;
    // 使用满量程
    private String fullSpan = "";

    // 开始时间
    private String spanStartTime = "";
    // 结束时间
    private String spanEndTime = "";

}
