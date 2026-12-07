package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.integration.EnvAirDeviceManagerIntegration.EnvAirDeviceManagerIntegration;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.AirDeviceDataSdk;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.SdkParamKey;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.SdkStatRow;
import com.ecat.integration.EnvAirDeviceManagerIntegration.support.AdmIntervalMode;
import com.ecat.integration.EnvAirDeviceManagerIntegration.support.StatGranularity;
import com.ecat.integration.EnvCalibrationComposerIntegration.MinuteStatSourceException;
import com.ecat.integration.EnvCalibrationComposerIntegration.MinuteStatValue;
import com.ecat.integration.EnvCalibrationComposerIntegration.ReadingSourceResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 桥接内嵌 ADM 分钟数据源适配器：后时标换算唯一且正确（查询右移一分钟、返回行归一窗口起点）、
 * statuses 原样透传不聚合、查询失败包成带设备/属性/窗口/原因的源异常、解析器预检失败语义。
 *
 * @author coffee
 */
class ComposerExecutionBridgeAdmAdapterTest {
    private static final Instant M = Instant.parse("2026-12-07T08:00:00Z");
    private static final String ADM_COORDINATE = "com.ecat:integration-env-air-device-manager";
    private AirDeviceDataSdk sdk;
    private EcatCore core;
    private IntegrationRegistry registry;
    private EnvAirDeviceManagerIntegration adm;

    @BeforeEach
    void setUp() {
        sdk = mock(AirDeviceDataSdk.class);
        core = mock(EcatCore.class);
        registry = mock(IntegrationRegistry.class);
        adm = mock(EnvAirDeviceManagerIntegration.class);
        when(core.getIntegrationRegistry()).thenReturn(registry);
        when(registry.getIntegration(ADM_COORDINATE)).thenReturn(adm);
        when(adm.getAirDeviceDataSdk()).thenReturn(sdk);
    }

    @Test
    void queryUsesBackLabelAndNormalisesToWindowStart() {            // 后时标换算
        when(sdk.queryStat(anyList(), eq(StatGranularity.MINUTE), eq(AdmIntervalMode.BACK), any(), any()))
                .thenReturn(Collections.singletonList(row(Instant.parse("2026-12-07T08:03:00Z"), 12.5, "AirMassUnit.UGM3", true, Collections.singletonList("NORMAL"), 9)));
        List<MinuteStatValue> values = new ComposerExecutionBridge.AdmMinuteStatSourceAdapter(sdk).read("logicdevice.so2", "so2", M, 5);
        ArgumentCaptor<Instant> start = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> end = ArgumentCaptor.forClass(Instant.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SdkParamKey>> params = ArgumentCaptor.forClass((Class) List.class);
        verify(sdk).queryStat(params.capture(), eq(StatGranularity.MINUTE), eq(AdmIntervalMode.BACK), start.capture(), end.capture());
        assertEquals(Instant.parse("2026-12-07T08:01:00Z"), start.getValue(), "窗口起点 08:00 的那一分钟对应 data_time 08:01 的行");
        assertEquals(Instant.parse("2026-12-07T08:06:00Z"), end.getValue(), "5 分钟窗口的查询止于 08:06（不含）");
        assertEquals("logicdevice.so2", params.getValue().get(0).getLogicDeviceUniqueId());
        assertEquals("so2", params.getValue().get(0).getAttrId());
        assertEquals(1, values.size(), "未入库的分钟不在结果中（只返回有行的分钟）");
        assertEquals(Instant.parse("2026-12-07T08:02:00Z"), values.get(0).getMinute(), "返回行归一为窗口起点");
        assertEquals(12.5f, values.get(0).getValue(), 0f);
        assertEquals("AirMassUnit.UGM3", values.get(0).getUnit());     // 单位原样透传，换算在 composer
        assertTrue(values.get(0).isValid());
        assertEquals("NORMAL", values.get(0).getStatuses());
        assertEquals(9, values.get(0).getSampleCount());
    }

    @Test
    void statuses_passedThroughAsSdkEnumNameList_noAggregation() {   // 透传 SDK statuses，不做众数/聚合
        when(sdk.queryStat(anyList(), any(), any(), any(), any())).thenReturn(Arrays.asList(
                row(M.plusSeconds(60), 1.0, "u", false, Arrays.asList("ZERO_CALIBRATION", "INVALID"), 3),
                row(M.plusSeconds(120), 2.0, "u", true, Collections.emptyList(), 1),
                row(M.plusSeconds(180), 3.0, "u", true, null, 1)));
        List<MinuteStatValue> values = new ComposerExecutionBridge.AdmMinuteStatSourceAdapter(sdk).read("logicdevice.so2", "so2", M, 3);
        assertEquals("ZERO_CALIBRATION,INVALID", values.get(0).getStatuses(), "SDK 枚举名列表原样逗号连接，不聚合不改写");
        assertEquals("", values.get(1).getStatuses(), "空列表透传为空串");
        assertNull(values.get(2).getStatuses(), "null 透传为 null");
    }

    @Test
    void zeroMinuteCountReturnsEmptyWithoutTouchingSdk() {          // 零宽窗守卫
        // 尚无任何已关闭分钟（minuteCount=0）的窗口在本端语义下是空集：直接返回空列表不触 SDK——
        // 0 宽窗映射出的 start==end 在 SDK validate（start 须 < end）下不可表达，真实链路必被拒
        when(sdk.queryStat(anyList(), any(), any(), any(), any())).thenReturn(Collections.emptyList());
        List<MinuteStatValue> values = new ComposerExecutionBridge.AdmMinuteStatSourceAdapter(sdk)
                .read("logicdevice.so2", "so2", M, 0);
        assertTrue(values.isEmpty());
        verifyNoInteractions(sdk);
    }

    @Test
    void negativeMinuteCountThrowsWithoutTouchingSdk() {            // 负宽窗守卫
        // 负值是上游算术缺陷外溢（映射出 start>end 的倒挂窗）：明确抛 IllegalArgumentException 带
        // 全窗口上下文（设备/属性/起点/条数），不静默吞也不触 SDK
        when(sdk.queryStat(anyList(), any(), any(), any(), any())).thenReturn(Collections.emptyList());
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> new ComposerExecutionBridge.AdmMinuteStatSourceAdapter(sdk).read("logicdevice.so2", "so2", M, -1));
        for (String part : Arrays.asList("logicdevice.so2", "so2", "2026-12-07T08:00:00Z", "minuteCount=-1")) {
            assertTrue(ex.getMessage().contains(part), ex.getMessage());
        }
        verifyNoInteractions(sdk);
    }

