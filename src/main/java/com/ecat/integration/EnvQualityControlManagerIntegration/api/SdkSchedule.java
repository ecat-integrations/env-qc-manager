package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 质控计划调度段的基类：五种调度节奏各为一个 final 子类，请求与读回共用同一组对象
 * （计划 DTO 类型化设计稿 §2）——「哪种调度配哪些字段」由编译器管，子类与
 * {@link SdkScheduleType} 一一对应（闭集锁测试钉住双射）。
 *
 * <p>JDK 8 无 sealed，以包内构造器限制继承面只能在本包内扩展，外部包无法派生新形态；
 * 子类构造期拦截非法值（时刻精度、取值范围），非法抛 {@link IllegalArgumentException}。</p>
 *
 * @author coffee
 */
public abstract class SdkSchedule {

    /** 包内构造器：继承面封闭在本包（外部只见契约形态，不允许外部分型） */
    SdkSchedule() {
    }

    /**
     * 调度类型词汇：与 REST 保存域 scheduleType 同词汇，一子类一值（读回侧据此还原存储行）。
     */
    public abstract SdkScheduleType type();
}
