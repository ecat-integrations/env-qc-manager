package com.ecat.integration.EnvQualityControlManagerIntegration.tasks;

import com.ecat.integration.EnvCalibrationComposerIntegration.StabilityTrace;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 稳定度轨迹 → execution_log 落库形态（JSON 安全 Map）：分钟以 ISO-8601 串、时长以秒数落键，
 * Duration 的 ISO-8601 duration 形态（"PT…"）不得进日志；null 轨迹返回 null（调用方不落键）。
 *
 * @author coffee
 */
class StabilityTraceLogTest {

    @Test
    void toLogMap_isJsonSafe_isoMinutesAndNumericSeconds() {
        StabilityTrace.Evaluation e = new StabilityTrace.Evaluation(Instant.parse("2026-12-07T00:05:00Z"),
                Arrays.asList(398.1f, 398.2f, 398.0f, 398.3f, 398.2f), 0.0837f, true, "NORMAL", true);
        StabilityTrace trace = new StabilityTrace(StabilityTrace.Outcome.STABLE, Duration.ofSeconds(412),
                Collections.singletonList(e), 5);
        Map<String, Object> m = StabilityTraceLog.toLogMap(trace);
        assertEquals("STABLE", m.get("outcome"));
        assertEquals(412L, m.get("elapsedSeconds"));
        assertEquals(5, m.get("bucketsSeen"));
        @SuppressWarnings("unchecked")
        Map<String, Object> ev = ((List<Map<String, Object>>) m.get("evaluations")).get(0);
        assertEquals("2026-12-07T00:05:00Z", ev.get("atMinute"));
        assertEquals(0.0837f, ev.get("p"));
        assertEquals(Boolean.TRUE, ev.get("stable"));
        assertEquals(5, ((List<?>) ev.get("windowValues")).size());
        String json = JsonUtils.toJsonString(m);
        assertFalse(json.contains("PT"), "Duration 不得以 ISO-8601 duration 形态落库");
        assertNull(StabilityTraceLog.toLogMap(null));
    }
}
