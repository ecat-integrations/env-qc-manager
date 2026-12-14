package com.ecat.integration.EnvQualityControlManagerIntegration;

import com.ecat.core.State.AttributeBase;
import com.ecat.core.Device.DeviceBase;
import com.ecat.core.Device.DeviceRegistry;
import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.integration.EcatCoreRuoyiIntegration.EcatCoreRuoyiIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmReport;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmRecordService;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * GenAuditSpanReport 单元测试类
 * 测试人工核查记录表生成（机器值三键并列）
 *
 * @version 1.0
 *
 * @author coffee
 */
@ExtendWith(MockitoExtension.class)
class GenAuditSpanReportTest {

    @Mock
    private EcatCore mockEcatCore;

    @Mock
    private EcatCoreRuoyiIntegration mockMry;

    @Mock
    private IntegrationRegistry mockRegistry;

    @Mock
    private DeviceRegistry mockDeviceRegistry;

    @Mock
    private IQcmRecordService mockQualityControlRecordsService;

    private ReportGenerator reportGenerator;

    private Instant startTime;
    private Instant endTime;

    @BeforeEach
    void setUp() {
        Calendar cal = Calendar.getInstance();
        cal.set(2025, Calendar.JANUARY, 10, 8, 0, 0);
        startTime = cal.toInstant();

        cal.set(2025, Calendar.JANUARY, 10, 10, 0, 0);
        endTime = cal.toInstant();

        lenient().when(mockEcatCore.getIntegrationRegistry()).thenReturn(mockRegistry);
        lenient().when(mockRegistry.getIntegration("integration-ecat-core-ruoyi")).thenReturn(mockMry);
        lenient().when(mockMry.getSpringBean(IQcmRecordService.class)).thenReturn(mockQualityControlRecordsService);
        lenient().when(mockEcatCore.getDeviceRegistry()).thenReturn(mockDeviceRegistry);

        reportGenerator = new ReportGenerator(mockEcatCore);
    }

    @Test
    void auditSpanReport_machineKeys() {
        // 人工核查（内部名 audit_span_check）CO 记录：设定核查浓度 40 ppm（genGasConc），
        // 一个 checkData=40000（ppb，CO 展示 40 ppm）的标点。期望值由源值独立复算。
        // 跨度漂移说明：人工核查链路无漂移源（composer 人工核查流程不计算漂移，模型字段无写入点），
        // 按契约「源值非数值文本时 _num/_unit 为 null」断言空占位形态。
        QcmRecord record = createAuditSpanRecord("4");
        record.setGasConcentration(new BigDecimal("40"));
        record.setGasConcentrationUnit("ppm");

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Collections.singletonList(record));
        DeviceBase coDevice = createMockDevice("esa-co", "CO分析仪", "SN-CO-001", "CO");
        when(mockDeviceRegistry.getDeviceByID("esa-co")).thenReturn(coDevice);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> c = reports.get(0).getReportData();
        Map<String, Object> info = (Map<String, Object>) c.get("instrument_info");
        assertEquals("40 ppm", info.get("gas_concentration"));
        assertEquals(new BigDecimal("40.00"), info.get("gas_concentration_num"));        // 档案对 concentration()：SO₂ 口径 2 位，40→40.00
        assertEquals("ppm", info.get("gas_concentration_unit"));
        assertEquals("50ppm", c.get("full_span"));
        assertEquals(new BigDecimal("50.00"), c.get("full_span_num"));  // CO 满量程常量经 concentration()=默认浓度位数 2 位，与 SO2 侧 500.00 同规则
        assertEquals("ppm", c.get("full_span_unit"));
        List<Map<String, Object>> pts = (List<Map<String, Object>>) c.get("calibration_points");
        assertEquals(1, pts.size());
        assertEquals("40 ppm", pts.get(0).get("check_concentration"));
        assertEquals(new BigDecimal("40.00"), pts.get(0).get("check_concentration_num"));         // 设定值 concentration()：2 位，40→40.00
        assertEquals("ppm", pts.get(0).get("check_concentration_unit"));
        assertEquals("40 ppm", pts.get(0).get("standard_concentration"));
        assertEquals(new BigDecimal("40.00"), pts.get(0).get("standard_concentration_num"));      // 设定值 concentration()：2 位，40→40.00
        assertEquals("ppm", pts.get(0).get("standard_concentration_unit"), "设定浓度单位词随 CO 展示口径 ppm");
        assertEquals("40 ppm", pts.get(0).get("check_data"));
        assertEquals(new BigDecimal("40.000"), pts.get(0).get("check_data_num"));
        assertEquals("ppm", pts.get(0).get("check_data_unit"));
        assertEquals("", c.get("span_drift_result"));
        assertNull(c.get("span_drift_result_num"));
        assertNull(c.get("span_drift_result_unit"));
    }

    // ==================== 辅助方法 ====================

    /**
     * 创建人工核查记录（码 6，内部名 audit_span_check）：execution_log 结构沿入库装配
     * （params.genGasConc 设定浓度 + result 逐点 checkData/checkTime）。
     * @param parameterCode 参数 code（"4"=CO）
     */
    private QcmRecord createAuditSpanRecord(String parameterCode) {
        QcmRecord record = new QcmRecord();
        record.setId(3L);
        record.setQualityControlType("6");  // AUDIT_SPAN_CHECK code
        record.setParameter(parameterCode);

        Calendar cal = Calendar.getInstance();
        cal.set(2025, Calendar.JANUARY, 10, 9, 0, 0);
        record.setStartTime(cal.toInstant());

        cal.set(2025, Calendar.JANUARY, 10, 9, 30, 0);
        record.setEndTime(cal.toInstant());

        record.setExecutionStatus(2); // 成功状态

        record.setExecutionLog("{"
                + "\"params\":{\"gas\":\"CO\",\"genGasConc\":40.0},"
                + "\"result\":[{\"checkData\":40000.0,\"checkTime\":\"2025-01-10 09:30:00\"}],"
                + "\"statusMap\":{\"isPass\":true}"
                + "}");
        record.setResultEvaluation("人工核查合格");
        record.setCreatedBy("admin");
        record.setUpdatedBy("admin");
        record.setCreateTime(record.getStartTime());

        return record;
    }

    /**
     * 创建模拟的设备对象
     */
    private DeviceBase createMockDevice(String id, String name, String sn, String gasType) {
        DeviceBase device = mock(DeviceBase.class);
        lenient().when(device.getId()).thenReturn(id);
        lenient().when(device.getName()).thenReturn(name);
        lenient().when(device.getSn()).thenReturn(sn);

        Map<String, AttributeBase<?>> attrs = new HashMap<>();
        AttributeBase<?> gasConcentration = mock(AttributeBase.class);
        lenient().when(gasConcentration.getDisplayValue()).thenReturn("40.0ppm");
        attrs.put(gasType + "StdGasConcentration", gasConcentration);

        lenient().when(device.getAttrs()).thenReturn(attrs);

        return device;
    }
}
