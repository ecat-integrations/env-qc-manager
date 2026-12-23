package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvQualityControlManagerIntegration.api.AccuracyParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.AuditSpanParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ConversionParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.DailySchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.IntervalSchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MonthlySchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiPointParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.MultiZeroParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.OnceSchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.PrecisionParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkCalibrationPolicy;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcType;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkSameDayPriority;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkSchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkScheduleType;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SpanParams;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.WeeklySchedule;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroParams;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 计划形态映射锁：① qcType → params 子类全函数（SdkQcType 每值恰落一个分型、分型集闭包）；②
 * schedule 子类 ↔ SdkScheduleType 一一对应；③ api 闭集词表枚举值域 ↔ 计划保存校验器常量集
 * （任何一侧漂移即红——校验器是单一事实源，api 枚举是它的编译期镜像）。
 *
 * @author coffee
 */
class PlanKindMappingLockTest {

    /** qcType → 分型子类的期望全函数（与 sdk.md §3.7 分型表同源，改任何一侧须同步）。 */
    @Test
    void planKind_mapsEveryQcTypeToExactlyOneParamsSubclass() {
        assertEquals(ZeroParams.class, PlanKind.of(SdkQcType.ZERO_CHECK).type);
        assertEquals(ZeroParams.class, PlanKind.of(SdkQcType.ZERO_CHECK_ONLY).type);
        assertEquals(MultiZeroParams.class, PlanKind.of(SdkQcType.MULTI_ZERO_CHECK).type);
        assertEquals(MultiZeroParams.class, PlanKind.of(SdkQcType.MULTI_ZERO_CHECK_ONLY).type);
        assertEquals(SpanParams.class, PlanKind.of(SdkQcType.SPAN_CHECK).type);
        assertEquals(SpanParams.class, PlanKind.of(SdkQcType.SPAN_CHECK_ONLY).type);
        assertEquals(AuditSpanParams.class, PlanKind.of(SdkQcType.AUDIT_SPAN_CHECK).type);
        assertEquals(MultiPointParams.class, PlanKind.of(SdkQcType.MULTI_CHECK).type);
        assertEquals(AccuracyParams.class, PlanKind.of(SdkQcType.ACCURACY_CHECK).type);
        assertEquals(PrecisionParams.class, PlanKind.of(SdkQcType.PRECISION_CHECK).type);
        assertEquals(ConversionParams.class, PlanKind.of(SdkQcType.CONVERSION_CHECK).type);
    }

    /** 全函数性：11 种质控类型全集被分型集恰好覆盖一次（新增 SdkQcType 常量而无分型行即红）。 */
    @Test
    void planKind_coversAllQcTypesExactlyOnce() {
        Set<SdkQcType> covered = new HashSet<>();
        for (PlanKind kind : PlanKind.values()) {
            assertTrue(covered.addAll(kind.qcTypes), "质控类型重复落在两个分型: " + kind);
        }
        assertEquals(new HashSet<>(Arrays.asList(SdkQcType.values())), covered,
                "SdkQcType 全集须恰被 PlanKind 覆盖一次（新增类型须同步分型行与本锁）");
    }

    /** schedule 子类 ↔ SdkScheduleType 双射：一子类一值、值不重不漏。 */
    @Test
    void scheduleSubclasses_mapOneToOneWithScheduleType() {
        LocalTime time = LocalTime.of(8, 30);
        List<SdkSchedule> all = Arrays.asList(
                OnceSchedule.immediate(),
                DailySchedule.of(time),
                WeeklySchedule.of(time, EnumSet.of(DayOfWeek.MONDAY)),
                MonthlySchedule.of(time, new HashSet<>(Arrays.asList(1, 15))),
                IntervalSchedule.of(2, time));
        Set<SdkScheduleType> types = new HashSet<>();
        for (SdkSchedule schedule : all) {
            assertTrue(types.add(schedule.type()), "调度子类词汇重复: " + schedule.type());
        }
        assertEquals(new HashSet<>(Arrays.asList(SdkScheduleType.values())), types,
                "SdkScheduleType 全集须恰被子类覆盖（新增调度类型须同步子类与本锁）");
    }

    /** api 校准策略枚举 ↔ 校验器常量集（值域真相源在校验器）。 */
    @Test
    void calibrationPolicy_vocabularyLockedToValidatorConstants() {
        Set<String> enumNames = new HashSet<>();
        for (SdkCalibrationPolicy policy : SdkCalibrationPolicy.values()) {
            enumNames.add(policy.name());
        }
        assertEquals(PlanParamValidator.CALIBRATION_POLICIES, enumNames,
                "SdkCalibrationPolicy 与校验器校准策略值域漂移");
    }

    /** api 同日优先级枚举 ↔ 校验器常量集。 */
    @Test
    void sameDayPriority_vocabularyLockedToValidatorConstants() {
        Set<String> enumNames = new HashSet<>();
        for (SdkSameDayPriority priority : SdkSameDayPriority.values()) {
            enumNames.add(priority.name());
        }
        assertEquals(PlanParamValidator.SAME_DAY_PRIORITIES, enumNames,
                "SdkSameDayPriority 与校验器同日优先级值域漂移");
    }
}
