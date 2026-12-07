package com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import javax.validation.ConstraintViolation;
import javax.validation.Validation;
import javax.validation.Validator;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * controller 入参 DTO 的 bean 校验注解行为单测（校验失败路径与 ruoyi 全局异常前的字段级 message 一致）。
 *
 * @author coffee
 */
public class DtoValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private static Set<String> messages(Set<? extends ConstraintViolation<?>> violations) {
        Set<String> msgs = new HashSet<>();
        for (ConstraintViolation<?> v : violations) {
            msgs.add(v.getMessage());
        }
        return msgs;
    }

    @Test
    public void recordStop_nullId_rejected() {
        RecordStopDto dto = new RecordStopDto();
        Set<String> msgs = messages(validator.validate(dto));
        assertEquals(java.util.Collections.singleton("id不能为空"), msgs);
    }


    @Test
    public void auditSpanCheck_missingAndOutOfRangeFields_rejected() {
        AuditSpanCheckDto dto = new AuditSpanCheckDto();
        dto.setGenGasTime(-1);
        dto.setStableWindowSize(5);
        dto.setGenGasConc(0f);
        Set<String> msgs = messages(validator.validate(dto));
        assertTrue(msgs.contains("gas不能为空"));
        assertTrue(msgs.contains("genGasTime必须>=0"));
        assertTrue(msgs.contains("genGasConc必须大于0"));
        assertTrue(msgs.contains("genGasConc不能为空") == false);
    }

    @Test
    public void auditSpanCheck_validDto_passes() {
        AuditSpanCheckDto dto = validAuditDto();
        dto.setStdGasInPortName("port1");
        dto.setTargetFlowLpm(2.0);
        assertTrue(validator.validate(dto).isEmpty());
    }

    @Test
    public void auditSpanCheck_stableWindowSize_requiredMinTwo() {
        // 稳定条数是人工核查在新算法下的唯一采样参数：缺失拒绝、小于 2 拒绝、5（默认）通过
        AuditSpanCheckDto dto = validAuditDto();
        dto.setStableWindowSize(null);
        assertTrue(messages(validator.validate(dto)).contains("stableWindowSize不能为空"));
        dto.setStableWindowSize(1);
        assertTrue(messages(validator.validate(dto)).contains("stableWindowSize必须>=2"));
        dto.setStableWindowSize(5);
        assertTrue(validator.validate(dto).isEmpty());
    }

    /** 全字段合规的最小请求体（专测单字段时排除其它违例干扰）。 */
    private static AuditSpanCheckDto validAuditDto() {
        AuditSpanCheckDto dto = new AuditSpanCheckDto();
        dto.setGas("SO2");
        dto.setGenGasTime(600);
        dto.setStableWindowSize(5);
        dto.setGenGasConc(0.5f);
        return dto;
    }

    @Test
    public void zeroResponseManualPpb_nonNumeric_rejectedByDeserialization() {
        // BigDecimal 无 NaN/Infinity，「必须有限」的可证边界在反序列化层：非法串进不了 BigDecimal，
        // controller 层报文不可读 → 400（沿 Spring Boot 关闭未知字段失败的同款口径配置）
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        assertThrows(JsonMappingException.class, () -> mapper.readValue(
                "{\"zeroResponseManualPpb\": \"abc\"}", PlanSaveDto.class));
    }
}
