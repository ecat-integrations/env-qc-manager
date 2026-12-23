package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmReport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Data;

import java.math.BigDecimal;
import java.util.HashMap;

import java.util.Map;
import java.time.LocalDate;

/**
 * PrecisionReport
 * 用于生成 xxx仪器精密度审核记录表
 *
 * @author coffee
 */
@Data
public class PrecisionReport extends QcmReport {
    // 标题
    private String reportName = "仪器精密度审核记录表";
    // 报告类型
    private String reportType = ReportTypeEnum.PRECISION.getCode();
    // 报告类型中文
    private String reportDisplayType = ReportTypeEnum.PRECISION.getDisplayName();
    // 报表组件
    private String component = ReportTypeEnum.PRECISION.getComponent();
    // 报表内容，需要组装
    private Map<String, Object> reportData = new HashMap<>();
    // 报表内容，用于数据库存储
    private String reportContent = "";
    // 设备名称及编号
    private String instrumentNameAndNo = "";
    // 标气来源及编号
    private String gasSourceAndNo = "";
    // 受理定格标气浓度（值+单位齐才显；逐轮标气缺失时的标气格回落面）
    private String gasConcentration = "";
    // 标气浓度机器值（受理定格档案对，落库原值）
    private BigDecimal gasConcentrationNum;
    // 标气浓度单位键（档案原单位）
    private String gasConcentrationUnit;
    // 校准结果
    private String calibrationResult = "";

}
