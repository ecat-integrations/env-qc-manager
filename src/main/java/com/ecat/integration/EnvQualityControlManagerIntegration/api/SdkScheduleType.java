package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * SDK 调度类型词汇（闭域，§3 域 9）：质控计划的调度节奏，与内部调度器同词汇。
 * 计划行 schedule_type 列的解析互译收口在 SDK 实现装配边界，坏行按既有约定整条跳过。
 *
 * @author coffee
 */
public enum SdkScheduleType {

    /** 每日固定时刻触发（hour/minute） */
    DAILY,

    /** 每周选中星期固定时刻触发（weekdays 1=周一..7=周日） */
    WEEKLY,

    /** 每月选中日固定时刻触发（monthDays 1..31，当月无该日则跳过该月） */
    MONTHLY,

    /** 一次性指定时刻触发（onceAt） */
    ONCE,

    /** 每 intervalDays 天固定时刻触发（1..{@link #MAX_INTERVAL_DAYS}；anchorDate 为服务端写入的起算锚点日） */
    INTERVAL;

    /**
     * 间隔天数上界（下界恒 1）：调度值域的单一真相源放 SDK 契约边界——api 包零依赖守卫
     * （只许 java/lombok import）使本包不能反向引内部类，常量放这里才可被校验器/集合工厂/
     * 调度规格/SDK 构造同源引用，不散落字面量。
     */
    public static final int MAX_INTERVAL_DAYS = 1000;
}
