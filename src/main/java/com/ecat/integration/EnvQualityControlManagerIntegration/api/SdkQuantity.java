package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;

/**
 * SDK 量（值+单位串+单位符号+位数 四合一，设计稿 §1.3）：一个质控数值的完整呈现单元，
 * 消费方无需自带单位/位数知识即可展示或上送。四字段同源产出（换算+修约全系统单份实现），
 * 不允许消费方拿 {@code value} 配自己的单位串——那会绕开同源口径。
 *
 * <p>{@code unit} 是单位体系完整串（如 {@code NoConversionUnit.unitless}），{@code unitName}
 * 是人读短名符号（如 {@code ppm}，同报告单元格单位标签口径）；{@code decimals} 是本值的
 * 修约位数（展示端按位补齐的依据，值本身已按位修约）。</p>
 *
 * @author coffee
 */
@Value
@Builder
public class SdkQuantity {

    /** 已修约的业务值（哨兵读数场景可为 null——NaN/缺失读数如实为 null，不伪造 0） */
    BigDecimal value;

    /** 单位完整串（单位体系 full string） */
    String unit;

    /** 单位短名符号（人读，如 ppm/ppb/%/unitless） */
    String unitName;

    /** 本值的修约位数（值已按此位修约；展示端据此补齐）。不换算读出量（钢瓶档案原值/满量程
     *  列）无修约动作，本位=落库原值自身标度，非修约位数 */
    int decimals;

    /**
     * 报告展示串（SDK 调用者复现报告文本的唯一入口）：已修约值去尾零 + 空格 + 单位符号，
     * 如 {@code 400 ppb}、{@code -50.718 %}；无值为空串。去尾零规则与报告域展示串
     * 同一口径（HALF_EVEN 已修约值 {@code stripTrailingZeros().toPlainString()}，整数不补零），
     * 消费方不再自带拼串。
     */
    public String display() {
        return value == null ? "" : value.stripTrailingZeros().toPlainString() + " " + unitName;
    }
}
