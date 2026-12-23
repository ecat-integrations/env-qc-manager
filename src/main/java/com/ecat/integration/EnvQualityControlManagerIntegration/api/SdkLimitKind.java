package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 判定限形状（闭集）：判定语义为「读数落在限内」的两类区间——对称区间由 kind 表达、
 * 不再以「下界=null」表达无下界。限值本体是 {@link SdkLimit#getValue()}（一个量）。
 *
 * @author coffee
 */
public enum SdkLimitKind {

    /** 对称区间：|x| ≤ value（零点族判定，composer classify(|drift|, limit) 语义） */
    SYMMETRIC,

    /** 单边上界：x ≤ value（百分比族相对限：跨度漂移/RSD，落库单标量=上界） */
    UPPER_ONLY
}
