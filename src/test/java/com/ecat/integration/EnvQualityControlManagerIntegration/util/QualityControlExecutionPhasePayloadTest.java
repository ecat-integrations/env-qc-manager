package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import com.ecat.integration.EnvCalibrationComposerIntegration.PhaseExecutionRecord;
import com.ecat.integration.EnvCalibrationComposerIntegration.PhaseExecutionStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 阶段时间线状态契约（2026-12-14 客户缺陷：多仪器零点校准中未校准气体的执行详情显示「自动校准」已完成）。
 *
 * <p>状态显式落库链：composer {@link PhaseExecutionRecord#getStatus()} →
 * {@code execution_log.qcPhaseTimelines[].phaseStatus}（前端主路径）→
 * {@link QualityControlExecutionPhasePayload} 读出 state。存量记录缺 phaseStatus 键时回退按时间戳推导。
 * 配对/报告侧 {@code hasCompletedCalibrationPhase} 对 SKIPPED 必须返回 false——否则未校准气体行被误判
 * 「已校准」去取 verificationValue=null 而抛「零点记录缺少可取读数」，同日跨度整批 FAILED。
 */
class QualityControlExecutionPhasePayloadTest {

    private static final Instant T0 = Instant.parse("2026-12-14T10:00:00Z");

    private static List<PhaseExecutionRecord> multiZeroRecords(PhaseExecutionStatus calibrationStatus) {
        return Arrays.asList(
                new PhaseExecutionRecord("prepare", "安全初始化", T0, T0.plusSeconds(5), 5, PhaseExecutionStatus.COMPLETED),
                new PhaseExecutionRecord("check", "零点检查", T0.plusSeconds(5), T0.plusSeconds(60), 60, PhaseExecutionStatus.COMPLETED),
                new PhaseExecutionRecord("calibration", "自动校准（按需子集）",
                        calibrationStatus == PhaseExecutionStatus.COMPLETED ? T0.plusSeconds(60) : null,
                        calibrationStatus == PhaseExecutionStatus.COMPLETED ? T0.plusSeconds(120) : null,
                        61, calibrationStatus),
                new PhaseExecutionRecord("recovery", "设备恢复", T0.plusSeconds(120), T0.plusSeconds(180), 120, PhaseExecutionStatus.COMPLETED));
    }

    @Test
    void qcPhaseTimelines_carriesPhaseStatus() {
        List<Map<String, Object>> rows = QualityControlExecutionLogHelper
                .qcPhaseTimelinesFromPhaseRecords(multiZeroRecords(PhaseExecutionStatus.SKIPPED));
        Map<String, Object> cal = rows.stream().filter(r -> "calibration".equals(r.get("phaseCode"))).findFirst().orElseThrow(AssertionError::new);
        assertEquals("SKIPPED", cal.get("phaseStatus"));
        assertFalse(cal.containsKey("endTimeMillis"));
        Map<String, Object> check = rows.stream().filter(r -> "check".equals(r.get("phaseCode"))).findFirst().orElseThrow(AssertionError::new);
        assertEquals("COMPLETED", check.get("phaseStatus"));
    }

    @Test
    void payload_prefersExplicitPhaseStatus_skippedRendersAsSkipped() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("qcPhaseTimelines", QualityControlExecutionLogHelper
                .qcPhaseTimelinesFromPhaseRecords(multiZeroRecords(PhaseExecutionStatus.SKIPPED)));
        String log = com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils.toJsonString(root);
        List<Map<String, Object>> phases = QualityControlExecutionPhasePayload.phasesFromPersistedTimelines(log, 2);
        Map<String, Object> cal = phases.stream().filter(p -> "calibration".equals(p.get("phaseCode"))).findFirst().orElseThrow(AssertionError::new);
        assertEquals("skipped", cal.get("state"), "显式 SKIPPED 不得被时间戳推导覆盖成 pending/completed");
    }

    @Test
    void payload_legacyRowWithoutPhaseStatus_fallsBackToTimestampDerivation() {
        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put("phaseCode", "calibration");
        legacy.put("phaseName", "自动校准");
        legacy.put("startTimeMillis", T0.toEpochMilli());
        legacy.put("endTimeMillis", T0.plusSeconds(60).toEpochMilli());
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("qcPhaseTimelines", Collections.singletonList(legacy));
        List<Map<String, Object>> phases = QualityControlExecutionPhasePayload.phasesFromPersistedTimelines(
                com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils.toJsonString(root), 2);
        assertEquals("completed", phases.get(0).get("state"), "存量记录缺 phaseStatus 仍按时间戳推导（唯一合法历史边界）");
    }

    @Test
    void hasCompletedCalibrationPhase_falseForSkipped_trueForCompleted() {
        String skipped = com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils.toJsonString(
                Collections.singletonMap("qcPhaseTimelines",
                        QualityControlExecutionLogHelper.qcPhaseTimelinesFromPhaseRecords(multiZeroRecords(PhaseExecutionStatus.SKIPPED))));
        String completed = com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils.toJsonString(
                Collections.singletonMap("qcPhaseTimelines",
                        QualityControlExecutionLogHelper.qcPhaseTimelinesFromPhaseRecords(multiZeroRecords(PhaseExecutionStatus.COMPLETED))));
        assertFalse(QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(skipped),
                "SKIPPED 的 calibration 行不得被当作已校准——否则跨度配对取 verificationValue=null 抛「缺少可取读数」");
        assertTrue(QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(completed));
    }
}
