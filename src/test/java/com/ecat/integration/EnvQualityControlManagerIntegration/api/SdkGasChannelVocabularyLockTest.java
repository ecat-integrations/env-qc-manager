package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import com.ecat.integration.EnvCalibrationComposerIntegration.QcGas;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QcmGasResolver;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 系数通道词汇锁（设计稿 §1.4 词表收口）：SDK 面通道 {@link SdkGasChannel} 与 composer
 * 系数快照通道词表的一致性。真实值域=composer DeviceCoefficient.channel（单通道气体
 * SO2/CO/O3，NOx 分析仪为 NO 与 NOX 两通道）——质控气种 {@link QcGas} 无 NOX（NO₂/NOx
 * 归一走 NO），故两侧是「气种名逐一包含于通道词表 + NOX 为通道独有」的关系而非集合相等。
 * 本锁为<strong>快照锁</strong>：composer 通道域来自 readDeviceCoefficients 的字面串列、
 * 不可内省，通道域变更（分析仪通道演进）须手工同步本测试的快照集与 SDK 枚举，不同步即红。
 *
 * <p>量化路径锁：每个通道常量经 {@link QcmGasResolver#fromCoefficientChannel} 可解析
 * （系数量化的截距单位/位数依赖此解析），任何通道不可解析=量化路径断裂。</p>
 *
 * @author coffee
 */
class SdkGasChannelVocabularyLockTest {

    /** composer DeviceCoefficient.channel 真实值域（单通道 SO2/CO/O3 + NOx 分析仪 NO/NOX）。 */
    private static final Set<String> COMPOSER_CHANNEL_DOMAIN =
            new TreeSet<>(Arrays.asList("SO2", "CO", "NO", "NOX", "O3"));

    @Test
    void sdkGasChannelConstants_equalComposerChannelDomain() {
        Set<String> channelNames = Arrays.stream(SdkGasChannel.values())
                .map(Enum::name).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(COMPOSER_CHANNEL_DOMAIN, channelNames,
                "SdkGasChannel 与 composer 系数通道词表漂移：两侧必须同步（NOx 分析仪 NO/NOX 双通道）");
    }

    @Test
    void qcGasNames_areAllResolvableChannels() {
        for (QcGas gas : QcGas.values()) {
            assertNotNull(SdkGasChannel.fromStored(gas.name()),
                    "质控气种 " + gas.name() + " 必须有同名通道（系数量化按气种规则）");
            assertEquals(gas, QcmGasResolver.fromCoefficientChannel(gas.name()),
                    "通道 " + gas.name() + " 经气种解析须回到自身气种");
        }
    }

    @Test
    void channelOnlyValue_noxResolvesToNoGas() {
        // NOX 是分析仪独立通道，量化归一 NO 气种（NO₂/NOx 质控统一走 NO 通道的镜像）
        assertEquals(QcGas.NO, QcmGasResolver.fromCoefficientChannel("NOX"));
        assertEquals(SdkGasChannel.NOX, SdkGasChannel.fromStored("NOX"));
        assertTrue(COMPOSER_CHANNEL_DOMAIN.contains("NOX"),
                "NOX 必须在通道真实值域内（ composers DeviceCoefficient 双通道语义）");
    }
}
