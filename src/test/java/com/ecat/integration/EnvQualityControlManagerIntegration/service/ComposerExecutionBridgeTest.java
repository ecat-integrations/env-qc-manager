package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvCalibrationComposerIntegration.EnvCalibrationComposerIntegration;
import com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorResultBase;
import com.ecat.integration.EnvCalibrationComposerIntegration.ExecutorType;
import com.ecat.integration.EnvCalibrationComposerIntegration.MinuteStatValue;
import com.ecat.integration.EnvCalibrationComposerIntegration.ReadingSourceResolver;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.support.FakeReadingSourceResolver;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 桥接四参入口直通与替身契约：5.0.0 唯一执行入口（解析器必传），空 flowParams 走空 Map、
 * 无「不带参数」分支；FakeReadingSourceResolver 锁端口契约（无源抛异常、替身只回预置分钟）。
 *
 * @author coffee
 */
class ComposerExecutionBridgeTest {

    @Test
    void execute_passesResolverAndParamsThroughUnchanged() {          // 四参是唯一调用形态
        EnvCalibrationComposerIntegration composer = mock(EnvCalibrationComposerIntegration.class);
        CompletableFuture<ExecutorResultBase> future = CompletableFuture.completedFuture(new ExecutorResultBase(true, false));
        when(composer.execute(any(ExecutorType.class), anyString(), any(Map.class), any(ReadingSourceResolver.class))).thenReturn(future);
        FakeReadingSourceResolver fake = new FakeReadingSourceResolver();
        Map<String, Object> params = Collections.singletonMap("spanConcentrationPpb", 0f);
        Object out = ComposerExecutionBridge.execute(composer, ExecutorType.ZERO_CHECK, "so2", params, fake);
        assertSame(future, out);
        verify(composer).execute(same(ExecutorType.ZERO_CHECK), eq("so2"), same(params), same(fake));
        // 空 flowParams 传空 Map：不存在「不带参数」的调用分支
        ComposerExecutionBridge.execute(composer, ExecutorType.ZERO_CHECK, "so2", new HashMap<>(), fake);
        verify(composer).execute(same(ExecutorType.ZERO_CHECK), eq("so2"), argThat(Map::isEmpty), same(fake));
    }

    @Test
    void fakeHonoursPortContract_returnsPresetSource_throwsOnMissingDevice_andReadsOnlyPresetMinutes() {
        FakeReadingSourceResolver.MinuteTable table = new FakeReadingSourceResolver.MinuteTable();
        Instant m0 = Instant.parse("2026-12-07T08:00:00Z");
        table.put("logicdevice.so2", "so2", m0, 1.0f).put("logicdevice.so2", "so2", m0.plusSeconds(120), 3.0f);   // 08:01 未预置=未入库
        FakeReadingSourceResolver fake = new FakeReadingSourceResolver().withSource("logicdevice.so2", table);
        assertSame(table, fake.resolve("logicdevice.so2"));
        assertThrows(IllegalStateException.class, () -> fake.resolve("logicdevice.co"), "无可用数据源抛异常，不返回 null");
        List<MinuteStatValue> values = table.read("logicdevice.so2", "so2", m0, 3);
        assertEquals(Arrays.asList(m0, m0.plusSeconds(120)), values.stream().map(MinuteStatValue::getMinute).collect(Collectors.toList()));
        assertEquals(3.0f, values.get(1).getValue(), 0f);
        assertTrue(table.read("logicdevice.so2", "so2", m0.plusSeconds(180), 5).isEmpty());
    }
}
