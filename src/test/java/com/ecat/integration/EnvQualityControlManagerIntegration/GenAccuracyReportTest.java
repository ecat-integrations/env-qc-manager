package com.ecat.integration.EnvQualityControlManagerIntegration;

import com.ecat.core.State.AttributeBase;
import com.ecat.core.Device.DeviceBase;
import com.ecat.core.Device.DeviceRegistry;
import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.core.Utils.DateTimeUtils;
import com.ecat.integration.EcatCoreRuoyiIntegration.EcatCoreRuoyiIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmReport;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmRecordService;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.GenAccuracyReport;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * GenAccuracyReport 单元测试类
 * 测试仪器准确度审核记录表生成
 * 
 * @version 1.0
 *
 * @author coffee
 */
@ExtendWith(MockitoExtension.class)
class GenAccuracyReportTest {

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
        // 设置测试时间范围
        Calendar cal = Calendar.getInstance();
        cal.set(2025, Calendar.JANUARY, 20, 14, 0, 0);
        startTime = cal.toInstant();
        
        cal.set(2025, Calendar.JANUARY, 20, 16, 0, 0);
        endTime = cal.toInstant();

        // 模拟 EcatCore
        lenient().when(mockEcatCore.getIntegrationRegistry()).thenReturn(mockRegistry);
        lenient().when(mockRegistry.getIntegration("integration-ecat-core-ruoyi")).thenReturn(mockMry);
        lenient().when(mockMry.getSpringBean(IQcmRecordService.class)).thenReturn(mockQualityControlRecordsService);
        lenient().when(mockEcatCore.getDeviceRegistry()).thenReturn(mockDeviceRegistry);

