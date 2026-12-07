package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Getter;

import java.util.Optional;

/**
 * SDK 阶段时长覆盖键（闭域，§3 域 8）：计划参数表键白名单的强类型化——旧契约 key 是裸
 * String，拼错一个字母静默失效（覆盖不生效也不报错），枚举让拼错在编译期暴露。枚举常量名是
 * SCREAMING_SNAKE 裁体，{@link #getKey()} 才是内部 flowParams/计划参数表的实际键（camelCase），
 * 互译收口在 SDK 实现装配边界。
 *
 * <p>值语义分三类：*Seconds/*Rounds/*Count 类须正整数（秒或次数）；稳定条数键
 * （stableWindowSize/verificationWindowSize）须 ≥ 2（单点无稳定度可言）；stableThresholdPpb
 * 是大于 0 的有限数（内部 ppb，可非整数）。白名单的一致性由 SDK 测试对校验器锁定。</p>
 *
 * <p>废弃规则：瞬时采样五键保留常量、标 {@code @Deprecated}（SDK 只增不删，存量消费方编译
 * 不断），但参数值已无语义——校验层经 {@link #fromKey(String)} 命中后按 {@link #isDeprecated()}
 * 拒收并给替代键文案；未知键 fromKey 返回空，由白名单判断报「不在白名单内」，不吞键。</p>
 *
 * @author coffee
 */
public enum SdkDurationKey {

    /** 指令下发后等待时长（秒） */
    COMMAND_DELAY_SECONDS("commandDelaySeconds", false),

    /**
     * @deprecated 取数由「采样前固定等待」改为「稳定即停」，替代键 stableMaxWaitSeconds
     * （校验层收到本键即拒收并提示改用）
     */
    @Deprecated
    STABLE_TIME_SECONDS("stableTimeSeconds", true),

    /**
     * @deprecated 瞬时采样已移除（取数改为 ADM 分钟数据稳定即停），无替代键
     */
    @Deprecated
    SAMPLE_COUNT("sampleCount", true),

    /**
     * @deprecated 瞬时采样已移除（取数改为 ADM 分钟数据稳定即停），无替代键
     */
    @Deprecated
    SAMPLE_INTERVAL_SECONDS("sampleIntervalSeconds", true),

    /** 校准时长（秒） */
    CALIBRATION_TIME_SECONDS("calibrationTimeSeconds", false),

    /**
     * @deprecated 校准后复测改为「稳定即停」（复测段等待用 verificationMaxWaitSeconds），
     * 固定等待语义已移除，无替代键
     */
    @Deprecated
    VERIFICATION_STABLE_TIME_SECONDS("verificationStableTimeSeconds", true),

    /**
     * @deprecated 瞬时采样已移除（复测段改为稳定即停），无替代键
     */
    @Deprecated
    VERIFICATION_SAMPLE_COUNT("verificationSampleCount", true),

    /** 零气打开后延迟（秒） */
    ZERO_GAS_OPEN_DELAY_SECONDS("zeroGasOpenDelaySeconds", false),

    /** 恢复等待时长（秒） */
    RECOVERY_DELAY_SECONDS("recoveryDelaySeconds", false),

    /** 精密度检查轮次（轮） */
    PRECISION_ROUNDS("precisionRounds", false),

    /** 转换率检查轮次（轮） */
    CONVERSION_ROUNDS("conversionRounds", false),

    /** GPT 时间（秒） */
    GPT_TIME_SECONDS("gptTimeSeconds", false),

    /** 多点检查量程百分比序列（0~1 严格升序 ≥2 项） */
    MULTI_POINT_PERCENTS("multiPointPercents", false),

    /** 取数环节最长等待 t（秒）：稳定即停的超时上界，默认 1280 */
    STABLE_MAX_WAIT_SECONDS("stableMaxWaitSeconds", false),

    /** 稳定条数 x：最近 x 条分钟值全部达标判稳，默认 5（≥2） */
    STABLE_WINDOW_SIZE("stableWindowSize", false),

    /** 稳定度阈值（内部 ppb）：窗口内样本标准差小于该值判稳，默认 CO 100、其余 1 */
    STABLE_THRESHOLD_PPB("stableThresholdPpb", false),

    /** 校准后复测段最长等待 t（秒），默认 300 */
    VERIFICATION_MAX_WAIT_SECONDS("verificationMaxWaitSeconds", false),

    /** 复测段稳定条数 x，默认 2（≥2） */
    VERIFICATION_WINDOW_SIZE("verificationWindowSize", false),

    /** 等分钟入库的查询间隔（秒），默认 5（≥1） */
    MINUTE_DATA_POLL_SECONDS("minuteDataPollSeconds", false),

    /** 单条分钟数据就绪宽限（秒）：窗口终点后仍允许等 ADM 物化的时长，默认 60（≥查询间隔且 ≥ 物化下界 15，上线前实测校准） */
    MINUTE_DATA_GRACE_SECONDS("minuteDataGraceSeconds", false),

    /** 准确度检查量程百分比序列（0~1 严格升序 ≥2 项） */
    ACCURACY_POINT_PERCENTS("accuracyPointPercents", false);

    @Getter
    private final String key;

    /** 该键是否已废弃：废弃键保留常量供存量编译，参数值由校验层拒收。 */
    @Getter
    private final boolean deprecated;

    SdkDurationKey(String key, boolean deprecated) {
        this.key = key;
        this.deprecated = deprecated;
    }

    /**
     * 内部键（camelCase）反查枚举：命中返回枚举（废弃键也命中——校验层据此给替代键文案并拒收）；
     * 未命中返回空，由白名单判断报「不在白名单内」，不得静默吞键。
     */
    public static Optional<SdkDurationKey> fromKey(String key) {
        for (SdkDurationKey candidate : values()) {
            if (candidate.key.equals(key)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
