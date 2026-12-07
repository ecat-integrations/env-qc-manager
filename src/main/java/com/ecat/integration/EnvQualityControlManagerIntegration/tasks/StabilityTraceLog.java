package com.ecat.integration.EnvQualityControlManagerIntegration.tasks;

import com.ecat.integration.EnvCalibrationComposerIntegration.StabilityTrace;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * composer 稳定度判定轨迹 → execution_log 的 JSON 安全 Map（与判定键契约同词汇：
 * {@code outcome/elapsedSeconds/bucketsSeen/evaluations[]{atMinute,windowValues,p,stable,valid,statusesSummary}}）。
 *
 * <p>落库形态换算是本类存在的唯一理由：Instant 直接进 Jackson 会按 bean 字段拆解成
 * epochSecond/nano 对象，故分钟以 ISO-8601 串落键；Duration 会以 ISO-8601 duration 形态
 * （"PT…"）落库，故耗时以秒数落键。</p>
 *
 * @author coffee
 */
public final class StabilityTraceLog {

    private StabilityTraceLog() {
    }

    /**
     * @return JSON 安全 Map；null 轨迹返回 null，调用方不落键（键缺失不落 null 占位）
     */
    public static Map<String, Object> toLogMap(StabilityTrace trace) {
        if (trace == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("outcome", trace.getOutcome().name());
        m.put("elapsedSeconds", trace.getElapsed().getSeconds());
        m.put("bucketsSeen", trace.getBucketsSeen());
        List<Map<String, Object>> evaluations = new ArrayList<>(trace.getEvaluations().size());
        for (StabilityTrace.Evaluation e : trace.getEvaluations()) {
            Map<String, Object> ev = new LinkedHashMap<>();
            ev.put("atMinute", e.getAtMinute().toString());
            ev.put("windowValues", new ArrayList<>(e.getWindowValues()));
            ev.put("p", e.getP());
            ev.put("stable", e.isStable());
            ev.put("valid", e.isValid());
            ev.put("statusesSummary", e.getStatusesSummary());
            evaluations.add(ev);
        }
        m.put("evaluations", evaluations);
        return m;
    }
}