        // 创建 ReportGenerator 实例
        reportGenerator = new ReportGenerator(mockEcatCore);
    }

    /** 分钟键用例会把平台时区切到 Asia/Shanghai，用完还原（不污染同类其它用例）。 */
    @AfterEach
    void restorePlatformZone() {
        DateTimeUtils.setZone(ZoneId.systemDefault());
    }

    @Test
    void responses_minuteListAligned() {
        DateTimeUtils.setZone(ZoneId.of("Asia/Shanghai"));
        // 3 点读数各带取值分钟；第 2 轮为哨兵轮（缺监测仪跳过）——分钟与轨迹都缺位，_minute 该位 null
        QcmRecord record = createAccuracyCheckRecord("1");
        record.setResultEvaluation(null);
        record.setExecutionLog("{"
                + "\"slope\":0.992,"
                + "\"intercept\":1.5,"
                + "\"correlation\":0.9985,"
                + "\"relativeError\":2.35,"
                + "\"stdValues\":[50.0,150.0,300.0],"
                + "\"deviceValues\":[49.5,148.2,297.8],"
                + "\"isPass\":true,"
                + "\"deviceValueMinutes\":[\"2026-12-07T00:05:00Z\",null,\"2026-12-07T00:25:00Z\"],"
                + "\"stabilities\":["
                + "{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},"
                + "null,"
                + "{\"outcome\":\"STABLE\",\"elapsedSeconds\":128,\"bucketsSeen\":26,\"evaluations\":[]}"
                + "]"
                + "}");
        GenAccuracyReport gen = new GenAccuracyReport(mockEcatCore, record);
        Map<String, Object> c = gen.getReport().getReportData();
        assertEquals(Arrays.asList("2026-12-07T08:05:00+08:00", null, "2026-12-07T08:25:00+08:00"),
                c.get("instrument_responses_minute"));
        assertEquals(((List<?>) c.get("instrument_responses_num")).size(),
                ((List<?>) c.get("instrument_responses_minute")).size());
        assertEquals("", c.get("remark"), "无超时不动备注");
    }

    @Test
    void responses_minuteCompressedAlongValues_middleNullReading() {
        DateTimeUtils.setZone(ZoneId.of("Asia/Shanghai"));
        // 第 2 轮读数 null（无数据哨兵轮）→ 读数压缩为 2 格，分钟与读数同步压缩：
        // 第 3 轮读数的 _minute 必须还是它自己的分钟，不得错拿第 2 位（错位=对读者错误陈述读数出处）
        QcmRecord record = createAccuracyCheckRecord("1");
        record.setResultEvaluation(null);
        record.setExecutionLog("{"
                + "\"slope\":0.992,"
                + "\"intercept\":1.5,"
                + "\"correlation\":0.9985,"
                + "\"relativeError\":2.35,"
                + "\"stdValues\":[50.0,150.0,300.0],"
                + "\"deviceValues\":[49.5,null,297.8],"
                + "\"isPass\":true,"
                + "\"deviceValueMinutes\":[\"2026-12-07T00:05:00Z\",\"2026-12-07T00:15:00Z\",\"2026-12-07T00:25:00Z\"],"
                + "\"stabilities\":["
                + "{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},"
                + "null,"
                + "{\"outcome\":\"STABLE\",\"elapsedSeconds\":128,\"bucketsSeen\":26,\"evaluations\":[]}"
                + "]"
                + "}");
        GenAccuracyReport gen = new GenAccuracyReport(mockEcatCore, record);
        Map<String, Object> c = gen.getReport().getReportData();
        assertEquals(Arrays.asList("2026-12-07T08:05:00+08:00", "2026-12-07T08:25:00+08:00"),
                c.get("instrument_responses_minute"), "中间 null 读数连同其分钟一起丢弃，分钟跟读数走");
        assertEquals(((List<?>) c.get("instrument_responses_num")).size(),
                ((List<?>) c.get("instrument_responses_minute")).size(), "压缩后读数与分钟仍等长");
    }

    @Test
    void testGenAccuracyReport_SO2() {
        // 准备测试数据 - SO2准确度测试（使用 code="1"）
        QcmRecord record = createAccuracyCheckRecord("1");  // SO2 code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟SO2设备
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证结果
        assertNotNull(reports);
        assertEquals(1, reports.size());
        
        QcmReport report = reports.get(0);
        assertNotNull(report);
        assertEquals("ReportD5", report.getComponent());
        assertNotNull(report.getReportData());
        
        // 验证报告数据
        Map<String, Object> reportData = report.getReportData();
        assertTrue(reportData.containsKey("title"));
        assertTrue(reportData.containsKey("instrument_info"));
        assertTrue(reportData.containsKey("gas_concentrations_input"));
        assertTrue(reportData.containsKey("instrument_responses"));
        assertTrue(reportData.containsKey("calibration_curve"));
        assertTrue(reportData.containsKey("calibration_result"));
    }

    @Test
    void testGenAccuracyReport_O3() {
        // 准备测试数据（O3 code="3"）
        QcmRecord record = createAccuracyCheckRecord("3");  // O3 code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟O3设备
        DeviceBase o3Device = createMockDevice("esa-o3", "O3分析仪", "SN-O3-001", "O3");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-o3")).thenReturn(o3Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证结果
        assertNotNull(reports);
        assertEquals(1, reports.size());
        assertEquals("ReportD5", reports.get(0).getComponent());
    }

    @Test
    void testGenAccuracyReport_VerifyGasConcentrationsAndResponses() {
        // 准备测试数据（O3 code="3"）
        QcmRecord record = createAccuracyCheckRecord("3");  // O3 code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟O3设备
        DeviceBase o3Device = createMockDevice("esa-o3", "O3分析仪", "SN-O3-001", "O3");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-o3")).thenReturn(o3Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证标气浓度和仪器响应（报表为带浓度单位的字符串列表）
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        // 验证标气浓度（3个点）
        @SuppressWarnings("unchecked")
        List<String> gasConcentrations = (List<String>) reportData.get("gas_concentrations_input");
        assertNotNull(gasConcentrations);
        assertEquals(3, gasConcentrations.size());
        assertEquals(50.0f, parseConcCell(gasConcentrations.get(0)), 0.1);
        assertEquals(150.0f, parseConcCell(gasConcentrations.get(1)), 0.1);
        assertEquals(300.0f, parseConcCell(gasConcentrations.get(2)), 0.1);
        
        // 验证仪器响应
        @SuppressWarnings("unchecked")
        List<String> instrumentResponses = (List<String>) reportData.get("instrument_responses");
        assertNotNull(instrumentResponses);
        assertEquals(3, instrumentResponses.size());
        assertEquals(49.5f, parseConcCell(instrumentResponses.get(0)), 0.1);
        assertEquals(148.2f, parseConcCell(instrumentResponses.get(1)), 0.1);
        assertEquals(297.8f, parseConcCell(instrumentResponses.get(2)), 0.1);
    }

    @Test
    void testGenAccuracyReport_VerifyCalibrationCurve() {
        // 准备测试数据（CO code="4"）
        QcmRecord record = createAccuracyCheckRecord("4");  // CO code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟CO设备
        DeviceBase coDevice = createMockDevice("esa-co", "CO分析仪", "SN-CO-001", "CO");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-co")).thenReturn(coDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证校准曲线参数
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        @SuppressWarnings("unchecked")
        Map<String, Object> calibrationCurve = (Map<String, Object>) reportData.get("calibration_curve");
        assertNotNull(calibrationCurve);
        assertEquals("Y = aX + b", calibrationCurve.get("formula"));
        
        // 验证斜率接近1（量格 display() 已带单位符号，数值断言走机器键）
        float slope = ((BigDecimal) calibrationCurve.get("a_num")).floatValue();
        assertTrue(slope > 0.95f && slope < 1.05f, "斜率应接近1");
        
        // 验证相关系数接近1
        float correlation = ((BigDecimal) calibrationCurve.get("r_num")).floatValue();
        assertTrue(correlation > 0.995f, "相关系数应大于0.995");
    }

    @Test
    void testGenAccuracyReport_CO_scalesPpbToPpm() {
        QcmRecord record = createAccuracyCheckRecordCoPpb();
        List<QcmRecord> records = Arrays.asList(record);

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        DeviceBase coDevice = createMockDevice("esa-co", "CO分析仪", "SN-CO-001", "CO");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-co")).thenReturn(coDevice);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        Map<String, Object> reportData = reports.get(0).getReportData();

        @SuppressWarnings("unchecked")
        List<String> gasConcentrations = (List<String>) reportData.get("gas_concentrations_input");
        assertEquals("10 ppm", gasConcentrations.get(0));
        assertEquals("20 ppm", gasConcentrations.get(1));
        assertEquals("40 ppm", gasConcentrations.get(2));

        @SuppressWarnings("unchecked")
        List<String> instrumentResponses = (List<String>) reportData.get("instrument_responses");
        assertEquals("9.95 ppm", instrumentResponses.get(0));
        assertEquals("39.78 ppm", instrumentResponses.get(2));

        @SuppressWarnings("unchecked")
        Map<String, Object> calibrationCurve = (Map<String, Object>) reportData.get("calibration_curve");
        assertEquals("1500", calibrationCurve.get("b"));   // 截距量裸值（A 表系数不带单位）：曲线拟合截距 ppb 3 位原值直显（CO 不再做 ÷1000 展示换算，变化表）
        assertEquals("0.99", calibrationCurve.get("a"));
    }

    @Test
    void testGenAccuracyReport_VerifyAverageRelativeError() {
        // 准备测试数据（NO2 code="2"）
        QcmRecord record = createAccuracyCheckRecord("2");  // NO2 code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001", "NO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证平均相对误差
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        String averageRelativeError = (String) reportData.get("average_relative_error");
        assertNotNull(averageRelativeError);
        float error = parsePercentCell(averageRelativeError);
        assertTrue(error < 5.0f, "平均相对误差应小于5%");
    }

    @Test
    void testGenAccuracyReport_CalibrationResultPass() {
        // 准备测试数据 - 合格（SO2 code="1"）
        QcmRecord record = createAccuracyCheckRecord("1", true);  // SO2 code
        record.setExecutionStatus(2); // 成功状态
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟SO2设备
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证校准结果
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        String calibrationResult = (String) reportData.get("calibration_result");
        assertEquals("合格", calibrationResult);
    }

    @Test
    void testGenAccuracyReport_CalibrationResultFail() {
        // 准备测试数据 - 不合格（NO2 code="2"）
        QcmRecord record = createAccuracyCheckRecord("2", false);  // NO2 code
        record.setExecutionStatus(3); // 失败状态
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001", "NO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证校准结果
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        String calibrationResult = (String) reportData.get("calibration_result");
        assertEquals("不合格", calibrationResult);
    }

    @Test
    void testGenAccuracyReport_MultipleGases() {
        // 准备测试数据 - 多种气体的准确度测试
        List<QcmRecord> records = Arrays.asList(
            createAccuracyCheckRecord("1"),  // SO2
            createAccuracyCheckRecord("2"),  // NO2
            createAccuracyCheckRecord("4")   // CO
        );
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟所有设备
        setupMockDevices();

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证结果
        assertNotNull(reports);
        assertEquals(3, reports.size());
        
        // 验证每个报告都有正确的组件
        for (QcmReport report : reports) {
            assertEquals("ReportD5", report.getComponent());
            assertNotNull(report.getReportData());
        }
    }

    @Test
    void accuracyReport_machineKeys_andPercent() {
        // 源值 relativeError=-2.3455 → 百分比 1 位 HALF_EVEN 得 -2.3（第二位小数 4 → 舍）
        QcmRecord record = createAccuracyCheckRecord("1");
        record.setExecutionLog("{"
                + "\"slope\":0.992,"
                + "\"intercept\":1.5,"
                + "\"correlation\":0.9985,"
                + "\"relativeError\":-2.3455,"
                + "\"stdValues\":[50.0,150.0,300.0],"
                + "\"deviceValues\":[49.5,148.2,297.8],"
                + "\"isPass\":true"
                + "}");
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> c = reports.get(0).getReportData();
        assertEquals("-2.3 %", c.get("average_relative_error"));                        // 百分比 1 位：-2.3455→-2.3
        assertEquals(new BigDecimal("-2.3"), c.get("average_relative_error_num"));      // percent() 1 位：-2.3455→-2.3
        assertEquals("%", c.get("average_relative_error_unit"));
        // 列表机器键与展示列表等长逐位对应（期望由源值 50/150/300、49.5/148.2/297.8 按 SO₂ 2 位 HALF_EVEN 复算）
        assertEquals(Arrays.asList(new BigDecimal("50.00"), new BigDecimal("150.00"), new BigDecimal("300.00")),
                c.get("gas_concentrations_input_num"));
        assertEquals(Arrays.asList("ppb", "ppb", "ppb"), c.get("gas_concentrations_input_unit"));
        assertEquals(new BigDecimal("49.50"), ((List<?>) c.get("instrument_responses_num")).get(0));
        assertEquals(new BigDecimal("148.20"), ((List<?>) c.get("instrument_responses_num")).get(1));
        assertEquals(new BigDecimal("297.80"), ((List<?>) c.get("instrument_responses_num")).get(2));
        // 曲线机器键：a/r 无量纲不配单位键；斜率按指标 2 位（0.992→0.99），r/截距按契约 3 位
        @SuppressWarnings("unchecked")
        Map<String, Object> curve = (Map<String, Object>) c.get("calibration_curve");
        assertEquals(new BigDecimal("0.99"), curve.get("a_num"));                       // 斜率 2 位：0.992→0.99
        assertEquals(new BigDecimal("1.500"), curve.get("b_num"));
        // 曲线 a/b/r 裸值口径（A 表系数不带单位）：三格均不配单位键，机器值键 _num 不变
        assertEquals(new BigDecimal("0.998"), curve.get("r_num"));                      // 0.9985 平局取偶（前一位 8 为偶，不进位）
        assertFalse(curve.containsKey("a_unit"), "斜率无量纲不配单位键");
        assertFalse(curve.containsKey("b_unit"), "截距按分析仪口径裸显不配单位键");
        assertFalse(curve.containsKey("r_unit"), "相关系数无量纲不配单位键");
    }

    // ==================== 辅助方法 ====================

    private static float parseConcCell(String cell) {
        return Float.parseFloat(cell.replaceAll("(?i)ppb|ppm|\\s", "").trim());
    }

    private static float parsePercentCell(String cell) {
        return Float.parseFloat(cell.replace("%", "").trim());
    }

    /**
     * 创建准确度检查记录
     * @param parameterCode 参数 code（"1"=SO2, "2"=NO2, "3"=O3, "4"=CO）
     */
    private QcmRecord createAccuracyCheckRecord(String parameterCode) {
        return createAccuracyCheckRecord(parameterCode, true);
    }

    private QcmRecord createAccuracyCheckRecord(String parameterCode, boolean isPass) {
        QcmRecord record = new QcmRecord();
        record.setId(1L);
        record.setQualityControlType("4");  // ACCURACY_CHECK code
        record.setParameter(parameterCode);  // 使用参数 code 而不是 name
        record.setStartTime(startTime);
        record.setEndTime(endTime);
        record.setExecutionStatus(2); // 成功状态
        
        // 模拟准确度测试的执行日志（3个浓度点）
        String executionLog = "{"
                + "\"slope\":0.992,"  // 斜率
                + "\"intercept\":1.5,"  // 截距
                + "\"correlation\":0.9985,"  // 相关系数
                + "\"relativeError\":2.35,"  // 平均相对误差
                + "\"stdValues\":[50.0,150.0,300.0],"  // 标准浓度
                + "\"deviceValues\":[49.5,148.2,297.8],"  // 仪器响应值
                + "\"isPass\":" + isPass
                + "}";
        
        record.setExecutionLog(executionLog);
        record.setIsPass(isPass);   // 判定结论同源读面=冻结列（D47 三源一致锁），log JSON 同键仅留痕
        record.setResultEvaluation("准确度审核合格");
        record.setCreatedBy("admin");
        record.setUpdatedBy("admin");
        record.setCreateTime(startTime);
        
        return record;
    }

    /** CO 准确度：标准浓度与响应为编排器 PPB，截距同为 ppb。 */
    private QcmRecord createAccuracyCheckRecordCoPpb() {
        QcmRecord record = createAccuracyCheckRecord("4", true);
        String executionLog = "{"
                + "\"slope\":0.992,"
                + "\"intercept\":1500.0,"
                + "\"correlation\":0.9985,"
                + "\"relativeError\":2.35,"
                + "\"stdValues\":[10000.0,20000.0,40000.0],"
                + "\"deviceValues\":[9950.0,19820.0,39780.0],"
                + "\"isPass\":true"
                + "}";
        record.setExecutionLog(executionLog);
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
        
        // 设置属性
        Map<String, AttributeBase<?>> attrs = new HashMap<>();
        
        // 添加标气浓度属性
        AttributeBase<?> gasConcentration = mock(AttributeBase.class);
        lenient().when(gasConcentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put(gasType + "StdGasConcentration", gasConcentration);
        
        lenient().when(device.getAttrs()).thenReturn(attrs);
        
        return device;
    }

    /**
     * 设置模拟设备
     */
    private void setupMockDevices() {
        // SO2设备
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);
        
        // NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001", "NO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        
        // O3设备
        DeviceBase o3Device = createMockDevice("esa-o3", "O3分析仪", "SN-O3-001", "O3");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-o3")).thenReturn(o3Device);
        
        // CO设备
        DeviceBase coDevice = createMockDevice("esa-co", "CO分析仪", "SN-CO-001", "CO");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-co")).thenReturn(coDevice);
    }
}

