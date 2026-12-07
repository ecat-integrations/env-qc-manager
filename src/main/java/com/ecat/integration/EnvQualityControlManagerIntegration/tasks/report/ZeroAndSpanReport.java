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
 * ZeroAndSpanReport
 * 用于生成 xxx仪器运行状况检查记录表
 *
 * @author coffee
 */
@Data
public class ZeroAndSpanReport extends QcmReport {
    // 报告标题
    private String reportName = "仪器运行状况检查记录表";
    // 报告类型
    private String reportType = ReportTypeEnum.ZERO_SPAN.getCode();
    // 报告类型中文
    private String reportDisplayType = ReportTypeEnum.ZERO_SPAN.getDisplayName();
    // 报表组件
    private String component = ReportTypeEnum.ZERO_SPAN.getComponent();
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
    private String gasConcentration = "";
    // 标气浓度机器值（一本账受理定格档案对，统一 3 位 HALF_EVEN 修约）
    private BigDecimal gasConcentrationNum;
    // 标气浓度单位键（取展示串所用单位；档案缺失为 null）
    private String gasConcentrationUnit;
    // 使用满量程
    private String fullSpan = "";
    // 零点-开始时间
    private String zeroStartTime = "";
    // 零点-结束时间
    private String zeroEndTime = "";
    // 零点-标准浓度
    /**
     * @deprecated 机器值见同名 zeroStandardConcentrationNum/zeroStandardConcentrationUnit 字段与报告
     * JSON 的 standard_concentration_num/standard_concentration_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String zeroStandardConcentration = "";
    // 零点-标准浓度机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal zeroStandardConcentrationNum;
    // 零点-标准浓度单位键（取展示串所用单位）
    private String zeroStandardConcentrationUnit;
    // 零点-显示值
    /**
     * @deprecated 机器值见同名 zeroDisplayResponseNum/zeroDisplayResponseUnit 字段与报告
     * JSON 的 display_value_num/display_value_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String zeroDisplayResponse = "";
    // 零点-显示值机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal zeroDisplayResponseNum;
    // 零点-显示值单位键（取展示串所用单位）
    private String zeroDisplayResponseUnit;
    // 零点-标定值
    /**
     * @deprecated 机器值见同名 zeroCalibrationResponseNum/zeroCalibrationResponseUnit 字段与报告
     * JSON 的 calibration_value_num/calibration_value_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String zeroCalibrationResponse = "";
    // 零点-标定值机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal zeroCalibrationResponseNum;
    // 零点-标定值单位键（取展示串所用单位）
    private String zeroCalibrationResponseUnit;
    // 零点-漂移
    /**
     * @deprecated 机器值见同名 zeroDriftResultNum/zeroDriftResultUnit 字段与报告
     * JSON 的 zero_drift_result_num/zero_drift_result_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String zeroDriftResult = "";
    // 零点-漂移机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal zeroDriftResultNum;
    // 零点-漂移单位键（取展示串所用单位）
    private String zeroDriftResultUnit;
    // 满量程的80%-开始时间
    private String span80StartTime = "";
    // 满量程的80%-结束时间
    private String span80EndTime = "";
    // 满量程的80%-标准浓度
    /**
     * @deprecated 机器值见同名 span80StandardConcentrationNum/span80StandardConcentrationUnit 字段与报告
     * JSON 的 standard_concentration_num/standard_concentration_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String span80StandardConcentration = "";
    // 满量程的80%-标准浓度机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal span80StandardConcentrationNum;
    // 满量程的80%-标准浓度单位键（取展示串所用单位）
    private String span80StandardConcentrationUnit;
    // 满量程的80%-显示值
    /**
     * @deprecated 机器值见同名 span80DisplayResponseNum/span80DisplayResponseUnit 字段与报告
     * JSON 的 display_value_num/display_value_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String span80DisplayResponse = "";
    // 满量程的80%-显示值机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal span80DisplayResponseNum;
    // 满量程的80%-显示值单位键（取展示串所用单位）
    private String span80DisplayResponseUnit;
    // 满量程的80%-标定值
    /**
     * @deprecated 机器值见同名 span80CalibrationResponseNum/span80CalibrationResponseUnit 字段与报告
     * JSON 的 calibration_value_num/calibration_value_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String span80CalibrationResponse = "";
    // 满量程的80%-标定值机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal span80CalibrationResponseNum;
    // 满量程的80%-标定值单位键（取展示串所用单位）
    private String span80CalibrationResponseUnit;
    // 满量程的80%-漂移
    /**
     * @deprecated 机器值见同名 span80DriftResultNum/span80DriftResultUnit 字段与报告
     * JSON 的 span_80_drift_result_num/span_80_drift_result_unit；移除前提=前端与各推送均已切换到机器值
     */
    @Deprecated
    private String span80DriftResult = "";
    // 满量程的80%-漂移机器值（统一 3 位 HALF_EVEN 修约）
    private BigDecimal span80DriftResultNum;
    // 满量程的80%-漂移单位键（恒 %，随源值缺失为 null）
    private String span80DriftResultUnit;
    // 关键参数
    private List< Map<String, Object> > keyParameters = new ArrayList<>();
    // 备注
    private String reportNote = "";
    // 填表人
    private String filer = "";
    // 复核人
    private String reviewer = "";
    // 校准结果
    private String zeroCalibrationResult = "";
    // 校准结果
    private String spanCalibrationResult = "";
    /**
     * 是否展示「标定值-响应浓度」：仅当对应质控记录实际执行并完成自动校准相位（timeline 中带 endTimeMillis 的 calibration）时。
     */
    private boolean zeroCalibrationValueApplicable;
    private boolean spanCalibrationValueApplicable;
    // 跨度漂移说明（报告 JSON 的 span_zero_note 键，多行 \n 连接；无说明为空串、键恒在）
    private String spanZeroNote = "";
    // 零点行是否来自真实零点记录（正常配对/先跨后零/存量有零）；人工录入、配对零点已删、只做跨度为 false——合格章只计有结论的一侧
    private boolean zeroRowFromRecord;

}
