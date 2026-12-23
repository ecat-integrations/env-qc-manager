package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * SDK 校准策略词汇（闭域）：零点/跨度/多仪器零点三类校准流程的漂移判定与校准动作策略，
 * 与计划保存校验器常量集同词汇（锁测试钉住）。null=STANDARD（计划列缺省语义）。
 *
 * <p>适用性：只检查类型无校准段，提供即被保存校验拒绝（与 REST 同一校验器，消息逐字一致）；
 * 人工核查与其余类型不适用（校验器显式拒绝，非默认 STANDARD）。</p>
 *
 * @author coffee
 */
public enum SdkCalibrationPolicy {

    /**
     * 标准判定（HJ 819）：低偏差合格——|漂移| ≤ 通过限不校准，仅（通过限, 校准限] 自动校准
     */
    STANDARD,

    /**
     * 低偏差也校：合格区内同样执行校准动作（漂移更小仍校，保证系数新鲜）
     */
    CALIBRATE_LOW_DRIFT
}
