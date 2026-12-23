package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcType;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStability;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 稳定度不变量锁（设计稿 §1.1 派生项裁决）：{@code samplingMinute} 与 {@code window}
 * 末条 minute 在窗口非空时必相等（「均值的时刻」就是它取值窗口的最新一分钟）——
 * 窗口由装配推导（第 i 值分钟 = atMinute−(n−1−i) 分钟），推导错位/漏配对即本锁红。
 * 窗口为空（无可评估窗口）时 samplingMinute 如实 null，不在不变量范围内。
 *
 * @author coffee
 */
class SdkStabilityWindowInvariantLockTest {

    @Test
    void samplingMinuteEqualsWindowLastMinute_acrossWindowShapes() {
        // 双分钟窗口
        assertInvariant("{\"outcome\": \"STABLE\", \"elapsedSeconds\": 95,"
                + " \"evaluations\": [{\"atMinute\": \"2026-12-23T08:28:00Z\","
                + " \"windowValues\": [100.5, 300.0], \"p\": 0.5, \"stable\": true}]}");
        // 单分钟窗口（窗口即取值分钟本身）
        assertInvariant("{\"outcome\": \"TIMEOUT\", \"elapsedSeconds\": 200,"
                + " \"evaluations\": [{\"atMinute\": \"2026-12-23T09:45:00Z\","
                + " \"windowValues\": [400.0], \"p\": 1.5, \"stable\": false}]}");
        // 四分钟窗口（窗口跨度 > 2 分钟的形态）
        assertInvariant("{\"outcome\": \"STABLE\", \"elapsedSeconds\": 310,"
                + " \"evaluations\": [{\"atMinute\": \"2026-12-23T10:12:00Z\","
                + " \"windowValues\": [10.0, 10.2, 9.8, 10.1], \"p\": 0.2, \"stable\": true}]}");
        // 多条评估：末次评估承载波动/取值分钟/窗口（取收尾位语义）
        assertInvariant("{\"outcome\": \"STABLE\", \"elapsedSeconds\": 260,"
                + " \"evaluations\": [{\"atMinute\": \"2026-12-23T11:00:00Z\","
                + " \"windowValues\": [50.0, 51.0], \"p\": 0.5, \"stable\": false},"
                + " {\"atMinute\": \"2026-12-23T11:02:00Z\","
                + " \"windowValues\": [50.0, 50.2], \"p\": 0.1, \"stable\": true}]}");
    }

    private static void assertInvariant(String traceJson) {
        QcmRecord record = new QcmRecord();
        record.setId(61L);
        record.setParameter("1");
        record.setExecutionStatus(2);
        record.setQualityControlType("0");
        String log = "{\"result\": {\"deviceStability\": " + traceJson + "}, \"statusMap\": {}}";
        SdkMeasurement m = MeasurementAssembler.assemble(record, SdkQcType.ZERO_CHECK,
                Collections.emptyList(), log, Collections.emptyMap(), null);
        SdkStability stability = ((ZeroCheckMeasurement) m).getStability();
        assertFalse(stability.getWindow().isEmpty(), "夹具须带非空窗口: " + traceJson);
        assertEquals(stability.getSamplingMinute(),
                stability.getWindow().get(stability.getWindow().size() - 1).getMinute(),
                "samplingMinute 必须等于窗口末条 minute: " + traceJson);
        // 逐条分钟按 1 分钟步长倒推，与末条对齐（推导口径锁）
        for (int i = 1; i < stability.getWindow().size(); i++) {
            assertEquals(stability.getWindow().get(i - 1).getMinute()
                            .plusSeconds(60),
                    stability.getWindow().get(i).getMinute(),
                    "窗口分钟须按时间升序且步长 1 分钟: " + traceJson);
        }
        assertTrue(stability.getSamplingMinute() != null);
    }
}
