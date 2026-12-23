package com.ecat.integration.EnvQualityControlManagerIntegration.controller;

import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmRecordService;
import com.ruoyi.common.core.domain.AjaxResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * REST 详情 measurement 信封形状（设计稿 §1.4）：响应顶层新增 {type, data}、
 * data 内记录字段集不变（前端/远端既有消费零影响）；失败/运行中/历史遗留行信封两键 null；
 * 记录不存在时 data 为 null（REST 原行为）且信封两键 null——装配走 SDK 同一
 * {@code assembleFromRecord} 路径（与 getExecutionResult 同源）。
 *
 * @author coffee
 */
class QcmRecordControllerMeasurementEnvelopeTest {

    private QcmRecordController controller;
    private IQcmRecordService recordService;
    private QcmRecordPointMapper pointMapper;

    @BeforeEach
    void setUp() throws Exception {
        controller = new QcmRecordController();
        recordService = mock(IQcmRecordService.class);
        pointMapper = mock(QcmRecordPointMapper.class);
        inject("qcmRecordService", recordService);
        inject("pointMapper", pointMapper);
    }

    @Test
    void getInfo_wrapsMeasurementEnvelopeWithoutTouchingDataKeys() {
        QcmRecord record = new QcmRecord();
        record.setId(61L);
        record.setParameter("4");
        record.setQualityControlType("0");
        record.setExecutionStatus(2);
        record.setMonitoringData(new BigDecimal("25000.0"));
        record.setExecutionLog(
                "{\"result\": {\"stdValue\": 0, \"deviceValue\": 25000.0}, \"statusMap\": {\"isPass\": true}}");
        when(recordService.selectQcmRecordDetailById(61L)).thenReturn(record);
        when(recordService.selectQcmRecordById(61L)).thenReturn(record);
        when(pointMapper.selectByRecordId(61L)).thenReturn(Collections.emptyList());

        AjaxResult response = controller.getInfo(61L);

        assertEquals(200, response.get("code"));
        assertNotNull(response.get("data"));
        assertEquals(record, response.get("data"));
        @SuppressWarnings("unchecked")
        Map<String, Object> envelope = (Map<String, Object>) response.get("measurement");
        assertEquals("ZeroCheckMeasurement", envelope.get("type"));
        assertTrue(envelope.get("data") instanceof ZeroCheckMeasurement);
        // 与 getExecutionResult 同源：CO 落库 ppb 原值 → measurement 25.000 ppm（读数带时标槽位）
        assertEquals(new BigDecimal("25.000"),
                ((ZeroCheckMeasurement) envelope.get("data")).getReading().getValue().getValue());
    }

    @Test
    void getInfo_nonSuccessRecordYieldsNullEnvelopeKeys() {
        QcmRecord record = new QcmRecord();
        record.setId(63L);
        record.setExecutionStatus(1);
        when(recordService.selectQcmRecordDetailById(63L)).thenReturn(record);
        when(recordService.selectQcmRecordById(63L)).thenReturn(record);
        when(pointMapper.selectByRecordId(63L)).thenReturn(Collections.emptyList());

        AjaxResult response = controller.getInfo(63L);

        @SuppressWarnings("unchecked")
        Map<String, Object> envelope = (Map<String, Object>) response.get("measurement");
        assertNull(envelope.get("type"));
        assertNull(envelope.get("data"));
    }

    @Test
    void getInfo_missingRecordKeepsLegacyNullDataWithNullEnvelope() {
        when(recordService.selectQcmRecordDetailById(64L)).thenReturn(null);
        when(recordService.selectQcmRecordById(64L)).thenReturn(null);

        AjaxResult response = controller.getInfo(64L);

        assertNull(response.get("data"), "记录不存在保持 REST 原行为 data=null");
        @SuppressWarnings("unchecked")
        Map<String, Object> envelope = (Map<String, Object>) response.get("measurement");
        assertNull(envelope.get("type"));
        assertNull(envelope.get("data"));
    }

    private void inject(String fieldName, Object value) throws Exception {
        Field field = QcmRecordController.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(controller, value);
    }
}
