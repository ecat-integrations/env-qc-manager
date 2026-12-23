package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 质控类型词汇锁（设计稿 D2）：SDK 面词汇 {@link SdkQcType} 与内部产品枚举
 * {@link QualityControlTypeEnum} 的常量集必须一致——产品新增类型而 SDK 未同步（或反向）
 * 时本锁红，词汇漂移在编译面暴露而不是在运行期翻译处炸。
 *
 * @author coffee
 */
class SdkQcTypeVocabularyLockTest {

    @Test
    void sdkQcTypeConstants_equalInternalEnumConstants() {
        Set<String> sdkNames = Arrays.stream(SdkQcType.values())
                .map(Enum::name).collect(Collectors.toCollection(TreeSet::new));
        Set<String> internalNames = Arrays.stream(QualityControlTypeEnum.values())
                .map(Enum::name).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(internalNames, sdkNames,
                "SdkQcType 与 QualityControlTypeEnum 常量集漂移：两侧必须同步新增/删除质控类型");
    }
}
