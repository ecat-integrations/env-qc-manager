package com.ecat.integration.EnvQualityControlManagerIntegration.tasks;

import com.ecat.integration.EnvCalibrationComposerIntegration.AuditCheckResult;
import com.ecat.integration.EnvCalibrationComposerIntegration.AuditCheckResultItem;
import com.ecat.integration.EnvCalibrationComposerIntegration.StabilityTrace;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 人工核查结果项的判定轨迹落键：每项 stability 与 checkData 同下标对齐；无数据项
 * （轨迹为 null，NO_DATA 未取数）不落 stability 键、不落 null 占位。
 *
 * @author coffee
 */
class EnvQualityControlCustomTaskConstructResultTest {

    /** 本用例轨迹收集器：auditItem 按调用序登记轨迹（与项同下标），随 setStabilities 一次挂上。 */
    private final List<StabilityTrace> traces = new ArrayList<>();

    @Test
    void constructResult_auditItems_carryStabilityAtSameIndex_noDataItemHasNoKey() {
        EnvQualityControlCustomTask task = new EnvQualityControlCustomTask();
        AuditCheckResult result = new AuditCheckResult();
        AuditCheckResultItem withData =
                auditItem(398.765f, "2026-12-07T00:20:00Z", trace(StabilityTrace.Outcome.STABLE, 300, 1));
        AuditCheckResultItem noData = auditItem(null, "2026-12-07T00:21:00Z", null);
        result.setDeviceValues(Arrays.asList(withData, noData));
        result.setStabilities(new ArrayList<>(traces));
        Map<String, Object> root = resultOf(task.constructResult(null, Collections.emptyMap(), result,
                QualityControlTypeEnum.AUDIT_SPAN_CHECK.getCode(), -1L));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) root.get("result");
        assertEquals("STABLE", ((Map<String, Object>) rows.get(0).get("stability")).get("outcome"));
        assertEquals(300L, ((Number) ((Map<String, Object>) rows.get(0).get("stability"))
                .get("elapsedSeconds")).longValue());
        assertFalse(rows.get(1).containsKey("stability"), "无数据项不落 null 占位");
    }

    /**
     * 人工核查项夹具：轨迹可为 null（无数据项）；checkTime 串为 Z 形态，按 composer 语义
     * 取 UTC 墙钟入 LocalDateTime。
     */
    private AuditCheckResultItem auditItem(Float checkData, String checkTimeUtc, StabilityTrace trace) {
        AuditCheckResultItem item = new AuditCheckResultItem();
        item.setCheckData(checkData);
        item.setCheckTime(Instant.parse(checkTimeUtc).atZone(ZoneOffset.UTC).toLocalDateTime());
        traces.add(trace);
        return item;
    }

    /** 轨迹夹具：outcome/耗时秒/评估条数按用例需要生成，评估内容本身对日志键断言无关。 */
    private static StabilityTrace trace(StabilityTrace.Outcome outcome, long elapsedSeconds, int evaluations) {
        List<StabilityTrace.Evaluation> evals = new ArrayList<>(evaluations);
        for (int i = 0; i < evaluations; i++) {
            evals.add(new StabilityTrace.Evaluation(
                    Instant.parse("2026-12-07T00:05:00Z").plusSeconds(60L * i),
                    Collections.singletonList(398f), 0.05f,
                    outcome == StabilityTrace.Outcome.STABLE, "NORMAL", true));
        }
        return new StabilityTrace(outcome, Duration.ofSeconds(elapsedSeconds), evals, evaluations);
    }

    /** execution_log JSON → 根 Map（人工核查的 result 是列表，取根后再按键取）。 */
    private static Map<String, Object> resultOf(String executionLogJson) {
        return QualityControlExecutionLogHelper.parseRootMap(executionLogJson);
    }
}
