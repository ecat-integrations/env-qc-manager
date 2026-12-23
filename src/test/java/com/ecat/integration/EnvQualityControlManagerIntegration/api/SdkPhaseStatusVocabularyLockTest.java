package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import com.ecat.integration.EnvCalibrationComposerIntegration.PhaseExecutionStatus;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 阶段状态词汇锁：SDK 面 {@link SdkPhaseStatus} 与 composer {@link PhaseExecutionStatus}
 * 常量集一致——composer 相位状态词汇演进（增删状态）而 SDK 未同步（或反向）时本锁红，
 * 词汇漂移在测试面暴露而不是在装配期 IAE 才发现。
 *
 * @author coffee
 */
class SdkPhaseStatusVocabularyLockTest {

    @Test
    void sdkPhaseStatusConstants_equalComposerEnumConstants() {
        Set<String> sdkNames = Arrays.stream(SdkPhaseStatus.values())
                .map(Enum::name).collect(Collectors.toCollection(TreeSet::new));
        Set<String> composerNames = Arrays.stream(PhaseExecutionStatus.values())
                .map(Enum::name).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(composerNames, sdkNames,
                "SdkPhaseStatus 与 composer PhaseExecutionStatus 常量集漂移：两侧必须同步");
    }

    @Test
    void fromStored_roundTripsEveryComposerValue() {
        for (PhaseExecutionStatus status : PhaseExecutionStatus.values()) {
            assertEquals(SdkPhaseStatus.valueOf(status.name()),
                    SdkPhaseStatus.fromStored(status.name()),
                    "composer 状态 " + status.name() + " 必须可直译为 SDK 枚举");
        }
    }
}
