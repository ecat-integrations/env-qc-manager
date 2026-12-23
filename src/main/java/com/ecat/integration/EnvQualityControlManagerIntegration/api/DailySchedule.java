package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;

import java.time.LocalTime;

/**
 * 每日固定时刻调度：每天同一墙钟时刻触发。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode
public final class DailySchedule extends SdkSchedule {

    /** 每日触发时刻（精确到分钟） */
    LocalTime time;

    private DailySchedule(LocalTime time) {
        this.time = time;
    }

    /**
     * @param time 每日触发时刻；带秒/纳秒分量拒绝（调度候选秒恒 00，携带即与回读不一致）
     * @throws IllegalArgumentException time 为空或带秒/纳秒分量
     */
    public static DailySchedule of(LocalTime time) {
        requireMinutePrecision(time);
        return new DailySchedule(time);
    }

    @Override
    public SdkScheduleType type() {
        return SdkScheduleType.DAILY;
    }

    /** 时刻字段统一精度口径：精确到分钟，秒/纳秒分量一律拒绝（各调度子类共用）。 */
    static void requireMinutePrecision(LocalTime time) {
        if (time == null) {
            throw new IllegalArgumentException("调度时刻不能为空");
        }
        if (time.getSecond() != 0 || time.getNano() != 0) {
            throw new IllegalArgumentException("调度时刻精确到分钟，不接受秒/纳秒分量: " + time);
        }
    }
}
