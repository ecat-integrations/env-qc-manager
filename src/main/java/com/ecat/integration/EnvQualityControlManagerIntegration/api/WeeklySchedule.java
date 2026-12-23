package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * 每周调度：选中星期固定时刻触发；{@code intervalWeeks} 为隔周数（1=每周，&gt;1 隔 N 周，
 * 周相位锚=计划有效期起 planStartTime 的所在周，由服务端派生——请求不携带锚点）。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode
public final class WeeklySchedule extends SdkSchedule {

    /** 每次触发的墙钟时刻（精确到分钟） */
    LocalTime time;

    /** 触发的星期集（至少一项；类型即值域，无需再校验取值范围） */
    Set<DayOfWeek> weekdays;

    /** 隔周数（1-52）：1=每周；&gt;1 时周相位锚由 planStartTime 派生（须提供有效期起） */
    int intervalWeeks;

    private WeeklySchedule(LocalTime time, Set<DayOfWeek> weekdays, int intervalWeeks) {
        this.time = time;
        this.weekdays = weekdays;
        this.intervalWeeks = intervalWeeks;
    }

    /** 每周触发（等价 {@code of(time, weekdays, 1)}） */
    public static WeeklySchedule of(LocalTime time, Set<DayOfWeek> weekdays) {
        return of(time, weekdays, 1);
    }

    /**
     * @param time          触发时刻（精确到分钟）
     * @param weekdays      星期集（至少一项，不含空元素）
     * @param intervalWeeks 隔周数 1-52；&gt;1 时保存须提供 planStartTime 作周相位锚
     * @throws IllegalArgumentException 时刻为空/带秒分量、星期集为空或含空元素、隔周数越界
     */
    public static WeeklySchedule of(LocalTime time, Set<DayOfWeek> weekdays, int intervalWeeks) {
        DailySchedule.requireMinutePrecision(time);
        if (weekdays == null || weekdays.isEmpty()) {
            throw new IllegalArgumentException("每周调度的星期集至少选择一项");
        }
        // 空元素即 IAE（对齐 MonthlySchedule 对日集的逐项把关）：放行到 EnumSet 拷贝只会得到
        // 与契约无关的 NPE，工厂是入口校验点
        for (DayOfWeek day : weekdays) {
            if (day == null) {
                throw new IllegalArgumentException("每周调度的星期集不能包含空元素");
            }
        }
        if (intervalWeeks < 1 || intervalWeeks > 52) {
            throw new IllegalArgumentException("隔周数必须是 1-52 的整数: " + intervalWeeks);
        }
        return new WeeklySchedule(time, Collections.unmodifiableSet(EnumSet.copyOf(weekdays)), intervalWeeks);
    }

    @Override
    public SdkScheduleType type() {
        return SdkScheduleType.WEEKLY;
    }
}
