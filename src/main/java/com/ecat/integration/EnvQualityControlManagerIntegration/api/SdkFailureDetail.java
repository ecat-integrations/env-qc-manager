package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 执行失败/异常的叙述细节（头信息，非量，来源=execution_log statusMap）：人读错误消息、
 * 结果消息与缺失设备清单。执行成功且无异常时整个 {@code failureDetail} 为 null——
 * 「没有失败叙述」与「失败叙述为空」不混；行内的缺项（如未产缺失设备清单）各自如实 null。
 *
 * @author coffee
 */
@Value
@Builder
public class SdkFailureDetail {

    /** 异常消息（statusMap.errorMessage；未产为 null） */
    String errorMessage;

    /** 结果消息（statusMap.resultMessage，如「零点检查不通过」类判定叙述；未产为 null） */
    String resultMessage;

    /** 缺失设备清单（枚举名串，如 TARGET_ANALYZER/CALIBRATOR；statusMap 未产该键为 null——
     *  不给空列表冒充「有清单」） */
    List<String> missingDevices;
}
