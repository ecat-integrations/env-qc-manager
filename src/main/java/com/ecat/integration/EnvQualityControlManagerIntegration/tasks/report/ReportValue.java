package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcMetric;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcNumericRules;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 报告机器值：单个「数值 + 单位」数据的程序可读形态，报告展示串由它派生。
 * <p>质控报告 JSON 的每个「数值+单位」键同时落三份：原键 K（本对象的展示串）、
 * {@code K_num}（{@link #getNum()}）、{@code K_unit}（{@link #getUnit()}）。
 * 展示串的数字部分与机器值恒相等——两者出自同一组修约常量
 * （{@link ReportFormatSupport#DISPLAY_DECIMALS} / {@link ReportFormatSupport#DISPLAY_ROUNDING}），
 * 任何调用点不得自行写死小数位或另走一套舍入。
 *
 * @author coffee
 */
@Getter
public final class ReportValue {

    /** 机器值：统一修约后的数（{@code _num} 键的值）；无值时为 null（展示串随之空串）。 */
    private final BigDecimal num;

    /** 单位键：取展示串所用单位、不换算（CO 读数 ppm、其余 ppb、百分比 %、标气浓度为钢瓶档案原单位串）。 */
    private final String unit;

    private ReportValue(BigDecimal num, String unit) {
        this.num = num;
        this.unit = unit;
    }

    /** 报告读数：编排器 / execution_log 侧浓度一律 ppb；CO 报表沿既有展示口径换算为 ppm，其余气种保持 ppb。
     * 位数按气种查统一配置源（CO ppm 3 位；其余 ppb 2 位）——计算层 composer 落库前已按同一规则修约，
     * 报告侧再修一次是幂等的；展示串与机器值仍同源。 */
    public static ReportValue reading(double ppb, String gasTypeCode) {
        String gas = ReportFormatSupport.composerGasKey(gasTypeCode);
        return new ReportValue(roundForMachineValue(ReportFormatSupport.ppbToReportNumber(ppb, gasTypeCode),
                QcNumericRules.rules().concentrationDecimals(gas)),
                ReportFormatSupport.isCoReportGas(gasTypeCode) ? "ppm" : "ppb");
    }

    /** 百分比类指标（转换效率、相对标准偏差、跨度漂移等），单位固定 {@code %}；位数按 SPAN_DRIFT_PERCENT（1 位）。 */
    public static ReportValue percent(double value) {
        return new ReportValue(roundForMachineValue(value,
                QcNumericRules.rules().metricDecimals(QcMetric.SPAN_DRIFT_PERCENT)), "%");
    }

    /**
     * 已按展示单位读出的浓度值（钢瓶标气浓度等）：单位用调用方传入的原始单位串、不换算。
     * {@code unitKey} 为 null 属调用方缺陷，直接失败暴露。
     */
    public static ReportValue concentration(double value, String unitKey) {
        Objects.requireNonNull(unitKey, "unitKey");
        return new ReportValue(roundForMachineValue(value, QcNumericRules.rules().concentrationDecimals("so2")), unitKey);
    }

    /**
     * 无值占位：源值不可解析（{@code convertToFloat} 返回 null）或档案缺失时的形态——
     * 机器值 null、单位照给（档案缺失时可为 null，即契约「档案 {@code _unit} 随档案缺失为 null」）、展示串空串。
     */
    public static ReportValue empty(String unitKey) {
        return new ReportValue(null, unitKey);
    }

    /** 统一修约：位数与舍入模式来自 composer 的统一配置源 {@link QcNumericRules}（报告域不再自带常量）。 */
    private static BigDecimal roundForMachineValue(double v, int decimals) {
        return new BigDecimal(Double.toString(v)).setScale(decimals, QcNumericRules.rules().roundingMode());
    }

    /**
     * 展示串：数字去尾零 + 空格 + 单位（如 {@code 400 ppb}、{@code -50.718 %}）；无值时空串。
     */
    public String display() {
        return num == null ? "" : num.stripTrailingZeros().toPlainString() + " " + unit;
    }
}
