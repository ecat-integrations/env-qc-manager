package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;

import java.time.Instant;
import java.time.LocalTime;

/**
 * 按天间隔调度：锚点日起每 intervalDays 天固定时刻触发。锚点日由服务端从计划有效期起
 * planStartTime 的墙钟日派生写入（保存须提供有效期起，编辑改期即重锚）——请求经
 * {@link #of(int, LocalTime)} 不携带锚点；读回侧带服务端写入的锚点
 * （{@link #getAnchorDate()}，消费方据此推算触发日序列）。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode
public final class IntervalSchedule extends SdkSchedule {

    /** 间隔天数（1-{@link SdkScheduleType#MAX_INTERVAL_DAYS}，上界真相源在契约枚举上） */
    int intervalDays;

    /** 每次触发的墙钟时刻（精确到分钟） */
    LocalTime time;

    /** 间隔起算锚点日（服务端写入=计划有效期起墙钟日）；请求形态恒 null */
    Instant anchorDate;

    private IntervalSchedule(int intervalDays, LocalTime time, Instant anchorDate) {
        this.intervalDays = intervalDays;
        this.time = time;
        this.anchorDate = anchorDate;
    }

    /** 请求形态：不携带锚点（锚点日由服务端从 planStartTime 派生） */
    public static IntervalSchedule of(int intervalDays, LocalTime time) {
        return of(intervalDays, time, null);
    }

    /** 读回形态：带服务端写入的锚点日 */
    public static IntervalSchedule of(int intervalDays, LocalTime time, Instant anchorDate) {
        DailySchedule.requireMinutePrecision(time);
        if (intervalDays < 1 || intervalDays > SdkScheduleType.MAX_INTERVAL_DAYS) {
            throw new IllegalArgumentException(
                    "间隔天数必须是 1-" + SdkScheduleType.MAX_INTERVAL_DAYS + " 的整数: " + intervalDays);
        }
        return new IntervalSchedule(intervalDays, time, anchorDate);
    }

    @Override
    public SdkScheduleType type() {
        return SdkScheduleType.INTERVAL;
    }
}
