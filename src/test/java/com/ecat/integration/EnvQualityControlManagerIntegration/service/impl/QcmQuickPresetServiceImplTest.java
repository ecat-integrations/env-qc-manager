package com.ecat.integration.EnvQualityControlManagerIntegration.service.impl;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmQuickPreset;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmQuickPresetMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.PlanParamValidator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.QcmExecutionOrchestrator;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.BatchResult;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.QcExecutionRequest;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.dto.TriggerSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 快捷一次性质控服务的词表与仪器派生契约（2026-12-15 e2e 条目静态审查抓出的缺陷链回归锁）。
 *
 * <p>预设 qc_type 词表 = 枚举小写 name（与 qcm_plan 同源），解析走 {@link QualityControlTypeEnum#fromName}
 * 而非枚举常量 valueOf；校验器对单参数类型要求恰 1 台仪器，故创建/编辑/发起都在校验前按参数派生仪器，
 * 单参数预设的 instruments 列保持为空（契约语义），弹窗不必也不该带 instruments。
 * 校验器用真实现（规则纯函数），mapper/编排器 mock。
 */
class QcmQuickPresetServiceImplTest {

    private final QcmQuickPresetMapper mapper = mock(QcmQuickPresetMapper.class);
    private final QcmExecutionOrchestrator orchestrator = mock(QcmExecutionOrchestrator.class);
    private final QcmQuickPresetServiceImpl service =
            new QcmQuickPresetServiceImpl(mapper, new PlanParamValidator(), orchestrator);

    private static QcmQuickPreset preset(String parameter, String qcType) {
        QcmQuickPreset p = new QcmQuickPreset();
        p.setId(1L);
        p.setParameter(parameter);
        p.setQcType(qcType);
        p.setPresetName("t-" + qcType);
        p.setEnabled(1);
        p.setFlowRateLpm(new BigDecimal("4.0"));
        return p;
    }

    private QcExecutionRequest capturedRequest() {
        ArgumentCaptor<QcExecutionRequest> cap = ArgumentCaptor.forClass(QcExecutionRequest.class);
        verify(orchestrator).triggerExecution(cap.capture(), eq(TriggerSource.QUICK), eq("admin"));
        return cap.getValue();
    }

    // ==================== 发起 ====================

    @Test
    void execute_multiPreset_lowercaseType_usesChosenInstruments_andTriggersAsQuick() {
        QcmQuickPreset p = preset(QcmQuickPreset.MULTI_PARAMETER, "multi_zero_check_only");
        when(mapper.selectById(1L)).thenReturn(p);
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.QUICK), eq("admin"))).thenReturn(mock(BatchResult.class));

        service.execute(1L, Arrays.asList("SO2", "CO"), "admin");

        QcExecutionRequest req = capturedRequest();
        assertEquals(Arrays.asList("SO2", "CO"), req.getInstruments(), "多仪器类型用发起时所选仪器");
        assertEquals("multi_zero_check_only", req.getQcType());
        assertNull(req.getPlanId(), "快捷发起不经计划，planId 为空");
    }

    @Test
    void execute_singleParamPreset_lowercaseType_derivesInstrumentFromParameter() {
        QcmQuickPreset p = preset("1", "zero_check_only");
        when(mapper.selectById(1L)).thenReturn(p);
        when(orchestrator.triggerExecution(any(), eq(TriggerSource.QUICK), eq("admin"))).thenReturn(mock(BatchResult.class));

        service.execute(1L, null, "admin");

        assertEquals(Collections.singletonList("SO2"), capturedRequest().getInstruments(), "单参数类型仪器=预设参数（代码 1→SO2）");
    }

    @Test
    void execute_multiPreset_withoutChosenInstruments_rejectsBeforeOrchestrator() {
        QcmQuickPreset p = preset(QcmQuickPreset.MULTI_PARAMETER, "multi_zero_check");
        when(mapper.selectById(1L)).thenReturn(p);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.execute(1L, null, "admin"));
        assertTrue(ex.getMessage().contains("1~4"), ex.getMessage());
        verifyNoInteractions(orchestrator);
    }

    @Test
    void execute_disabledPreset_rejects() {
        QcmQuickPreset p = preset("1", "zero_check_only");
        p.setEnabled(0);
        when(mapper.selectById(1L)).thenReturn(p);
        assertThrows(IllegalArgumentException.class, () -> service.execute(1L, null, "admin"));
        verifyNoInteractions(orchestrator);
    }

    // ==================== 创建 / 编辑：单参数预设不必带 instruments ====================

    @Test
    void create_singleParamPresetWithoutInstruments_validatesWithDerivedInstrument_andStoresNullInstruments() {
        QcmQuickPreset p = preset("1", "zero_check_only");
        p.setId(null);

        service.create(p, "admin");

        verify(mapper).insert(p);
        assertNull(p.getInstruments(), "单参数预设 instruments 列保持为空（契约语义）");
        assertEquals("zero_check_only", p.getQcType(), "落库词表=小写 name");
        verifyNoInteractions(orchestrator);
    }

    @Test
    void update_singleParamPreset_bodyWithoutInstruments_validatesWithDerivedInstrument() {
        QcmQuickPreset current = preset("1", "zero_check_only");
        QcmQuickPreset body = preset("1", "zero_check_only");
        body.setPresetName("renamed");
        when(mapper.selectById(1L)).thenReturn(current);

        service.update(body, "admin");

        verify(mapper).updateById(body);
        assertNull(body.getInstruments());
        verifyNoInteractions(orchestrator);
    }

    @Test
    void update_multiPreset_bodyWithoutInstruments_fallsBackToStoredInstruments() {
        QcmQuickPreset current = preset(QcmQuickPreset.MULTI_PARAMETER, "multi_zero_check_only");
        current.setInstruments("[\"SO2\",\"CO\"]");
        QcmQuickPreset body = preset(QcmQuickPreset.MULTI_PARAMETER, "multi_zero_check_only");
        body.setPresetName("renamed");
        when(mapper.selectById(1L)).thenReturn(current);

        service.update(body, "admin");

        verify(mapper).updateById(body);
        assertEquals("[\"SO2\",\"CO\"]", body.getInstruments(), "多仪器预设编辑未改仪器时沿用库内仪器");
    }

    @Test
    void update_multiPreset_noInstrumentsAnywhere_rejects() {
        QcmQuickPreset current = preset(QcmQuickPreset.MULTI_PARAMETER, "multi_zero_check_only");
        when(mapper.selectById(1L)).thenReturn(current);
        QcmQuickPreset body = preset(QcmQuickPreset.MULTI_PARAMETER, "multi_zero_check_only");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.update(body, "admin"));
        assertTrue(ex.getMessage().contains("1~4"), ex.getMessage());
        verify(mapper, never()).updateById(any());
    }

    @Test
    void create_uppercaseEnumConstantAsQcType_rejectedWithTypeNameInMessage() {
        QcmQuickPreset p = preset("1", "ZERO_CHECK_ONLY");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.create(p, "admin"));
        assertTrue(ex.getMessage().contains("ZERO_CHECK_ONLY"), ex.getMessage());
        verify(mapper, never()).insert(any());
    }

    // ==================== 枚举按小写 name 查找 ====================

    @Test
    void fromName_resolvesLowercaseName_rejectsConstantNameAndUnknown() {
        assertEquals(QualityControlTypeEnum.ZERO_CHECK_ONLY, QualityControlTypeEnum.fromName("zero_check_only"));
        assertThrows(IllegalArgumentException.class, () -> QualityControlTypeEnum.fromName("ZERO_CHECK_ONLY"),
                "词表是枚举 name，枚举常量名不是合法存储值");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> QualityControlTypeEnum.fromName("nope"));
        assertTrue(ex.getMessage().contains("nope"), ex.getMessage());
    }
}