    @Test
    void backLabelIsTheSingleIntervalConstant() throws IllegalAccessException {
        List<Field> modes = Arrays.stream(ComposerExecutionBridge.AdmMinuteStatSourceAdapter.class.getDeclaredFields())
                .filter(f -> Modifier.isStatic(f.getModifiers()) && f.getType() == AdmIntervalMode.class)
                .collect(Collectors.toList());
        assertEquals(1, modes.size(), "时标模式为单一常量");
        modes.get(0).setAccessible(true);   // 私有常量需显式放开可读
        assertEquals(AdmIntervalMode.BACK, modes.get(0).get(null));
    }

    @Test
    void queryFailureBecomesSourceException_causePreserved() {
        IllegalStateException cause = new IllegalStateException("db down");
        when(sdk.queryStat(anyList(), any(), any(), any(), any())).thenThrow(cause);
        MinuteStatSourceException ex = assertThrows(MinuteStatSourceException.class,
                () -> new ComposerExecutionBridge.AdmMinuteStatSourceAdapter(sdk).read("logicdevice.so2", "so2", M, 5));
        assertTrue(ex.getMessage().contains("logicdevice.so2") && ex.getMessage().contains("so2"));
        assertTrue(ex.getMessage().contains("2026-12-07T08:00:00Z") && ex.getMessage().contains("db down"));
        assertSame(cause, ex.getCause());
    }

    @Test
    void resolver_admMissingOrNotReady_throwsWithReason_admLoadedBindsAdapter() {   // 预检失败语义
        when(registry.getIntegration(ADM_COORDINATE)).thenReturn(null);
        assertEquals("分钟数据源不可用：ADM 集成(com.ecat:integration-env-air-device-manager)未加载",
                assertThrows(IllegalStateException.class, () -> ComposerExecutionBridge.admReadingSourceResolver(core)).getMessage());
        when(registry.getIntegration(ADM_COORDINATE)).thenReturn(adm);
        // doThrow/doReturn 语法：when(mock.m()) 形态重打桩时实参求值会重放当前已注册的
        // thenThrow 而真抛，do 语法不经方法调用、无重放（真实契约：未就绪即抛，不返回 null）
        doThrow(new IllegalStateException("ADM 数据 SDK 未初始化")).when(adm).getAirDeviceDataSdk();
        assertTrue(assertThrows(IllegalStateException.class, () -> ComposerExecutionBridge.admReadingSourceResolver(core))
                .getMessage().startsWith("分钟数据源不可用：ADM 数据 SDK 未就绪"),
                "真实路径的异常也带统一前缀");
        doReturn(sdk).when(adm).getAirDeviceDataSdk();
        Object resolver = ComposerExecutionBridge.admReadingSourceResolver(core);
        assertTrue(((ReadingSourceResolver) resolver).resolve("logicdevice.so2") instanceof ComposerExecutionBridge.AdmMinuteStatSourceAdapter);
    }

    /** SDK 分钟桶行夹具（设备/属性固定本测试气路，其余按参数）。 */
    private static SdkStatRow row(Instant dataTime, double value, String unit, boolean valid,
                                  List<String> statuses, long totalCount) {
        return SdkStatRow.builder()
                .logicDeviceUniqueId("logicdevice.so2").attrId("so2")
                .dataTime(dataTime).value(value).unit(unit).valid(valid)
                .statuses(statuses).totalCount(totalCount)
                .build();
    }
}
