package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.experimental.SuperBuilder;

/**
 * 质控计划执行参数段基类（计划 DTO 类型化设计稿 §2）：按质控类型闭集分型，每种质控类型
 * 只接受对应的参数对象（{@code qcType} ↔ 子类全函数映射由 PlanKind 锁测试钉住，形态把关
 * 在 SDK 保存入口）。JDK 8 无 sealed，以包内可见性限制继承面只能在本包内扩展。
 *
 * <p>公共字段只有全类型可设的两项（校验器事实：标气流量全类型一致可设、同日优先级为
 * 计划通用字段不限类型）；其余字段按子类分化。参数合法性（必填/单位/值域/类型适用性）
 * 与 REST 保存同一校验器判定——本族对象只承载形态，非法组合由保存入口逐字段报错。</p>
 *
 * @author coffee
 */
@Getter
@EqualsAndHashCode
@SuperBuilder
public abstract class SdkQcParams {

    /** 标气流量（全类型可设；可空，提供则 ∈(0,50] L/min）；null=按执行缺省 */
    SdkQuantity flowRate;

    /** 同日优先级（计划通用字段，不限类型）；null=NONE（列缺省语义） */
    SdkSameDayPriority sameDayPriority;

    /**
     * 显式包私有构造器：@SuperBuilder 默认生成的构造器是 protected，会让「包内可见性限制
     * 继承面」失真（异包可派生并经 super 构造）。显式声明同签名构造器后 Lombok 不再生成
     * （同签名跳过），闭集锁测试按「基类构造器非 public 非 protected」钉住。
     */
    SdkQcParams(SdkQcParamsBuilder<?, ?> b) {
        this.flowRate = b.flowRate;
        this.sameDayPriority = b.sameDayPriority;
    }
}
