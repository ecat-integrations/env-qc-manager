package com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto;

import lombok.Data;

import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

/**
 * 自定义质控（审核跨度核查）立即执行请求体（旧 @RequestBody Map 的 DTO 化，
 * 数值字段由 Jackson 自动完成串→数值转换）。采样参数自分钟均值读数改造起为
 * stableWindowSize（稳定条数）；旧 readDataCount/readDataSpan 在「先稳定后停止」
 * 算法下无语义，已移除——本模块页面是唯一调用方。
 *
 * @author coffee
 */
@Data
public class AuditSpanCheckDto {

    /** 目标气体（如 SO2/NO/CO/O3） */
    @NotNull(message = "gas不能为空")
    private String gas;

    /** 生成标气时间（秒；映射为取数环节最长等待，稳定度下限见共享校验器） */
    @NotNull(message = "genGasTime不能为空")
    @Min(value = 0, message = "genGasTime必须>=0")
    private Integer genGasTime;

    /** 稳定条数——最近多少条分钟值波动低于阈值即判稳定 */
    @NotNull(message = "stableWindowSize不能为空")
    @Min(value = 2, message = "stableWindowSize必须>=2")
    private Integer stableWindowSize;

    /** 标气浓度（界面 ppm，必须为正数；提交后换算 ppb=×1000 进执行链） */
    @NotNull(message = "genGasConc不能为空")
    @DecimalMin(value = "0", inclusive = false, message = "genGasConc必须大于0")
    private Float genGasConc;

    /** 标气入口名称 */
    private String stdGasInPortName;

    /** 目标流量（L/min，可空） */
    private Double targetFlowLpm;
}
