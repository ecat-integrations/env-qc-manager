package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmReport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Data;

import java.math.BigDecimal;
import java.util.HashMap;

import java.util.Map;
import java.time.LocalDate;

/**
 * ConversionReport
 * 用于生成 xxx分析仪转换效率测试记录表
 * 目前就是 氮氧化物分析仪转换效率测试记录表
 *
 * @author coffee
 */
@Data
public class ConversionReport extends QcmReport {
    // 标题
    private String reportName = "分析仪转换效率测试记录表";
    // 报告类型
    private String reportType = ReportTypeEnum.CONVERSION.getCode();
    // 报告类型中文
    private String reportDisplayType = ReportTypeEnum.CONVERSION.getDisplayName();
    // 报表组件
    private String component = ReportTypeEnum.CONVERSION.getComponent();
    // 报表内容，需要组装
    private Map<String, Object> reportData = new HashMap<>();
    // 报表内容，用于数据库存储
    private String reportContent = "";
    // 设备名称及编号
    private String instrumentNameAndNo = "";
    // 标气来源及编号
    private String gasSourceAndNo = "";
    // 受理定格标气浓度（NO 与 NO₂ 同一钢瓶源、同一 record 定格，展示同值）
    private String gasConcentration = "";
    // 标气浓度机器值（受理定格档案对，落库原值）
    private BigDecimal gasConcentrationNum;
    // 标气浓度单位键（档案原单位）
    private String gasConcentrationUnit;
    // 校准结果
    private String calibrationResult = "";

}
