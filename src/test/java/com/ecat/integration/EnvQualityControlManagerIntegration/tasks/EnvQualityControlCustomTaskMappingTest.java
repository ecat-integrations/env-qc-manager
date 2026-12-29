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
import static org.junit.jupiter.api.Assertions.assertTrue;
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
     * 标气入口配置项已整面删除（5.x 编排器固定走跨度口，选项自 2026-05-14 起无效果）：
     * 已删除键即使传枚举外的垃圾值也必须过任务配置校验——core 只校验已声明项，
     * 若该项仍在声明里，StringEnumValidator 会拒掉垃圾值使校验失败。
     */
    @Test
    void configDefinition_stdGasInPortItemDropped_unknownKeyPassesValidation() {
        EnvQualityControlCustomTask task = new EnvQualityControlCustomTask();

        // 其余键全合法，仅被删键传枚举外垃圾值——若该项仍在声明里，StringEnumValidator 会拒；
        // 声明已删则未知键被忽略，校验通过
        Map<String, Object> config = new HashMap<>();
        config.put("triggerType", "1");
        config.put("taskType", "1");
        config.put("qualityControlType", "audit_span_check");
        config.put("gas", "SO2");
        config.put("genGasTime", 600);
        config.put("stableWindowSize", 5);
        config.put("genGasConc", 0.2f);
        config.put("stdGasInPortName", "hasdf 不存在的口");
        assertTrue(task.getConfigDefinition().validateConfig(config),
                "stdGasInPortName 声明已删：未知键传枚举外值也不得报错（ruoyi 旧任务仍传该键）");
    }

    /**
     * ruoyi 旧定时任务 QualityControCustomTask 固定传 stdGasInPortName（连同已废弃的
     * readDataCount/readDataSpan）——任务链对这些遗留键整体容忍，触发照常受理不失败。
     */
    @Test
    void executeImpl_legacyQuartzParamsWithStdGasInPort_stillAccepted() {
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
        // ruoyi 旧任务 QualityControCustomTask.run 的遗留键形态（只读不识别、不失败）
        parameters.put("stdGasInPortName", "采样口");
        parameters.put("readDataCount", 3);
        parameters.put("readDataSpan", 5);
        task.executeImpl(parameters);

        ArgumentCaptor<QcExecutionRequest> req = ArgumentCaptor.forClass(QcExecutionRequest.class);
        verify(orchestrator).triggerExecution(req.capture(), eq(TriggerSource.MANUAL), eq("system"));
        assertEquals(600, req.getValue().getDurationOverrides().get("stableMaxWaitSeconds"),
                "遗留键不影响时长映射");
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
