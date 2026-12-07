package com.ecat.integration.EnvQualityControlManagerIntegration.service.impl;

import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IIntegrationTaskManagement;
import com.ecat.core.Task.Task;
import com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto.PlanSaveDto;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmCustomService;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.PlanParamValidator;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.EnvQualityControlCustomTask;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.FlowDefaults;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * QcmCustomServiceImpl：人工核查页面「立即执行」入口。
 * 触发前先跑共享校验器（PlanParamValidator，与计划保存/SDK 触发同一口径）——此前该链不校验，
 * 低于稳定度下限的通气时长同步返回成功、执行期才在 composer 抛错变 FAILED、原因只在日志；
 * 现在校验不过同步把消息原样透给调用方且不落记录。定时任务（quartz）不经本服务、不受影响。
 *
 * @author caohongbo
 * @version 1.0
 */

@Service
public class QcmCustomServiceImpl implements IQcmCustomService {

    @Autowired
    private EcatCore core;

    /** 与计划/SDK 共用的参数校验器（单点口径；时长映射复用任务侧单点定义防两处漂移）。 */
    @Autowired
    private PlanParamValidator validator;

    protected final Logger log = LoggerFactory.getLogger(this.getClass());

    /**
     * 立即执行人工核查任务：共享校验器前置 + 原任务执行链。
     *
     * @param gas 气体类型
     * @param genGasTime 通气时间，单位秒（映射为取数环节最长等待）
     * @param stableWindowSize 稳定条数——最近多少条分钟值波动低于阈值即判稳定
     * @param genGasConc 生成气体浓度，界面 ppm（校验与执行按 ppb=ppm×1000 同式换算）
     *
     * @return null=已受理；非 null=拒绝/失败原因（原样透给调用方）
     */
    @Override
    public String executeCustomAuditCheck(String gas, int genGasTime, int stableWindowSize, float genGasConc, String stdGasInPortName, Double targetFlowLpm) {

        double flow = targetFlowLpm != null && !targetFlowLpm.isNaN() ? targetFlowLpm : FlowDefaults.DEFAULT_TARGET_FLOW_LPM;

        // 触发前预检（拒绝不落记录）：按任务侧同一映射装校验入参——只校验器认执行参数域
        PlanSaveDto check = new PlanSaveDto();
        check.setQcType(QualityControlTypeEnum.AUDIT_SPAN_CHECK.getName());
        check.setInstruments(Collections.singletonList(gas));
        check.setConcentrationPpb(BigDecimal.valueOf(genGasConc * 1000.0f));
        check.setFlowRateLpm(BigDecimal.valueOf(flow));
        check.setDurationOverrides(EnvQualityControlCustomTask.durationOverridesOf(genGasTime, stableWindowSize));
        List<String> errors = validator.validateExecutionParams(check);
        if (!errors.isEmpty()) {
            String rejectMessage = String.join("; ", errors);
            log.info("executeCustomAuditCheck rejected: gas={}, genGasTime={}, stableWindowSize={}, reason={}",
                    gas, genGasTime, stableWindowSize, rejectMessage);
            return rejectMessage;
        }

        Map<String, Object> parameters = new HashMap<>();
        parameters.put("triggerType", "1");  // 触发类型
        parameters.put("qualityControlType", "audit_span_check");  // 质控类型
        parameters.put("core", core);
        parameters.put("gas", gas);  // 气体类型
        parameters.put("genGasTime", genGasTime);  // 通气时间
        parameters.put("stableWindowSize", stableWindowSize);  // 稳定条数（分钟值口径）
        parameters.put("genGasConc", genGasConc);  // 数据浓度
        if (stdGasInPortName == null || stdGasInPortName.trim().isEmpty()) {
            stdGasInPortName = FlowDefaults.DEFAULT_STD_GAS_IN_PORT_NAME;
        }
        parameters.put("stdGasInPortName", stdGasInPortName);  // 标气入口
        parameters.put("targetFlowLpm", flow);

        // 调用原版的执行任务的代码
        try {
            log.info("executeCustomAuditCheck, gas: {}, genGasTime: {}, stableWindowSize: {}, genGasConc: {}, stdGasInPortName: {}, targetFlowLpm: {}", gas, genGasTime, stableWindowSize, genGasConc, stdGasInPortName, flow);
            IIntegrationTaskManagement envQualityControlCustomTask = (IIntegrationTaskManagement) core.getIntegrationRegistry()
                    .getIntegration("integration-env-qc-manager");
            Task wantedTask = envQualityControlCustomTask.getTaskExecutor().getTask("EnvQualityControlCustomTask");
            wantedTask.execute(parameters);
            log.info("executeCustomAuditCheck, gas: {}, genGasTime: {}, stableWindowSize: {}, genGasConc: {}, stdGasInPortName: {}, targetFlowLpm: {}, execute success", gas, genGasTime, stableWindowSize, genGasConc, stdGasInPortName, flow);
            return null;
        } catch (RuntimeException e) {
            log.error("executeCustomAuditCheck, gas: {}, genGasTime: {}, stableWindowSize: {}, genGasConc: {}, stdGasInPortName: {}, targetFlowLpm: {}, execute failed, error: {}", gas, genGasTime, stableWindowSize, genGasConc, stdGasInPortName, flow, e.getMessage());
            String message = e.getMessage();
            return message == null || message.trim().isEmpty() ? "人工核查任务执行失败" : message;
        }
    }

}
