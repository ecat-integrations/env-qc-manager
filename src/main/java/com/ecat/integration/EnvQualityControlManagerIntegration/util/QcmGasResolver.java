package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import com.ecat.integration.EnvCalibrationComposerIntegration.QcGas;

import java.util.Locale;

/**
 * QCM 气种解析单点（设计稿 §1.1：参数码→气种是集成自己的事）：参数存储码/名称 →
 * composer {@link QcGas} 闭集。measurement 装配与内联换算收口的唯一入口，
 * 替换散落的 {@code isCoReportGas(...)}/co 三元词汇判断。
 *
 * <p>映射词汇（与既有报告口径同源）：SO2→SO2、CO→CO、NO2/NO/NOX→NO（NO₂/NOx 走
 * NO 通道，composer 侧既有归一）、O3→O3。质控执行面只有气态通道（PM10/PM2.5 无
 * 质控执行器，QcLiveProcessPayload 同口径），未知码/名一律 {@link IllegalArgumentException}
 * 带原值——逼脏行显形，不猜默认气种（报告域 composerGasKey 的 PM→SO₂ 展示兜底
 * 不收编于此：那是展示口径，不是量契约词汇）。</p>
 *
 * @author coffee
 */
public final class QcmGasResolver {

    private QcmGasResolver() {
    }

    /**
     * 参数存储码（qcm_record.parameter 数字码）或名称（字母名）→ composer 气种。
     *
     * @throws IllegalArgumentException 码/名不可识别（带原值，含 null）
     */
    public static QcGas fromParameter(String parameterCodeOrName) {
        if (parameterCodeOrName == null || parameterCodeOrName.trim().isEmpty()) {
            throw new IllegalArgumentException("质控参数为空，无法解析气种");
        }
        String name = ParameterEnum.getNameByCode(parameterCodeOrName.trim());
        if (name == null) {
            name = parameterCodeOrName.trim();
        }
        switch (name.toUpperCase(Locale.ROOT)) {
            case "SO2":
                return QcGas.SO2;
            case "CO":
                return QcGas.CO;
            case "NO2":
            case "NO":
            case "NOX":
                return QcGas.NO;
            case "O3":
                return QcGas.O3;
            default:
                throw new IllegalArgumentException("未知的质控参数 '" + parameterCodeOrName
                        + "'，无对应气种（合法词汇: SO2/NO2/NO/NOX/O3/CO 或参数码 1/2/3/4）");
        }
    }

    /** 系数通道名（composer DeviceCoefficient.channel：SO2/CO/NO/NOX/O3）→ composer 气种。 */
    public static QcGas fromCoefficientChannel(String channel) {
        if (channel == null || channel.trim().isEmpty()) {
            throw new IllegalArgumentException("系数通道名为空，无法解析气种");
        }
        return fromParameter(channel);
    }
}
