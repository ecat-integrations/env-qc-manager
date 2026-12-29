package com.ecat.integration.EnvQualityControlManagerIntegration.service;

/**
 * IQcmCustomService
 *
 * @author caohongbo
 * @version 1.0
 */
public interface IQcmCustomService {


    /**
     * 立即执行人工核查任务（audit_span_check）：触发前先跑共享参数校验器（与计划/SDK 同一口径），
     * 校验不过同步拒绝、不落记录；通过才进入任务执行链。
     *
     * @param gas 目标气体参数名
     * @param genGasTime 通气时长（秒，映射为取数环节最长等待）
     * @param stableWindowSize 稳定条数——最近多少条分钟值波动低于阈值即判稳定
     * @param genGasConc 标气浓度（界面 ppm，提交换算 ppb=×1000）
     * @param targetFlowLpm 目标流量 L/min（可空走默认）
     * @param triggerUser 登录用户名（触发人留痕，与计划手动触发同一取法；经任务链进
     *                    execution_log.params.triggerUser 与记录触发人列）
     * @return null=已受理；非 null=拒绝/失败原因（原样透给 REST 调用方展示）
     */
    String executeCustomAuditCheck(String gas, int genGasTime, int stableWindowSize, float genGasConc, Double targetFlowLpm, String triggerUser);
}
