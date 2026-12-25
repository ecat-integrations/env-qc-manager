package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 调度段子类构造与校验：工厂是入口校验点（时刻精度、取值范围、必填集合），非法即
 * {@link IllegalArgumentException}；不可变性与 equals 语义一并锁住（读回 equals 断言的前提）。
 *
 * @author coffee
 */
class SdkScheduleTest {

    private static final LocalTime TIME = LocalTime.of(9, 30);

    @Test
    void onceSchedule_twoModesAndNullRejected() {
        OnceSchedule immediate = OnceSchedule.immediate();
        assertNull(immediate.getAt());
        assertTrue(immediate.isImmediate());

        Instant at = Instant.parse("2027-03-01T02:00:00Z");
        OnceSchedule scheduled = OnceSchedule.at(at);
        assertEquals(at, scheduled.getAt());
        assertFalse(scheduled.isImmediate());
        assertEquals(SdkScheduleType.ONCE, scheduled.type());

        assertThrows(IllegalArgumentException.class, () -> OnceSchedule.at(null));
    }

    @Test
    void dailySchedule_rejectsNullOrSecondPrecision() {
        assertEquals(TIME, DailySchedule.of(TIME).getTime());

        assertThrows(IllegalArgumentException.class, () -> DailySchedule.of(null));
        assertThrows(IllegalArgumentException.class, () -> DailySchedule.of(LocalTime.of(9, 30, 15)));
        assertThrows(IllegalArgumentException.class, () -> DailySchedule.of(LocalTime.of(9, 30, 0, 500)));
    }

    @Test
    void weeklySchedule_validatesWeekdaysAndIntervalWeeksAndDefensiveCopy() {
        Set<DayOfWeek> days = new TreeSet<>(Arrays.asList(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY));
        WeeklySchedule weekly = WeeklySchedule.of(TIME, days);
        assertEquals(1, weekly.getIntervalWeeks());
        // equals 按集合语义，与传入实现/顺序无关
        assertEquals(WeeklySchedule.of(TIME, new LinkedHashSet<>(Arrays.asList(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))),
                weekly);

        // 防御性拷贝：构造后改原集合不影响契约对象
        days.add(DayOfWeek.FRIDAY);
        assertEquals(2, weekly.getWeekdays().size());
        assertThrows(UnsupportedOperationException.class, () -> weekly.getWeekdays().add(DayOfWeek.FRIDAY));

        assertThrows(IllegalArgumentException.class, () -> WeeklySchedule.of(TIME, null));
        assertThrows(IllegalArgumentException.class, () -> WeeklySchedule.of(TIME, new HashSet<>()));
        // 含空元素即 IAE（对齐 MonthlySchedule 逐项把关）：放行只会在 EnumSet 拷贝处得到契约外 NPE
        assertThrows(IllegalArgumentException.class, () -> WeeklySchedule.of(TIME,
                new HashSet<>(Arrays.asList(DayOfWeek.MONDAY, null))));
        assertThrows(IllegalArgumentException.class, () -> WeeklySchedule.of(TIME, days, 0));
        assertThrows(IllegalArgumentException.class, () -> WeeklySchedule.of(TIME, days, 53));
        assertThrows(IllegalArgumentException.class, () -> WeeklySchedule.of(LocalTime.of(9, 30, 1), days, 2));
    }

    @Test
    void monthlySchedule_validatesMonthDaysRange() {
        MonthlySchedule monthly = MonthlySchedule.of(TIME, new HashSet<>(Arrays.asList(1, 31)));
        assertEquals(new HashSet<>(Arrays.asList(1, 31)), monthly.getMonthDays());

        assertThrows(IllegalArgumentException.class, () -> MonthlySchedule.of(TIME, null));
        assertThrows(IllegalArgumentException.class, () -> MonthlySchedule.of(TIME, new HashSet<>()));
        assertThrows(IllegalArgumentException.class, () -> MonthlySchedule.of(TIME, singleSet(0)));
        assertThrows(IllegalArgumentException.class, () -> MonthlySchedule.of(TIME, singleSet(32)));
    }

    @Test
    void intervalSchedule_validatesIntervalDaysAndAnchorCarrying() {
        Instant anchor = Instant.parse("2026-12-01T00:00:00Z");
        IntervalSchedule requestForm = IntervalSchedule.of(2, TIME);
        assertNull(requestForm.getAnchorDate());
        assertEquals(IntervalSchedule.of(2, TIME, anchor), IntervalSchedule.of(2, TIME, anchor));
        assertEquals(anchor, IntervalSchedule.of(2, TIME, anchor).getAnchorDate());

        assertThrows(IllegalArgumentException.class, () -> IntervalSchedule.of(0, TIME));
        // 上界=SdkScheduleType.MAX_INTERVAL_DAYS（单一真相源在契约枚举上）：MAX 合法、MAX+1 构造期拒绝
        assertEquals(SdkScheduleType.MAX_INTERVAL_DAYS,
                IntervalSchedule.of(SdkScheduleType.MAX_INTERVAL_DAYS, TIME).getIntervalDays());
        assertThrows(IllegalArgumentException.class,
                () -> IntervalSchedule.of(SdkScheduleType.MAX_INTERVAL_DAYS + 1, TIME));
        assertThrows(IllegalArgumentException.class, () -> IntervalSchedule.of(2, LocalTime.of(9, 30, 2)));
    }

    private static Set<Integer> singleSet(int value) {
        Set<Integer> set = new HashSet<>();
        set.add(value);
        return set;
    }
}
