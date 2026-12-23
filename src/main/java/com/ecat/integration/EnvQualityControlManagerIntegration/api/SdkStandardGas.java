package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

/**
 * 标气钢瓶快照（来源+编号+浓度一个概念三样齐）：执行受理时定格的钢瓶配置
 * （§4.2 标气溯源），替代原先拆散的三个头字段。浓度为钢瓶档案原值原单位（不换算——
 * 换算修约面在 measurement 各分型的 standardConcentration），浓度量与单位缺失项如实
 * null（O₃ 无钢瓶/配置面未录入是既有合法形态）。
 *
 * @author coffee
 */
@Value
@Builder
public class SdkStandardGas {

    /** 标气来源（执行受理时冻结；未录入为 null） */
    String source;

    /** 标气编号（执行受理时冻结；未录入为 null） */
    String no;

    /** 标气浓度（钢瓶档案原值原单位，成对列 gas_concentration+gas_concentration_unit；
     *  任一缺失为 null——值与单位齐才成量，不伪造单位） */
    SdkQuantity concentration;
}
