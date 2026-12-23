package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import lombok.Getter;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** 质控类型
 *
 * @author coffee
 */
public enum QualityControlTypeEnum {
    // 展示名用户拍板（2026-09 质控术语统一：校准→检查；2026-12 只检查类型细分：既有三类改「检查及校准」、
    // 新增三类只检查，任何用户可见名称不含「只检查」字样）；code/name/className 是协议与落库契约，绝不随展示名改
    ZERO_CHECK("0", "zero_check", "air.monitor.calibration.zero_check", "零点检查及校准"),
    SPAN_CHECK("1", "span_check", "air.monitor.calibration.span_check", "跨度检查及校准"),
    MULTI_CHECK("2", "multi_check", "air.monitor.calibration.multi_check", "多点检查"),
    PRECISION_CHECK("3", "precision_check", "air.monitor.calibration.precision_check", "精密度检查"),
    ACCURACY_CHECK("4", "accuracy_check", "air.monitor.calibration.accuracy_check", "准确度检查"),
    CONVERSION_CHECK("5", "conversion_check", "air.monitor.calibration.conversion_check", "转换率检查"),
    AUDIT_SPAN_CHECK("6", "audit_span_check", "air.monitor.calibration.audit-span-check", "人工核查"),
    /**
     * 多仪器零点检查及校准（FR-02-14）：一次触发对 N 台分析仪（1~4）同时做零点核查。
     * composer 已接线 ExecutorType.MULTI_ZERO_CHECK：{@code execute(instruments[], 零点参数)}
     * 一次 flow 驱动 N 条独立线（串行下发、统一收尾）、保持单飞模型（同一时刻全局仍只允许
     * 一个校准 flow）。台账 N 行落零点码（与单气零点同报表配对域），multi 身份由
     * flow_type 溯源，逐气子结果经信封（MultiZeroCheckResult）独立判定分发。
     * 族归属：属零点族（isZeroFamily()），同日抑制、报告配对与结果格式化按族判定。
     */
    MULTI_ZERO_CHECK("7", "multi_zero_check", "air.monitor.calibration.multi_zero_check", "多仪器零点检查及校准"),
    /**
     * 零点只检查：不执行自动校准，仅核查零点漂移并落台账。属零点族，同日抑制与
     * 报告配对按族判定，记录行与零点检查及校准同落零点码。
     */
    ZERO_CHECK_ONLY("8", "zero_check_only", "air.monitor.calibration.zero_check_only", "零点检查"),
    /**
     * 跨度只检查：不执行自动校准，仅核查跨度漂移并落台账（计划浓度口径与跨度检查及校准一致）。
     * 属跨度族，与零点族互斥。
     */
    SPAN_CHECK_ONLY("9", "span_check_only", "air.monitor.calibration.span_check_only", "跨度检查"),
    /**
     * 多仪器零点只检查：不执行自动校准，一次触发对 N 台分析仪（1~4）仅核查零点漂移。
     * 台账 N 行落零点族只检查码 8（与单气零点只检查同报表配对域），multi 身份由 flow_type 溯源。
     */
    MULTI_ZERO_CHECK_ONLY("10", "multi_zero_check_only", "air.monitor.calibration.multi_zero_check_only", "多仪器零点检查");

    @Getter
    private final String code;
    @Getter
    private final String name;
    @Getter
    private final String className;
    @Getter
    private final String displayName;

    QualityControlTypeEnum(String code, String name, String className, String displayName) {
        this.code = code;
        this.name = name;
        this.className = className;
        this.displayName = displayName;
    }

    public static Set<String> getAllQualityControlTypeNameSet() {
        return Arrays.stream(values()).map(QualityControlTypeEnum::getName).collect(Collectors.toSet());
    }

    /**
     * 按落库 code（qcm_record.quality_control_type 存数字码）查枚举。
     *
     * @param code 数字码
     * @return 枚举；未知 code 返回 null，由调用方决定回退形态（如导出透传原值），此处不做猜测默认
     */
    public static QualityControlTypeEnum fromCode(String code) {
        for (QualityControlTypeEnum e : values()) {
            if (e.code.equals(code)) {
                return e;
            }
        }
        return null;
    }

    /**
     * 按落库 name 查枚举（qcm_plan.qc_type / qcm_quick_preset.qc_type 词表都是小写 name，V4.1.0 起）。
     * 词表只有 name：枚举常量名（大写）不是合法存储值——未知输入抛出并点名，不猜默认、不大小写归一
     * （归一会把两种词表都放进来，让落库值失去唯一形态）。
     */
    public static QualityControlTypeEnum fromName(String name) {
        for (QualityControlTypeEnum e : values()) {
            if (e.name.equals(name)) {
                return e;
            }
        }
        throw new IllegalArgumentException("不支持的质控类型: " + name);
    }

    /** 零点族：同日抑制、报告配对与分派、结果格式化、执行装配共用这一个定义，不各自硬编码类型名或码。 */
    public boolean isZeroFamily() {
        return this == ZERO_CHECK || this == ZERO_CHECK_ONLY || this == MULTI_ZERO_CHECK || this == MULTI_ZERO_CHECK_ONLY;
    }

    /** 跨度族：与零点族互斥；用途同 isZeroFamily()。 */
    public boolean isSpanFamily() {
        return this == SPAN_CHECK || this == SPAN_CHECK_ONLY;
    }

    /**
     * 只检查族：零点只检查（码 8，多仪器零点只检查台账同落码 8）与跨度只检查（码 9）。
     * 用途=校准后系数展示推导的适用族（只检查任务契约不下发自动校准，校准后系数恒 null
     * 属「未发生校准」而非不可读）——装配面 measurement 与记录详情读出共用本判定。
     */
    public boolean isCheckOnlyFamily() {
        return this == ZERO_CHECK_ONLY || this == SPAN_CHECK_ONLY;
    }

    /**
     * 旧库遗留类型标识（G-STD-4）：历史记录 {@code quality_control_type} 直接存名 {@code "calibration_check"}
     * （臭氧校准设备量值传递记录），新记录一律存数字码。仅报告生成侧比对使用；不作为枚举常量加入，
     * 避免泄漏进计划/任务配置的类型白名单（getAllQualityControlTypeNameSet / PlanParamValidator）。
     */
    public static final String LEGACY_CALIBRATION_CHECK_TYPE = "calibration_check";
}
