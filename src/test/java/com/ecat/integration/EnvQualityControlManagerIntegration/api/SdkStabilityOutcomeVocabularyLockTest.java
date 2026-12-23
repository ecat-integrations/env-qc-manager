package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import com.ecat.integration.EnvCalibrationComposerIntegration.StabilityTrace;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 稳定度结局词汇锁：SDK 面 {@link SdkStabilityOutcome} 常量集必须覆盖 composer
 * {@link StabilityTrace.Outcome} 的结局原词（STABLE/TIMEOUT）——composer 轨迹结局演进
 * 而 SDK 未跟（折叠入口会对新原词抛 IAE）时本锁先红。SDK 面多出的 UNSTABLE/NOT_EVALUABLE
 * 是折叠产物而非原词，不要求反向包含。
 *
 * @author coffee
 */
class SdkStabilityOutcomeVocabularyLockTest {

    @Test
    void sdkStabilityOutcome_coversComposerTraceOutcomeVocabulary() {
        Set<String> sdkNames = Arrays.stream(SdkStabilityOutcome.values())
                .map(Enum::name).collect(Collectors.toCollection(TreeSet::new));
        for (StabilityTrace.Outcome outcome : StabilityTrace.Outcome.values()) {
            assertTrue(sdkNames.contains(outcome.name()),
                    "composer 轨迹结局原词 " + outcome.name() + " 必须被 SdkStabilityOutcome 覆盖（折叠入口按原词先验）");
        }
        // 折叠入口对原词先验：两个原词都必须能通过词汇校验（配合有无评估折叠成四形态）
        for (StabilityTrace.Outcome outcome : StabilityTrace.Outcome.values()) {
            SdkStabilityOutcome.fromTrace(outcome.name(), true);
            SdkStabilityOutcome.fromTrace(outcome.name(), false);
        }
    }
}
