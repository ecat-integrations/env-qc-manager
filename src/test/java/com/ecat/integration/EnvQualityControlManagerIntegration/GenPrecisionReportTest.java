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
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.GenPrecisionReport;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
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
 * GenPrecisionReport 单元测试类
 * 测试仪器精密度审核记录表生成
 * 
 * @version 1.0
 *
 * @author coffee
 */
@ExtendWith(MockitoExtension.class)
class GenPrecisionReportTest {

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
        cal.set(2025, Calendar.JANUARY, 20, 9, 0, 0);
        startTime = cal.toInstant();
        
        cal.set(2025, Calendar.JANUARY, 20, 11, 0, 0);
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
        // 精密度连测 3 轮各带取值分钟，仅第 2 轮超时（00:15Z = 08:15）；等待秒数取 params 未覆盖时的默认 1280
        QcmRecord record = createPrecisionCheckRecord("1");
        record.setResultEvaluation(null);
        record.setExecutionLog("{"
                + "\"precision\":1.25,"
                + "\"mean\":79.89,"
                + "\"standardDeviation\":0.998,"
                + "\"deviceStdGas\":80.0,"
                + "\"checkRsd20Max\":2.0,"
                + "\"deviceValues\":[79.5,80.2,79.8],"
                + "\"isPass\":true,"
                + "\"deviceValueMinutes\":[\"2026-12-07T00:05:00Z\",\"2026-12-07T00:15:00Z\",\"2026-12-07T00:25:00Z\"],"
                + "\"stabilities\":["
                + "{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},"
                + "{\"outcome\":\"TIMEOUT\",\"elapsedSeconds\":1285,\"bucketsSeen\":257,\"evaluations\":[]},"
                + "{\"outcome\":\"STABLE\",\"elapsedSeconds\":129,\"bucketsSeen\":26,\"evaluations\":[]}"
                + "]"
                + "}");
        GenPrecisionReport gen = new GenPrecisionReport(mockEcatCore, record);
        Map<String, Object> c = gen.getReport().getReportData();
        assertEquals(Arrays.asList("2026-12-07T08:05:00+08:00", "2026-12-07T08:15:00+08:00",
                "2026-12-07T08:25:00+08:00"), c.get("instrument_responses_minute"));
        assertEquals(((List<?>) c.get("instrument_responses_num")).size(),
                ((List<?>) c.get("instrument_responses_minute")).size());
        assertEquals("读数 2：等待 1280 秒未达稳定，取 08:15 均值", c.get("remark"));
    }

    @Test
    void testGenPrecisionReport_SO2() {
        // 准备测试数据 - SO2精密度测试（使用 code="1"）
        QcmRecord record = createPrecisionCheckRecord("1");  // SO2 code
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
        assertEquals("ReportD4", report.getComponent());
        assertNotNull(report.getReportData());
        
        // 验证报告数据
        Map<String, Object> reportData = report.getReportData();
        assertTrue(reportData.containsKey("title"));
        assertTrue(reportData.containsKey("instrument_info"));
        assertTrue(reportData.containsKey("gas_concentrations_input"));
        assertTrue(reportData.containsKey("instrument_responses"));
    }

    @Test
    void testGenPrecisionReport_NO2() {
        // 准备测试数据（NO2 code="2"）
        QcmRecord record = createPrecisionCheckRecord("2");  // NO2 code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001", "NO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证结果
        assertNotNull(reports);
        assertEquals(1, reports.size());
        assertEquals("ReportD4", reports.get(0).getComponent());
    }

    @Test
    void testGenPrecisionReport_VerifyInstrumentResponses() {
        // 准备测试数据（SO2 code="1"）
        QcmRecord record = createPrecisionCheckRecord("1");  // SO2 code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟SO2设备
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证仪器响应值（连续7次测量，报表侧为带浓度单位的字符串列表）
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        @SuppressWarnings("unchecked")
        List<String> instrumentResponses = (List<String>) reportData.get("instrument_responses");
        assertNotNull(instrumentResponses);
        assertEquals(7, instrumentResponses.size());
        assertEquals(79.5f, parseConcCell(instrumentResponses.get(0)), 0.1);
        assertEquals(80.2f, parseConcCell(instrumentResponses.get(1)), 0.1);
        assertEquals(79.8f, parseConcCell(instrumentResponses.get(2)), 0.1);
        assertEquals(80.1f, parseConcCell(instrumentResponses.get(3)), 0.1);
        assertEquals(79.7f, parseConcCell(instrumentResponses.get(4)), 0.1);
        assertEquals(80.0f, parseConcCell(instrumentResponses.get(5)), 0.1);
        assertEquals(79.9f, parseConcCell(instrumentResponses.get(6)), 0.1);
    }

    @Test
    void testGenPrecisionReport_VerifyRelativeStandardDeviation() {
        // 准备测试数据（NO2 code="2"）
        QcmRecord record = createPrecisionCheckRecord("2");  // NO2 code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001", "NO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证相对标准偏差（报表为带 % 的展示字符串）
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        Object rsdObj = reportData.get("relative_standard_deviation");
        assertNotNull(rsdObj);
        float relativeStandardDeviation = parsePercentCell(String.valueOf(rsdObj));
        assertTrue(relativeStandardDeviation < 2.0f, "相对标准偏差应小于2%");
    }

    @Test
    void testGenPrecisionReport_MultipleGases() {
        // 准备测试数据 - 多种气体的精密度测试
        List<QcmRecord> records = Arrays.asList(
            createPrecisionCheckRecord("1"),  // SO2
            createPrecisionCheckRecord("2"),  // NO2
            createPrecisionCheckRecord("3")   // O3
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
            assertEquals("ReportD4", report.getComponent());
            assertNotNull(report.getReportData());
        }
    }

    @Test
    void testGenPrecisionReport_VerifyInstrumentInfo() {
        // 准备测试数据（O3 code="3"）
        QcmRecord record = createPrecisionCheckRecord("3");  // O3 code
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟O3设备
        DeviceBase o3Device = createMockDevice("esa-o3", "O3分析仪", "SN-O3-001", "O3");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-o3")).thenReturn(o3Device);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证仪器信息
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        @SuppressWarnings("unchecked")
        Map<String, String> instrumentInfo = (Map<String, String>) reportData.get("instrument_info");
        assertNotNull(instrumentInfo);
        assertEquals("O3分析仪SN-O3-001", instrumentInfo.get("instrument_name_and_no"));
        assertEquals("O3分析仪", instrumentInfo.get("instrument_name"));
        assertEquals("SN-O3-001", instrumentInfo.get("instrument_no"));
        assertNotNull(instrumentInfo.get("report_date"));
    }

    @Test
    void testGenPrecisionReport_CO_scalesPpbToPpm() {
        QcmRecord record = createPrecisionCheckRecordCoPpb();
        List<QcmRecord> records = Arrays.asList(record);

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        DeviceBase coDevice = createMockDevice("esa-co", "CO分析仪", "SN-CO-001", "CO");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-co")).thenReturn(coDevice);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        Map<String, Object> reportData = reports.get(0).getReportData();

        @SuppressWarnings("unchecked")
        List<String> concCells = (List<String>) reportData.get("gas_concentrations_input");
        assertEquals("40 ppm", concCells.get(0));

        @SuppressWarnings("unchecked")
        List<String> instrumentResponses = (List<String>) reportData.get("instrument_responses");
        assertEquals(7, instrumentResponses.size());
        assertEquals("39.95 ppm", instrumentResponses.get(0));
        assertEquals("40 ppm", instrumentResponses.get(5));

        Object rsdObj = reportData.get("relative_standard_deviation");
        assertTrue(String.valueOf(rsdObj).contains("%"));
        assertEquals("1.2 %", String.valueOf(rsdObj),
                "precision 1.25 → 百分比 1 位 HALF_EVEN 平局取偶 1.2（HALF_UP 会得 1.3——区分点）");
    }

    @Test
    void precisionReport_machineKeys_unitArrayPerCell() {
        // 实读生成器：6 格同源——devicesStdGasFromMetrics 非空 → 每格 = 设备标气浓度（气体展示单位）；
        // 期望由夹具源值独立复算：400 ppb → "400 ppb"/400.00（SO₂ 2 位）；rsd 0.8155 → 百分比 1 位 0.8
        QcmRecord record = createPrecisionCheckRecord("1");
        record.setExecutionLog("{"
                + "\"precision\":0.8155,"
                + "\"deviceStdGas\":400.0,"
                + "\"deviceValues\":[400.4,399.6,400.2,399.8,400.1,399.9],"
                + "\"isPass\":true,"
                + "\"stabilities\":[{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]}]"
                + "}");
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> c = reports.get(0).getReportData();
        List<BigDecimal> nums = (List<BigDecimal>) c.get("gas_concentrations_input_num");
        List<String> units = (List<String>) c.get("gas_concentrations_input_unit");
        List<String> displays = (List<String>) c.get("gas_concentrations_input");
        assertEquals(6, nums.size());
        assertEquals(6, units.size());
        assertEquals(6, displays.size());
        for (int i = 0; i < 6; i++) {                                                 // 6 格全部 = 设备标气浓度 400 ppb
            assertEquals(new BigDecimal("400.00"), nums.get(i), "格 " + i);           // SO₂ 2 位：400→400.00
            assertEquals("ppb", units.get(i), "格 " + i);
            assertEquals("400 ppb", displays.get(i), "格 " + i);
        }
        assertEquals(new BigDecimal("0.8"), c.get("relative_standard_deviation_num"));   // 百分比 1 位：0.8155→0.8
        assertEquals("%", c.get("relative_standard_deviation_unit"));
        assertEquals("0.8 %", c.get("relative_standard_deviation"));                     // 1 位修约后去尾零
    }

    @Test
    void precisionReport_archiveStdGasCells_unitFromDisplayWord() {
        // devicesStdGasFromMetrics=null（指标缺标气浓度）→ 6 格 = 档案浓度（受理定格对），
        // _unit 各元素取展示串所用单位（档案 ppb → ppb）；rsd 缺失 → _num null、单位 % 照常
        QcmRecord record = createPrecisionCheckRecord("1");
        record.setExecutionLog("{"
                + "\"deviceValues\":[400.4,399.6,400.2,399.8,400.1,399.9],"
                + "\"isPass\":true,"
                + "\"stabilities\":[{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]}]"
                + "}");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> c = reports.get(0).getReportData();
        List<BigDecimal> nums = (List<BigDecimal>) c.get("gas_concentrations_input_num");
        List<String> units = (List<String>) c.get("gas_concentrations_input_unit");
        for (int i = 0; i < 6; i++) {
            assertEquals(new BigDecimal("400"), nums.get(i), "格 " + i);             // 档案量落库原值直取（不再二次修约）
            assertEquals("ppb", units.get(i), "格 " + i);
        }
        assertNull(c.get("relative_standard_deviation_num"));
        assertEquals("%", c.get("relative_standard_deviation_unit"));
        assertEquals("-", c.get("relative_standard_deviation"), "量缺失统一占位横杠（展示口径 D 表）");
    }

    @Test
    void precisionReport_emptyResponses_threeEmptyLists() {
        // 整表为空 → 三键皆空数组
        QcmRecord record = createPrecisionCheckRecord("1");
        record.setExecutionLog("{"
                + "\"precision\":0.8155,"
                + "\"deviceStdGas\":400.0,"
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
        assertEquals(Collections.emptyList(), c.get("instrument_responses"));
        assertEquals(Collections.emptyList(), c.get("instrument_responses_num"));
        assertEquals(Collections.emptyList(), c.get("instrument_responses_unit"));
    }

    // ==================== 辅助方法 ====================

    private static float parseConcCell(String cell) {
        return Float.parseFloat(cell.replaceAll("(?i)ppb|ppm|\\s", "").trim());
    }

    private static float parsePercentCell(String cell) {
        return Float.parseFloat(cell.replace("%", "").trim());
    }

    /**
     * 创建精密度检查记录
     * @param parameterCode 参数 code（"1"=SO2, "2"=NO2, "3"=O3, "4"=CO）
     */
    /**
     * D2（一本账 2026-09-18）：cell 层不再 strip 包裹——精密度报告 instrument_info 的
     * gas_concentration 按受理定格成对单位展示，SO2 默认 ppb 不得覆盖定格 ppm。
     */
    @Test
    void ledgerPairedUnit_displayedVerbatim_notGasDefaultUnit() {
        QcmRecord record = createPrecisionCheckRecord("1");  // SO2 code，默认单位 ppb
        record.setGasConcentration(new java.math.BigDecimal("400"));
        record.setGasConcentrationUnit("ppm");
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        @SuppressWarnings("unchecked")
        Map<String, String> instrumentInfo =
                (Map<String, String>) reports.get(0).getReportData().get("instrument_info");
        assertEquals("400 ppm", instrumentInfo.get("gas_concentration"),
                "成对定格单位 ppm 不得被 SO2 默认 ppb 覆盖");
    }

    private QcmRecord createPrecisionCheckRecord(String parameterCode) {
        QcmRecord record = new QcmRecord();
        record.setId(1L);
        record.setQualityControlType("3");  // PRECISION_CHECK code
        record.setParameter(parameterCode);  // 使用参数 code 而不是 name
        record.setStartTime(startTime);
        record.setEndTime(endTime);
        record.setExecutionStatus(2); // 成功状态
        
        // 模拟精密度测试的执行日志（连续7次测量）
        String executionLog = "{"
                + "\"precision\":1.25,"  // 相对标准偏差（精密度）
                + "\"mean\":79.89,"  // 平均值
                + "\"standardDeviation\":0.998,"  // 标准偏差
                + "\"deviceStdGas\":80.0,"  // 通入设备的标气浓度
                + "\"checkRsd20Max\":2.0,"  // 20%满量程的相对标准偏差最大值
                + "\"deviceValues\":[79.5,80.2,79.8,80.1,79.7,80.0,79.9],"  // 7次测量值
                + "\"stabilities\":[{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]}]"
                + "}";
        
        record.setExecutionLog(executionLog);
        record.setIsPass(true);   // 判定结论同源读面=冻结列（D47 三源一致锁），log JSON 同键仅留痕
        record.setResultEvaluation("精密度审核合格");
        record.setCreatedBy("admin");
        record.setUpdatedBy("admin");
        record.setCreateTime(startTime);
        
        return record;
    }

    /** CO 精密度：通入标气与响应均为编排器 PPB。 */
    private QcmRecord createPrecisionCheckRecordCoPpb() {
        QcmRecord record = createPrecisionCheckRecord("4");
        String executionLog = "{"
                + "\"precision\":1.25,"
                + "\"mean\":39990.0,"
                + "\"standardDeviation\":40.0,"
                + "\"deviceStdGas\":40000.0,"
                + "\"checkRsd20Max\":2.0,"
                + "\"deviceValues\":[39950.0,40200.0,39800.0,40100.0,39700.0,40000.0,39900.0],"
                + "\"isPass\":true,"
                + "\"stabilities\":[{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]}]"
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

