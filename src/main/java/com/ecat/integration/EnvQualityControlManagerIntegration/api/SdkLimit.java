package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

/**
 * 判定限（设计稿 §1.3 公共积木 v2）：限值只有一个量 + 形状位——对称/单边由
 * {@link #getKind()} 表达，不再以「下界=null」表达无下界（限值形状只有一种）。
 *
 * <p>判定语义：{@link SdkLimitKind#SYMMETRIC} 为 |x| ≤ value（零点族，落库单标量对称
 * 展开）；{@link SdkLimitKind#UPPER_ONLY} 为 x ≤ value（百分比族相对限：跨度漂移/RSD，
 * 落库单标量即上界）。判定限缺失（存量缺键）为 null，不造默认限。</p>
 *
 * @author coffee
 */
@Value
@Builder
public class SdkLimit {

    /** 限值（已修约量，语义见 kind） */
    SdkQuantity value;

    /** 限值形状 */
    SdkLimitKind kind;
}
