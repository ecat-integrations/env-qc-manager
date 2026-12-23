package com.ecat.integration.EnvQualityControlManagerIntegration.schedule;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Value;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * schedule_config JSON → {@link ScheduleSpec} 解析 helper（04 §2 结构：
 * {hour, minute, weekdays[], monthDays[], onceMode, onceAt}，
 * INTERVAL 形态另含 {intervalDays, anchorDate}，WEEKLY 另含 {intervalWeeks}（存量无键=1，见下），
 * 另可内嵌 planStart/planEnd 覆盖空列值）。
 *
 * <p>应用场景：调度器每轮 fire/misfire 后重算 next_fire_time 时，把 qcm_plan 行的
 * schedule_config 字符串解析回 spec 交给 {@link ScheduleCalculator}。解析失败抛
 * {@link IllegalArgumentException}（严格模式，不猜默认值）。SDK 读回侧经
 * {@link #parseConfig} 复用同一套解析器（同一 JSON 只有一套解析器）：ONCE·IMMEDIATE 行
 * onceAt 为空、进不了 {@link ScheduleSpec} 的必填集，SDK 拿 {@link ParsedConfig} 自行装配。</p>
 *
 * @author coffee
 */
public final class ScheduleSpecs {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ScheduleSpecs() {
    }

    /**
     * 解析计划行为调度值对象。
     *
     * @param scheduleType 计划行 schedule_type 列（DAILY/WEEKLY/MONTHLY/ONCE，config 内不含 type）
     * @param scheduleConfigJson schedule_config 列原文（jsonb 转字符串）
     * @param planStartFallback 计划行 plan_start_time 列；config 内嵌 planStart 优先
     * @param planEndFallback 计划行 plan_end_time 列；config 内嵌 planEnd 优先
     */
    public static ScheduleSpec fromConfig(String scheduleType, String scheduleConfigJson,
                                          Instant planStartFallback, Instant planEndFallback) {
        ParsedConfig parsed = parseConfig(scheduleType, scheduleConfigJson);
        JsonNode config = parsed.getConfig();
        try {
            return ScheduleSpec.builder()
                    .type(parsed.getType())
                    .hour(parsed.intField("hour", 0))
                    .minute(parsed.intField("minute", 0))
                    // INTERVAL 两参数由保存侧装配恒写入，这里不设默认值：缺失即坏行，
                    // 交 ScheduleSpec 构造期按「必填集合」拦截（严格模式，不猜默认）
                    .intervalDays(parsed.intField("intervalDays", 0))
                    .anchorDate(parsed.instantField("anchorDate"))
                    .weekdays(parsed.intSet("weekdays"))
                    // WEEKLY intervalWeeks：统一调度模型上线前的存量行 config 无此键，
                    // 而彼时 WEEKLY 只有「每周」一种语义，无键与 intervalWeeks=1 完全等价
                    // （=1 时周相位恒命中，锚不参与）——这是全链路唯一解析兼容点，据此归一为 1；
                    // 新保存行由保存侧恒写该键，不依赖此默认
                    .intervalWeeks(parsed.intField("intervalWeeks", 1))
                    .monthDays(parsed.intSet("monthDays"))
                    .onceAt(parsed.instantField("onceAt"))
                    .planStartTime(firstNonNull(parsed.instantField("planStart"), planStartFallback))
                    .planEndTime(firstNonNull(parsed.instantField("planEnd"), planEndFallback))
                    .build();
        } catch (IllegalArgumentException e) {
            // 包装带上类型与原文片段，定位坏行不丢上下文（非法值校验抛自 ScheduleSpec 构造期）
            throw new IllegalArgumentException("invalid schedule_config for " + scheduleType
                    + ": " + scheduleConfigJson + " (" + e.getMessage() + ")", e);
        }
    }

    /**
     * 公共解析入口：类型 + config 原始节点（含 onceMode 显式键的严格读取器）。
     * 保存链（fromConfig → ScheduleSpec）与 SDK 读回（调度对象工厂）共用，坏 JSON/未知
     * 类型即抛 {@link IllegalArgumentException}，不做第二套解析。
     */
    public static ParsedConfig parseConfig(String scheduleType, String scheduleConfigJson) {
        if (scheduleType == null || scheduleType.isEmpty()) {
            throw new IllegalArgumentException("schedule_type is required to parse schedule_config");
        }
        return new ParsedConfig(parseType(scheduleType), parse(scheduleConfigJson));
    }

    /** 解析产物：调度类型 + config 原始节点；字段读取器与 {@link #fromConfig} 同一套严格口径。 */
    @Value
    public static class ParsedConfig {

        ScheduleType type;
        JsonNode config;

        /** 严格整数读取（类型不符即坏行，不做静默串换算）。 */
        public int intField(String field, int defaultValue) {
            JsonNode node = config.get(field);
            if (node == null || node.isNull()) {
                return defaultValue;
            }
            if (!node.isInt()) {
                throw new IllegalArgumentException(field + " must be an integer: " + node);
            }
            return node.asInt();
        }

        /** 严格整数集读取（缺键/null/非数组返回 null，元素非整数即坏行）。 */
        public Set<Integer> intSet(String field) {
            JsonNode node = config.get(field);
            if (node == null || node.isNull() || !node.isArray()) {
                return null;
            }
            Set<Integer> values = new HashSet<>();
            for (JsonNode item : node) {
                if (!item.isInt()) {
                    throw new IllegalArgumentException(field + " must contain integers only: " + item);
                }
                values.add(item.asInt());
            }
            return values;
        }

        /** 严格 ISO-8601 时刻读取（缺键/null 返回 null，非串/解析失败即坏行）。 */
        public Instant instantField(String field) {
            JsonNode node = config.get(field);
            if (node == null || node.isNull()) {
                return null;
            }
            if (!node.isTextual()) {
                throw new IllegalArgumentException(field + " must be an ISO-8601 string: " + node);
            }
            try {
                return Instant.parse(node.asText());
            } catch (Exception e) {
                throw new IllegalArgumentException(field + " is not ISO-8601: " + node.asText(), e);
            }
        }

        /**
         * onceMode 显式键原样（IMMEDIATE/SCHEDULED，保存链对 ONCE 恒写入）；缺键返回 null
         * （存量/外部行，语义由读取方按 onceAt 推断），词汇外值不在此拦——读取方按坏行处理。
         */
        public String onceMode() {
            JsonNode node = config.get("onceMode");
            return node == null || node.isNull() ? null : node.asText();
        }
    }

    private static JsonNode parse(String json) {
        if (json == null || json.isEmpty()) {
            throw new IllegalArgumentException("schedule_config is required to build ScheduleSpec");
        }
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException("schedule_config is not valid JSON: " + json, e);
        }
    }

    private static ScheduleType parseType(String scheduleType) {
        try {
            return ScheduleType.valueOf(scheduleType);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown schedule_type: " + scheduleType, e);
        }
    }

    private static Instant firstNonNull(Instant a, Instant b) {
        return a != null ? a : b;
    }
}
