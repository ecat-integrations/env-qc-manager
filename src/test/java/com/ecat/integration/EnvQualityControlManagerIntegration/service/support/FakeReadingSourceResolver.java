package com.ecat.integration.EnvQualityControlManagerIntegration.service.support;

import com.ecat.core.State.Unit.AirVolumeUnit;
import com.ecat.integration.EnvCalibrationComposerIntegration.MinuteStatSource;
import com.ecat.integration.EnvCalibrationComposerIntegration.MinuteStatValue;
import com.ecat.integration.EnvCalibrationComposerIntegration.ReadingSourceResolver;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * composer 读数源解析器的测试替身（只进 test scope）：按逻辑设备预置分钟数据源，
 * 未预置设备的 resolve 抛 IllegalStateException（与端口契约同款——替身若静默回 null
 * 会掩盖被测代码的契约破裂）。
 *
 * @author coffee
 */
public final class FakeReadingSourceResolver implements ReadingSourceResolver {
    private final Map<String, MinuteStatSource> byDevice = new HashMap<>();

    public FakeReadingSourceResolver withSource(String logicDeviceUniqueId, MinuteStatSource source) {
        byDevice.put(logicDeviceUniqueId, source);
        return this;
    }

    @Override
    public MinuteStatSource resolve(String logicDeviceUniqueId) {
        MinuteStatSource source = byDevice.get(logicDeviceUniqueId);
        if (source == null) {
            // 与端口契约同款：没有可用数据源就抛，不返回 null
            throw new IllegalStateException("FakeReadingSourceResolver 未配置设备的分钟数据源: " + logicDeviceUniqueId);
        }
        return source;
    }

    /** 内存分钟表：按（设备, 属性, 窗口起点分钟）预置；未预置的分钟读不到（= 未入库）。 */
    public static final class MinuteTable implements MinuteStatSource {
        private final Map<String, NavigableMap<Instant, MinuteStatValue>> table = new HashMap<>();

        public MinuteTable put(String logicDeviceUniqueId, String attrId, Instant minute, float value) {
            table.computeIfAbsent(logicDeviceUniqueId + "/" + attrId, k -> new TreeMap<>())
                    .put(minute, MinuteStatValue.builder().minute(minute).value(value).unit(AirVolumeUnit.PPB.getFullUnitString())
                            .valid(true).statuses("NORMAL").sampleCount(10).build());
            return this;
        }

        @Override
        public List<MinuteStatValue> read(String logicDeviceUniqueId, String attrId, Instant fromMinute, int minuteCount) {
            NavigableMap<Instant, MinuteStatValue> minutes =
                    table.getOrDefault(logicDeviceUniqueId + "/" + attrId, new TreeMap<>());
            return new ArrayList<>(minutes.subMap(fromMinute, true, fromMinute.plusSeconds(minuteCount * 60L), false).values());
        }
    }
}
