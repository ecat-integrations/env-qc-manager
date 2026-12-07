package com.ecat.integration.EnvQualityControlManagerIntegration.tasks;

import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.integration.EcatCoreRuoyiIntegration.EcatCoreRuoyiIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.QcmExecutionOrchestrator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.QcExecutionRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 人工核查任务的时长映射锁：genGasTime → stableMaxWaitSeconds（取数环节最长等待），
 * stableWindowSize 缺省 5；旧采样三键（stableTimeSeconds/sampleCount/sampleIntervalSeconds）
 * 在「先稳定后停止」分钟均值算法下无语义，不得再写——写了会被时长参数白名单拒绝，人工核查触发直接失败。
 *
 * @author coffee
 */
class EnvQualityControlCustomTaskMappingTest {

    @Test
    void executeImpl_mapsGenGasTimeAndWindowSize_noLegacyKeys() {
        QcmExecutionOrchestrator orchestrator = mock(QcmExecutionOrchestrator.class);
        when(orchestrator.triggerExecution(any(), any(), anyString()))
                .thenReturn(BatchResult.accepted("b", Collections.emptyList(), "r"));
        EnvQualityControlCustomTask task = new EnvQualityControlCustomTask();

        Map<String, Object> parameters = coreParams(orchestrator);
        parameters.put("triggerType", "1");
        parameters.put("qualityControlType", "audit_span_check");
        parameters.put("gas", "SO2");
        parameters.put("genGasTime", 600);
        parameters.put("stableWindowSize", 5);
        parameters.put("genGasConc", 0.2f);
        task.executeImpl(parameters);

        ArgumentCaptor<QcExecutionRequest> req = ArgumentCaptor.forClass(QcExecutionRequest.class);
        verify(orchestrator).triggerExecution(req.capture(), eq(TriggerSource.MANUAL), eq("system"));
        assertEquals(600, req.getValue().getDurationOverrides().get("stableMaxWaitSeconds"));
        assertEquals(5, req.getValue().getDurationOverrides().get("stableWindowSize"));
        assertEquals(new HashSet<>(Arrays.asList("stableMaxWaitSeconds", "stableWindowSize")),
                req.getValue().getDurationOverrides().keySet(), "旧三键不再写");
    }

    @Test
    void executeImpl_windowSizeMissing_defaultsToFive() {
        QcmExecutionOrchestrator orchestrator = mock(QcmExecutionOrchestrator.class);
        when(orchestrator.triggerExecution(any(), any(), anyString()))
                .thenReturn(BatchResult.accepted("b", Collections.emptyList(), "r"));
        EnvQualityControlCustomTask task = new EnvQualityControlCustomTask();

        Map<String, Object> parameters = coreParams(orchestrator);
        parameters.put("triggerType", "1");
        parameters.put("qualityControlType", "audit_span_check");
        parameters.put("gas", "SO2");
        parameters.put("genGasTime", 600);
        parameters.put("genGasConc", 0.2f);
        task.executeImpl(parameters);

        ArgumentCaptor<QcExecutionRequest> req = ArgumentCaptor.forClass(QcExecutionRequest.class);
        verify(orchestrator).triggerExecution(req.capture(), eq(TriggerSource.MANUAL), eq("system"));
        assertEquals(5, req.getValue().getDurationOverrides().get("stableWindowSize"),
                "stableWindowSize 未传时取默认稳定条数 5（旧 quartz 调度参数无此键的形态）");
    }

    /**
     * executeImpl 的编排器获取链每次按 core 现取编排器 bean（任务实例可并发调度，避免字段竞态）：
     * core → registry → ecat-core-ruoyi 集成 → Spring bean，逐环 mock。
     */
    private static Map<String, Object> coreParams(QcmExecutionOrchestrator orchestrator) {
        EcatCore core = mock(EcatCore.class);
        IntegrationRegistry registry = mock(IntegrationRegistry.class);
        EcatCoreRuoyiIntegration ruoyi = mock(EcatCoreRuoyiIntegration.class);
        when(core.getIntegrationRegistry()).thenReturn(registry);
        when(registry.getIntegration("integration-ecat-core-ruoyi")).thenReturn(ruoyi);
        when(ruoyi.getSpringBean(QcmExecutionOrchestrator.class)).thenReturn(orchestrator);
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("core", core);
        return parameters;
    }
}
