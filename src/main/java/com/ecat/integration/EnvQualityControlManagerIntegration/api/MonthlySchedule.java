package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;

import java.time.LocalTime;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * 每月调度：选中「每月几号」固定时刻触发；当月无该日（如 31 日遇 2 月）自然跳过该月。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode
public final class MonthlySchedule extends SdkSchedule {

    /** 每次触发的墙钟时刻（精确到分钟） */
    LocalTime time;

    /** 每月触发的日（1-31，至少一项） */
    Set<Integer> monthDays;

    private MonthlySchedule(LocalTime time, Set<Integer> monthDays) {
        this.time = time;
        this.monthDays = monthDays;
    }

    /**
     * @param time      触发时刻（精确到分钟）
     * @param monthDays 每月几号集，每项 1-31、至少一项
     * @throws IllegalArgumentException 时刻为空/带秒分量、日集为空或含越界值
     */
    public static MonthlySchedule of(LocalTime time, Set<Integer> monthDays) {
        DailySchedule.requireMinutePrecision(time);
        if (monthDays == null || monthDays.isEmpty()) {
            throw new IllegalArgumentException("每月调度的几号集至少选择一项");
        }
        for (Integer day : monthDays) {
            if (day == null || day < 1 || day > 31) {
                throw new IllegalArgumentException("每月几号取值必须在 1-31 之间: " + day);
            }
        }
        return new MonthlySchedule(time, Collections.unmodifiableSet(new HashSet<>(monthDays)));
    }

    @Override
    public SdkScheduleType type() {
        return SdkScheduleType.MONTHLY;
    }
}
