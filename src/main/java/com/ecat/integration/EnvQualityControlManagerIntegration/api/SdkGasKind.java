package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 精密度测定轮的气种角色（闭集）：一轮测定取的是零气还是标气读数。精密度检查单气运行
 * （受检参数在头 {@code instrument}），本词表达的是「轮内读数对着哪种气」而非气种通道。
 *
 * <p>现流程每轮均为标气（composer 精密度每轮 = 零气门控 + 标气取值，落进 measurement
 * 的逐轮读数恒为标气轮），词表现只含 {@link #STANDARD_GAS}——永不出现的词不立，
 * 零气轮形态真实出现时再扩词表。</p>
 *
 * @author coffee
 */
public enum SdkGasKind {

    /** 标气轮（跨度标气下的读数，现流程精密度逐轮读数的形态） */
    STANDARD_GAS
}
