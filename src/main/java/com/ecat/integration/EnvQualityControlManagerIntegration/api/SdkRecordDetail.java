package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 单条记录报告级明细（D15 清单逐字段，FR-03-14/15）：外部仅凭本对象即可生成质控报告，
 * 含 execution_log 解析出的阶段时间线与触发时参数快照。
 *
 * @author coffee
 */
@Value
@Builder
public class SdkRecordDetail {

    /** 记录 ID */
    long recordId;

    /** 批次标识 */
    String batchId;

    /** 关联计划 ID（SDK 直接触发无计划时为 null） */
    Long planId;

    /** 质控类型（历史遗留行不在词汇域内时如实为 null） */
    SdkQcType qcType;

    /** 受检仪器 */
    SdkInstrument instrument;

    /** 触发源 */
    SdkTriggerSource triggerSource;

    /** 触发者（REMOTE=来源名 / MANUAL=用户名 / SCHEDULED=system） */
    String triggerUser;

    /** 执行开始时间 */
    Instant startTime;

    /** 执行结束时间（未结束时为 null） */
    Instant endTime;

    /** 执行状态码（qcm_record.execution_status int 编码，与 {@link #executionStatusName} 同值异形） */
    int executionStatus;

    /** 执行状态（中文展示由调用方自行 switch） */
    SdkExecutionStatus executionStatusName;

    /** 结构化失败原因（无结构化原因的行——运行中/成功/启动期失败——为 null，人读细节走 resultEvaluation） */
    SdkFailureReason failureReason;

    /** 监测数据（仪器读数） */
    BigDecimal monitoringData;

    /** 标准值（标气浓度） */
    BigDecimal standardValue;

    /** 计算值 */
    BigDecimal calculatedValue;

    /** 结果评定（成功通过/未通过/失败原因文字） */
    String resultEvaluation;

    /** 阶段时间线（execution_log 的 qcPhaseTimelines 解析；无记录时为空列表） */
    List<PhaseTimeline> phaseTimelines;

    /** 触发时参数快照（record_snapshot JSON 解析为 Map；无快照时为空 Map） */
    Map<String, Object> recordSnapshot;

    /** 阶段时间线条目：预估时长 + 实际起止（按需跳过的相位无结束时间）。 */
    @Value
    @Builder
    public static class PhaseTimeline {

        /** 阶段代码（如 calibration / READ_SAMPLES） */
        String phaseId;

        /** 阶段展示名（如 读数） */
        String phaseName;

        /** 预估时长秒 */
        Long estimatedSeconds;

        /** 执行状态（COMPLETED/SKIPPED/ACTIVE/PENDING/FAILED；存量历史行为 null） */
        String status;

        /** 实际开始时间（历史行缺失时为 null） */
        Instant start;

        /** 实际结束时间（按需跳过/进行中的相位为 null） */
        Instant end;
    }
}
