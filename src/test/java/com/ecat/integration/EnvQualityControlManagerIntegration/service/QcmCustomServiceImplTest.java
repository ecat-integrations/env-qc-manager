package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.core.Task.TaskExecutor;
import com.ecat.integration.EcatCoreRuoyiIntegration.EcatCoreRuoyiIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.EnvQualityControlManagerIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.impl.QcmCustomServiceImpl;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.EnvQualityControlCustomTask;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 人工核查 REST 触发链的共享校验器前置锁（A1）：页面链此前不跑 PlanParamValidator，
 * 低于稳定度下限的通气时长同步返回成功、执行期才在 composer 抛错变 FAILED、原因只在日志——
 * 现在触发前对映射后的时长覆盖跑同一校验器，拒绝消息原样透给调用方且不落记录；
 * 合法值照常受理（真实任务链 mock 编排器）。定时任务（quartz）路径不经过本服务、不受影响。
 *
 * @author coffee
 */
class QcmCustomServiceImplTest {

    /** genGasTime=180（低于默认窗口下限 430）→ 同步拒绝且消息可读，不触碰执行链（不落记录）。 */
    @Test
    void executeCustomAuditCheck_rejectsBelowStableFloor_withReadableMessage() {
        EcatCore core = mock(EcatCore.class);
        QcmCustomServiceImpl service = serviceWith(core, null);

        String rejectMessage = service.executeCustomAuditCheck("SO2", 180, 5, 0.2f, null, "zhangsan");

        assertNotNull(rejectMessage, "校验不过必须拒绝（旧形态返回布尔成功）");
        assertTrue(rejectMessage.contains("430"), "消息含合规下限（默认窗口 5 → 430 秒）：" + rejectMessage);
        assertTrue(rejectMessage.contains("180"), "消息含实际值：" + rejectMessage);
        // 拒绝发生在触碰执行链之前——不落记录、不占执行器
        verifyNoInteractions(core);
    }

    /**
     * 合法值照常受理（返回 null=无拒绝消息），映射后的参数进入真实任务链；
     * 登录用户名须一路穿透到编排器触发（此前缺失 → triggerUser 落 system，
     * 记录列表显示「手动触发 system」查不到操作人）。
     */
    @Test
    void executeCustomAuditCheck_acceptsLegalValues_throughRealTaskChain() {
        QcmExecutionOrchestrator orchestrator = mock(QcmExecutionOrchestrator.class);
        when(orchestrator.triggerExecution(any(), any(), anyString()))
                .thenReturn(BatchResult.accepted("b", Collections.emptyList(), "r"));

        EcatCore core = mock(EcatCore.class);
        IntegrationRegistry registry = mock(IntegrationRegistry.class);
        EnvQualityControlManagerIntegration taskManagement = mock(EnvQualityControlManagerIntegration.class);
        TaskExecutor taskExecutor = mock(TaskExecutor.class);
        EnvQualityControlCustomTask task = new EnvQualityControlCustomTask();
        when(core.getIntegrationRegistry()).thenReturn(registry);
        when(registry.getIntegration("integration-env-qc-manager")).thenReturn(taskManagement);
        when(taskManagement.getTaskExecutor()).thenReturn(taskExecutor);
        when(taskExecutor.getTask("EnvQualityControlCustomTask")).thenReturn(task);
        QcmCustomServiceImpl service = serviceWith(core, null);
        EcatCoreRuoyiIntegration ruoyi = mock(EcatCoreRuoyiIntegration.class);
        when(registry.getIntegration("integration-ecat-core-ruoyi")).thenReturn(ruoyi);
        when(ruoyi.getSpringBean(QcmExecutionOrchestrator.class)).thenReturn(orchestrator);

        String rejectMessage = service.executeCustomAuditCheck("SO2", 600, 5, 0.2f, null, "zhangsan");

        assertNull(rejectMessage, "合法值无拒绝消息（受理）");
        verify(taskExecutor).getTask("EnvQualityControlCustomTask");
        // 真实任务实例：入参经 Task.lastParameters 断言（真链路真参数，非 mock 行为）
        Map<String, Object> params = task.getLastParameters();
        assertEquals(600, params.get("genGasTime"));
        assertEquals(5, params.get("stableWindowSize"));
        assertEquals("audit_span_check", params.get("qualityControlType"));
        assertEquals("zhangsan", params.get("user"), "登录用户名须进执行参数（触发人留痕源头）");
        assertFalse(params.containsKey("stdGasInPortName"),
                "标气入口选项已删（编排器固定跨度口），执行参数不得再带该键");
        verify(orchestrator).triggerExecution(any(), eq(com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource.MANUAL), eq("zhangsan"));
    }

    /** 装配被测服务；validator 用 Spring 同款无参构造（系统时钟，稳定度规则与部署一致）。 */
    private static QcmCustomServiceImpl serviceWith(EcatCore core, PlanParamValidator validator) {
        QcmCustomServiceImpl service = new QcmCustomServiceImpl();
        setField(service, "core", core);
        setField(service, "validator", validator != null ? validator : new PlanParamValidator());
        return service;
    }

    private static void setField(Object target, String name, Object value) {
        try {
            java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("字段注入失败: " + name, e);
        }
    }
}
