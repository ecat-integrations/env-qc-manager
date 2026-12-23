package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * SDK 同日优先级词汇（闭域）：计划通用字段（不限质控类型），同日同质控类型的多条计划
 * 触发冲突时的让位判定。与计划保存校验器常量集同词汇（锁测试钉住）；null=NONE（列缺省语义）。
 *
 * @author coffee
 */
public enum SdkSameDayPriority {

    /** 无优先级（缺省）：不参与让位判定 */
    NONE,

    /** 低优先级：与高优先级计划同日冲突时让位 */
    LOW,

    /** 高优先级：同日冲突时优先保触发 */
    HIGH
}
