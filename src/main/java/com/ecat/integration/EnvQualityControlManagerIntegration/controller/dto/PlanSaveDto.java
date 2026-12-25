package com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 计划创建 / 编辑共用请求体（FR-01-30 全表校验归 {@code PlanParamValidator}，本 DTO 只承载字段）。
 *
 * <p>校验分两层：Bean Validation 只做结构性护栏（必填/长度，绑定期即拒，与
 * {@code RecordStopDto} 同章法），其余值域/类型矩阵仍单点在 Validator（避免两处规则漂移）。</p>
 *
 * <p>id 为空 = 创建（状态机落 ACTIVE，FR-01-15）；非空 = 编辑（限 ACTIVE/PAUSED，FR-01-19）。
 * 时刻字段用 ISO-8601 字符串承载（解析失败由 Validator 逐条报错，不静默修正）。</p>
 *
 * @author coffee
 */
@Data
public class PlanSaveDto {

    /** 计划 ID；空 = 创建 */
    private Long id;

    /** 计划名称（非空；长度上限单点在 PlanParamValidator 校验器） */
    @NotBlank(message = "计划名称不能为空")
    private String planName;

    /** 质控类型 name（QualityControlTypeEnum，如 zero_check） */
    @NotBlank(message = "质控类型不能为空")
    private String qcType;

    /** 仪器代码列表（单仪器类型恒 1 台；multi 预留多台） */
    @NotEmpty(message = "仪器列表不能为空")
    private List<String> instruments;

    /** 调度类型：DAILY / WEEKLY / MONTHLY / ONCE / INTERVAL */
    @NotBlank(message = "调度类型不能为空")
    private String scheduleType;

    /** 时（0-23） */
    private Integer hour;

    /** 分（0-59） */
    private Integer minute;

    /** INTERVAL：间隔天数（1-1000，INTERVAL 必填；日常核查模板预填 2）。锚点日 anchorDate 由服务端从 planStartTime 派生写入 config，不收 */
    private Integer intervalDays;

    /** WEEKLY：隔周数（1-52；空=每 1 周，与存量无键语义等价；&gt;1 时须提供 planStartTime——周相位锚由其派生） */
    private Integer intervalWeeks;

    /** 校准策略：STANDARD / CALIBRATE_LOW_DRIFT；空=STANDARD（落库 NULL）。仅零点/跨度/多仪器零点类型可设 */
    private String calibrationPolicy;

    /** 同日优先级：NONE / LOW / HIGH；空=NONE（落库 NULL）。计划通用字段，同日同类让位判定用 */
    private String sameDayPriority;

    /** WEEKLY：星期几（1=周一..7=周日），非空 */
    private List<Integer> weekdays;

    /** MONTHLY：每月几号（1-31），非空 */
    private List<Integer> monthDays;

    /** ONCE 模式：IMMEDIATE（立刻）/ SCHEDULED（指定时刻） */
    private String onceMode;

    /** ONCE·SCHEDULED 指定时刻（ISO-8601，须晚于当前时刻，FR-01-13） */
    private String onceAt;

    /** 标气浓度 ppb（span_check / audit_span_check 必填 >0） */
    private BigDecimal concentrationPpb;

    /** 标气流量 L/min（zero_check 拒绝提供；其余可空或 ∈(0,50]） */
    private BigDecimal flowRateLpm;

    /** 量程百分比序列（0~1 升序 ≥2 项；空 = composer 默认序列，FR-01-33） */
    private List<Float> pointPercents;

    /** 设备零点漂移（内部 ppb；界面 CO 为 ppm、其余 ppb，提交时换算）。空 = 按系统配对规则；非空 = 触发时不做配对，来源记 MANUAL */
    private BigDecimal zeroResponseManualPpb;

    /** 阶段时长覆盖（稀疏；key 词汇共 21 个——16 个有效白名单键（含稳定度七键）+ 5 个废弃键（保存即拒收），见 01 §6 参数表，值正整数秒） */
    private Map<String, Object> durationOverrides;

    /** 有效期起（ISO-8601，可空） */
    private String planStartTime;

    /** 有效期止（ISO-8601，可空；两者齐供时 start &lt; end，FR-01-42） */
    private String planEndTime;
}
