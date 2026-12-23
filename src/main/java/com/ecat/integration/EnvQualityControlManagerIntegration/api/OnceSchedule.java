package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.EqualsAndHashCode;
import lombok.Value;

import java.time.Instant;

/**
 * 一次性调度：{@link #immediate()}（创建即触发一次，语义与页面「立刻执行」一致）或
 * {@link #at(Instant)} 指定时刻触发一次。指定时刻须晚于当前时刻（由保存校验器判定，
 * 不静默改为立刻执行）；触发完成后计划终态 FINISHED。
 *
 * @author coffee
 */
@Value
@EqualsAndHashCode
public final class OnceSchedule extends SdkSchedule {

    /** 指定触发时刻；null = 立刻执行模式（IMMEDIATE） */
    Instant at;

    private OnceSchedule(Instant at) {
        this.at = at;
    }

    /** 立刻执行模式：创建即触发一次（onceAt 为空，nextFireTime 为 null） */
    public static OnceSchedule immediate() {
        return new OnceSchedule(null);
    }

    /** 指定时刻模式：到该时刻触发一次（时刻是否晚于当前由保存校验器判定） */
    public static OnceSchedule at(Instant at) {
        if (at == null) {
            throw new IllegalArgumentException("一次性调度指定时刻不能为空（立刻执行用 immediate()）");
        }
        return new OnceSchedule(at);
    }

    /** 是否立刻执行模式 */
    public boolean isImmediate() {
        return at == null;
    }

    @Override
    public SdkScheduleType type() {
        return SdkScheduleType.ONCE;
    }
}
