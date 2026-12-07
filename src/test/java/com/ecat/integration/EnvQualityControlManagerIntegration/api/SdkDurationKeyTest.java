package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SdkDurationKey 稳定度七键与废弃键契约：键名逐字锁定（枚举常量名 ↔ 内部 camelCase 键）、
 * 废弃常量只增不删（存量消费方编译不断、参数值由校验层拒收）、fromKey 未知键返回空不吞键。
 *
 * @author coffee
 */
class SdkDurationKeyTest {

    @Test
    void sevenNewKeys_carryContractKeyNames_notDeprecated() {
        String[][] expected = {
            {"STABLE_MAX_WAIT_SECONDS", "stableMaxWaitSeconds"}, {"STABLE_WINDOW_SIZE", "stableWindowSize"},
            {"STABLE_THRESHOLD_PPB", "stableThresholdPpb"}, {"VERIFICATION_MAX_WAIT_SECONDS", "verificationMaxWaitSeconds"},
            {"VERIFICATION_WINDOW_SIZE", "verificationWindowSize"}, {"MINUTE_DATA_POLL_SECONDS", "minuteDataPollSeconds"},
            {"MINUTE_DATA_GRACE_SECONDS", "minuteDataGraceSeconds"}};
        for (String[] row : expected) {
            SdkDurationKey k = SdkDurationKey.valueOf(row[0]);
            assertEquals(row[1], k.getKey());
            assertFalse(k.isDeprecated(), row[0]);
        }
    }

    @Test
    void fiveLegacyKeys_markedDeprecated_andRetained() throws Exception {
        // 只增不删：五个废弃常量原地保留，@Deprecated 注解与 deprecated 属性双双在位
        String[] legacy = {"STABLE_TIME_SECONDS", "SAMPLE_COUNT", "SAMPLE_INTERVAL_SECONDS",
                "VERIFICATION_STABLE_TIME_SECONDS", "VERIFICATION_SAMPLE_COUNT"};
        for (String name : legacy) {
            SdkDurationKey k = SdkDurationKey.valueOf(name);
            assertTrue(k.isDeprecated(), name);
            assertNotNull(SdkDurationKey.class.getField(name).getAnnotation(Deprecated.class), name + " 须标 @Deprecated");
        }
        assertEquals(21, SdkDurationKey.values().length, "14 原有 + 7 新增，零删除");
        for (SdkDurationKey k : SdkDurationKey.values()) {
            assertEquals(Arrays.asList(legacy).contains(k.name()), k.isDeprecated(), k.name());
        }
    }

    @Test
    void fromKey_knownKeysResolved_unknownGivesEmpty() {
        assertEquals(Optional.of(SdkDurationKey.STABLE_MAX_WAIT_SECONDS), SdkDurationKey.fromKey("stableMaxWaitSeconds"));
        // 废弃键仍可查到——校验层据此给替代键文案并拒收
        assertEquals(Optional.of(SdkDurationKey.STABLE_TIME_SECONDS), SdkDurationKey.fromKey("stableTimeSeconds"));
        assertEquals(Optional.empty(), SdkDurationKey.fromKey("nope"));
    }
}
