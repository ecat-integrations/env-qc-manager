package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 稳定度评估结果（设计稿 §1.3 公共积木）：取数阶段「稳定即停」评估的完整结论，
 * 消费方据此还原评估过程（等了多久、按什么窗口、波动多大、逐分钟数据长什么样）。
 *
 * <p>评估窗口 {@code window} 按时间升序给出参与评估的分钟数据；波动 P 与评估耗时同
 * 报告「稳定度评估结论」口径。</p>
 *
 * <p>不变量（锁测试保证）：窗口非空时 {@code samplingMinute} == 窗口末条
 * {@code minute}——「均值的时刻」就是它取值窗口的最新一分钟；窗口为空（结局
 * NOT_EVALUABLE/TIMEOUT，无逐次评估）时 samplingMinute 如实 null。</p>
 *
 * @author coffee
 */
@Value
@Builder
public class SdkStability {

    /** 取数结局（判稳提前结束/到时取值/无可评估窗口） */
    SdkStabilityOutcome outcome;

    /** 波动 P（评估窗口内极差类波动量；无可评估窗口为 null） */
    SdkQuantity fluctuation;

    /** 评估耗时（从开始取数到结束取值） */
    Duration elapsed;

    /** 取值读数所在分钟时标（窗口非空时==窗口末条 minute；无可评估窗口为 null） */
    Instant samplingMinute;

    /** 参与评估的分钟数据窗口（时间升序；无可评估窗口为空列表） */
    List<SdkTimedQuantity> window;
}
