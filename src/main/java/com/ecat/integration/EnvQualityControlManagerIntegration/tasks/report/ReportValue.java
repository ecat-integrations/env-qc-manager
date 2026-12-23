package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.integration.EnvCalibrationComposerIntegration.QcGas;
import com.ecat.integration.EnvCalibrationComposerIntegration.QcNumericRules;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 报告机器值：单个「数值 + 单位」数据的程序可读形态，报告展示串由它派生。
 * <p>质控报告 JSON 的每个「数值+单位」键同时落三份：原键 K（本对象的展示串）、
 * {@code K_num}（{@link #getNum()}）、{@code K_unit}（{@link #getUnit()}）。
 * 数值与单位出自量工厂 {@code QcQuantity.of}（换算修约全系统单份实现，设计稿 §1.1），
 * 任何调用点不得自行写死小数位、单位串或另走一套算术。
 *
 * @author coffee
 */
@Getter
public final class ReportValue {

    /** 机器值：统一修约后的数（{@code _num} 键的值）；无值时为 null（展示串随之空串）。 */
    private final BigDecimal num;

    /** 单位键：取展示串所用单位、不换算（CO 读数 ppm、其余 ppb、百分比 %、标气浓度为钢瓶档案原单位串）。 */
    private final String unit;

    /** SO₂ 浓度位数（composer 统一配置源直取）：已按展示单位读出值的修约位数（不换算场景的统一口径）。 */
    private static final int PLAIN_CONC_DECIMALS = QcNumericRules.rules().concentrationDecimals(QcGas.SO2);

    private ReportValue(BigDecimal num, String unit) {
        this.num = num;
        this.unit = unit;
    }

    /**
     * measurement 量 → 报告机器值（同源直取）：量工厂在装配层已按位修约，此处值与单位原样
     * 直取、不再二次修约——报告机器值与展示串都从同一个 {@link SdkQuantity} 派生（R7）。
     */
    public static ReportValue of(SdkQuantity q) {
        return new ReportValue(q.getValue(), q.getUnitName());
    }

    /**
     * 已按展示单位读出的浓度值（满量程展示常量回落等不换算场景）：单位用调用方传入的原始单位串、
     * 不换算；位数取 SO₂ 浓度口径（与既有行为同值）。
     * {@code unitKey} 为 null 属调用方缺陷，直接失败暴露。
     */
    public static ReportValue concentration(double value, String unitKey) {
        Objects.requireNonNull(unitKey, "unitKey");
        return new ReportValue(roundForMachineValue(value, PLAIN_CONC_DECIMALS), unitKey);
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
