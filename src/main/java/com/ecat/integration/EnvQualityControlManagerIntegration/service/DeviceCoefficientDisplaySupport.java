package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 设备系数快照的展示推导（零点和跨度报告系数行与记录详情读出共用的唯一规则面）。
 *
 * <p>composer 只在校准分支回填校准后系数（slopeAfter/interceptAfter），只检查任务
 * （零点只检查码 8、跨度只检查码 9；多仪器零点只检查台账同落码 8）按契约不下发自动校准，
 * 其校准后系数恒为 null——这是「未发生校准、系数未动」而非「没有值」，报告与详情按
 * 「无」展示会让读者误以为系数不可读。展示推导：只检查记录的 null 校准后系数取校准前值
 * （after := before），校准前值也缺失则维持 null；其它质控类型的 null 维持 null 不猜
 * （校准类任务 after 为 null 只能是快照缺失，不能断定系数未动）。</p>
 *
 * @author coffee
 */
public final class DeviceCoefficientDisplaySupport {

    private DeviceCoefficientDisplaySupport() {
    }

    /**
     * 展示用系数列表：解析 device_coeffs 快照并应用只检查记录的校准后系数推导。
     * <p>NULL/空白快照落空列表（调用方不出行/原样返回）；畸形 JSON 硬抛——报告侧直接失败、
     * 详情读出侧按自身语义回退原串，本类不吞。行内 Map 为解析新实例，推导就地写不回落库串。</p>
     */
    public static List<Map<String, Object>> forDisplay(QcmRecord record) {
        if (record == null || record.getDeviceCoeffs() == null || record.getDeviceCoeffs().trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> coeffs = parse(record.getDeviceCoeffs());
        if (isCheckOnly(record.getQualityControlType())) {
            for (Map<String, Object> coeff : coeffs) {
                deriveNullAfterFromBefore(coeff);
            }
        }
        return coeffs;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> parse(String deviceCoeffsJson) {
        return (List<Map<String, Object>>) (List<?>) JsonUtils.parseList(deviceCoeffsJson, Map.class);
    }

    /** 只检查任务判定：台账码 8（零点只检查，含多仪器零点只检查行）与 9（跨度只检查）。 */
    private static boolean isCheckOnly(String typeCode) {
        QualityControlTypeEnum type = QualityControlTypeEnum.fromCode(typeCode);
        return type == QualityControlTypeEnum.ZERO_CHECK_ONLY || type == QualityControlTypeEnum.SPAN_CHECK_ONLY;
    }

    /** 校准后 null 逐键取校准前值（斜率/截距各判各的）；校准前也缺失则两键维持 null。 */
    private static void deriveNullAfterFromBefore(Map<String, Object> coeff) {
        if (coeff.get("slopeAfter") == null) {
            coeff.put("slopeAfter", coeff.get("slopeBefore"));
        }
        if (coeff.get("interceptAfter") == null) {
            coeff.put("interceptAfter", coeff.get("interceptBefore"));
        }
    }
}
