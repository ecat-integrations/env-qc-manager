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
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.GenConversionReport;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * GenConversionReport 单元测试类
 * 测试氮氧化物分析仪转换效率测试记录表生成
 * 
 * @version 1.0
 *
 * @author coffee
 */
@ExtendWith(MockitoExtension.class)
class GenConversionReportTest {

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
        cal.set(2025, Calendar.JANUARY, 15, 14, 0, 0);
        startTime = cal.toInstant();
        
        cal.set(2025, Calendar.JANUARY, 15, 16, 0, 0);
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
    void fourReadingLists_minuteListsAligned() {
        DateTimeUtils.setZone(ZoneId.of("Asia/Shanghai"));
        // 四组读数各带分钟列表（与 datas 逐位对齐）；四组第 2 轮（00:15Z = 08:15）全部超时，
        // 超时行读数名带页面行名的组前缀（[NO]orig/[NOx]orig/[NO]rem/[NOx]rem），备注键 = result_evaluation
        String stable = "{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]}";
        String timedOut = "{\"outcome\":\"TIMEOUT\",\"elapsedSeconds\":1284,\"bucketsSeen\":256,\"evaluations\":[]}";
        QcmRecord record = createConversionCheckRecord();
        record.setResultEvaluation(null);
        record.setExecutionLog("{"
                + "\"efficiency\":99.35,"
                + "\"origNoDatas\":[395.2,396.1,395.7],"
                + "\"origNoxDatas\":[397.5,398.2,397.8],"
                + "\"remNoDatas\":[2.5,2.8,2.6],"
                + "\"remNoxDatas\":[398.1,399.0,398.5],"
                + "\"isPass\":true,"
                + "\"origNoMinutes\":[\"2026-12-07T00:05:00Z\",\"2026-12-07T00:15:00Z\",\"2026-12-07T00:25:00Z\"],"
                + "\"origNoxMinutes\":[\"2026-12-07T00:05:00Z\",\"2026-12-07T00:15:00Z\",\"2026-12-07T00:25:00Z\"],"
                + "\"remNoMinutes\":[\"2026-12-07T00:05:00Z\",\"2026-12-07T00:15:00Z\",\"2026-12-07T00:25:00Z\"],"
                + "\"remNoxMinutes\":[\"2026-12-07T00:05:00Z\",\"2026-12-07T00:15:00Z\",\"2026-12-07T00:25:00Z\"],"
                + "\"origNoStabilities\":[" + stable + "," + timedOut + "," + stable + "],"
                + "\"origNoxStabilities\":[" + stable + "," + timedOut + "," + stable + "],"
                + "\"remNoStabilities\":[" + stable + "," + timedOut + "," + stable + "],"
                + "\"remNoxStabilities\":[" + stable + "," + timedOut + "," + stable + "]"
                + "}");
        GenConversionReport gen = new GenConversionReport(mockEcatCore, record);
        Map<String, Object> c = gen.getReport().getReportData();
        for (String k : new String[]{"orig_no_datas", "orig_nox_datas", "rem_no_datas", "rem_nox_datas"}) {
            assertEquals(((List<?>) c.get(k + "_num")).size(), ((List<?>) c.get(k + "_minute")).size(), k);
        }
        assertEquals("2026-12-07T08:05:00+08:00", ((List<?>) c.get("orig_no_datas_minute")).get(0));
        // 四组同位超时 → 四行说明逐组给出、组名前缀使四行互不相同
        List<String> lines = Arrays.asList(((String) c.get("result_evaluation")).split("\n", -1));
        assertEquals(Arrays.asList(
                "[NO]orig 读数 2：等待 1280 秒未达稳定，取 08:15 均值",
                "[NOx]orig 读数 2：等待 1280 秒未达稳定，取 08:15 均值",
                "[NO]rem 读数 2：等待 1280 秒未达稳定，取 08:15 均值",
                "[NOx]rem 读数 2：等待 1280 秒未达稳定，取 08:15 均值"), lines);
        assertEquals(4, new HashSet<>(lines).size(), "四组同位超时的四行互不相同（组名前缀区分）");
    }

    @Test
    void testGenConversionReport_NOx() {
        // 准备测试数据 - NOx转换效率测试
        QcmRecord record = createConversionCheckRecord();
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        
        // 模拟校准系统设备（提供 NO 和 NO2 标气浓度）
        DeviceBase calibDevice = createMockCalibDevice();
        lenient().when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证结果
        assertNotNull(reports);
        assertEquals(1, reports.size());
        
        QcmReport report = reports.get(0);
        assertNotNull(report);
        assertEquals("ReportD6", report.getComponent());
        assertNotNull(report.getReportData());
        
        // 验证报告数据
        Map<String, Object> reportData = report.getReportData();
        assertTrue(reportData.containsKey("title"));
        assertTrue(reportData.containsKey("instrument_info"));
        assertTrue(reportData.containsKey("orig_no2_datas"));
        assertTrue(reportData.containsKey("orig_no2_avg"));
        assertTrue(reportData.containsKey("no2_efficiency"));
        assertTrue(reportData.containsKey("rem_no_datas"));
        assertTrue(reportData.containsKey("rem_nox_datas"));
        assertTrue(reportData.containsKey("orig_no_datas"));
        assertTrue(reportData.containsKey("orig_nox_datas"));
        assertTrue(reportData.containsKey("efficiency"));
    }

    @Test
    void testGenConversionReport_VerifyNO2Data() {
        // 准备测试数据
        QcmRecord record = createConversionCheckRecord();
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        
        // 模拟校准系统设备（提供 NO 和 NO2 标气浓度）
        DeviceBase calibDevice = createMockCalibDevice();
        lenient().when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证NO2测试数据
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        // 验证NO2读数（第一次、第二次、第三次）— 报表为 ppb 字符串列表
        @SuppressWarnings("unchecked")
        List<String> origNo2Datas = (List<String>) reportData.get("orig_no2_datas");
        assertNotNull(origNo2Datas);
        assertEquals(3, origNo2Datas.size());
        assertEquals(398.5f, parseConcCell(origNo2Datas.get(0)), 0.1);
        assertEquals(399.2f, parseConcCell(origNo2Datas.get(1)), 0.1);
        assertEquals(398.8f, parseConcCell(origNo2Datas.get(2)), 0.1);
        
        // 验证NO2平均值
        String origNo2AvgStr = (String) reportData.get("orig_no2_avg");
        assertNotNull(origNo2AvgStr);
        assertEquals(398.83f, parseConcCell(origNo2AvgStr), 0.1);
        
        // 验证NO2转换效率（带 %）
        String no2EfficiencyStr = (String) reportData.get("no2_efficiency");
        assertNotNull(no2EfficiencyStr);
        assertEquals(99.7f, parsePercentCell(no2EfficiencyStr), 0.1);
    }

    @Test
    void testGenConversionReport_VerifyNOData_O3Off() {
        // 准备测试数据
        QcmRecord record = createConversionCheckRecord();
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        
        // 模拟校准系统设备（提供 NO 和 NO2 标气浓度）
        DeviceBase calibDevice = createMockCalibDevice();
        lenient().when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证NO测试数据（O3关）
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        // 验证[NO]orig
        @SuppressWarnings("unchecked")
        List<String> origNoDatas = (List<String>) reportData.get("orig_no_datas");
        assertNotNull(origNoDatas);
        assertEquals(3, origNoDatas.size());
        assertEquals(395.2f, parseConcCell(origNoDatas.get(0)), 0.1);
        assertEquals(396.1f, parseConcCell(origNoDatas.get(1)), 0.1);
        assertEquals(395.7f, parseConcCell(origNoDatas.get(2)), 0.1);
        
        String origNoAvgStr = (String) reportData.get("orig_no_avg");
        assertNotNull(origNoAvgStr);
        assertEquals(396.0f, parseConcCell(origNoAvgStr), 0.1);
        
        // 验证[NOx]orig
        @SuppressWarnings("unchecked")
        List<String> origNoxDatas = (List<String>) reportData.get("orig_nox_datas");
        assertNotNull(origNoxDatas);
        assertEquals(3, origNoxDatas.size());
        assertEquals(397.5f, parseConcCell(origNoxDatas.get(0)), 0.1);
        assertEquals(398.2f, parseConcCell(origNoxDatas.get(1)), 0.1);
        assertEquals(397.8f, parseConcCell(origNoxDatas.get(2)), 0.1);
        
        String origNoxAvgStr = (String) reportData.get("orig_nox_avg");
        assertNotNull(origNoxAvgStr);
        assertEquals(397.83f, parseConcCell(origNoxAvgStr), 0.1);
    }

    @Test
    void testGenConversionReport_VerifyNOData_O3On() {
        // 准备测试数据
        QcmRecord record = createConversionCheckRecord();
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        
        // 模拟校准系统设备（提供 NO 和 NO2 标气浓度）
        DeviceBase calibDevice = createMockCalibDevice();
        lenient().when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证NO测试数据（O3开）
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        // 验证[NO]rem
        @SuppressWarnings("unchecked")
        List<String> remNoDatas = (List<String>) reportData.get("rem_no_datas");
        assertNotNull(remNoDatas);
        assertEquals(3, remNoDatas.size());
        assertEquals(2.5f, parseConcCell(remNoDatas.get(0)), 0.1);
        assertEquals(2.8f, parseConcCell(remNoDatas.get(1)), 0.1);
        assertEquals(2.6f, parseConcCell(remNoDatas.get(2)), 0.1);
        
        String remNoAvgStr = (String) reportData.get("rem_no_avg");
        assertNotNull(remNoAvgStr);
        assertEquals(2.63f, parseConcCell(remNoAvgStr), 0.1);
        
        // 验证[NOx]rem
        @SuppressWarnings("unchecked")
        List<String> remNoxDatas = (List<String>) reportData.get("rem_nox_datas");
        assertNotNull(remNoxDatas);
        assertEquals(3, remNoxDatas.size());
        assertEquals(398.1f, parseConcCell(remNoxDatas.get(0)), 0.1);
        assertEquals(399.0f, parseConcCell(remNoxDatas.get(1)), 0.1);
        assertEquals(398.5f, parseConcCell(remNoxDatas.get(2)), 0.1);
        
        String remNoxAvgStr = (String) reportData.get("rem_nox_avg");
        assertNotNull(remNoxAvgStr);
        assertEquals(398.53f, parseConcCell(remNoxAvgStr), 0.1);
    }

    @Test
    void testGenConversionReport_VerifyEfficiency() {
        // 准备测试数据
        QcmRecord record = createConversionCheckRecord();
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        
        // 模拟校准系统设备（提供 NO 和 NO2 标气浓度）
        DeviceBase calibDevice = createMockCalibDevice();
        lenient().when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证转换效率
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        // NO转换效率（展示带空格百分号）：99.35 → 百分比 1 位 HALF_EVEN 平局取偶 99.4（前一位 3 为奇，进位）
        String efficiency = (String) reportData.get("efficiency");
        assertNotNull(efficiency);
        assertEquals("99.4 %", efficiency);
    }

    @Test
    void testGenConversionReport_VerifyInstrumentInfo() {
        // 准备测试数据
        QcmRecord record = createConversionCheckRecord();
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        
        // 模拟校准系统设备（提供 NO 和 NO2 标气浓度）
        DeviceBase calibDevice = createMockCalibDevice();
        lenient().when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证仪器信息
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        @SuppressWarnings("unchecked")
        Map<String, String> instrumentInfo = (Map<String, String>) reportData.get("instrument_info");
        assertNotNull(instrumentInfo);
        assertEquals("NO2分析仪SN-NO2-001", instrumentInfo.get("instrument_name_and_no"));
        assertEquals("NO2分析仪", instrumentInfo.get("instrument_name"));
        assertEquals("SN-NO2-001", instrumentInfo.get("instrument_no"));
        assertNotNull(instrumentInfo.get("report_date"));
    }

    @Test
    void testGenConversionReport_VerifyFillerAndReviewer() {
        // 准备测试数据
        QcmRecord record = createConversionCheckRecord();
        record.setCreatedBy("张三");
        record.setUpdatedBy("李四");
        List<QcmRecord> records = Arrays.asList(record);
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟NO2设备
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        
        // 模拟校准系统设备（提供 NO 和 NO2 标气浓度）
        DeviceBase calibDevice = createMockCalibDevice();
        lenient().when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证填表人和复核人
        QcmReport report = reports.get(0);
        Map<String, Object> reportData = report.getReportData();
        
        assertEquals("张三", reportData.get("filer"));
        assertEquals("", reportData.get("reviewer"));
    }

    @Test
    void conversionReport_twentyOneUploadFields_machineKeys() {
        // AC2-05：21 个上报字段的机器键。夹具源值：origNoDatas=[100.1234,100.2,100.3]、
        // origNoAvg=100.20813、efficiency=-50.717754；期望值由源值按气种/指标位数
        // （NO₂→no 浓度 2 位、百分比 1 位）HALF_EVEN 独立复算
        QcmRecord record = createConversionCheckRecord();
        record.setExecutionLog("{"
                + "\"origNoDatas\":[100.1234,100.2,100.3],"
                + "\"origNoxDatas\":[101.5,101.8,101.2],"
                + "\"origNoAvg\":100.20813,"
                + "\"origNoxAvg\":101.5,"
                + "\"remNoDatas\":[200.5,200.8,200.2],"
                + "\"remNoxDatas\":[201.1,201.4,201.7],"
                + "\"remNoAvg\":200.5,"
                + "\"remNoxAvg\":201.4,"
                + "\"efficiency\":-50.717754"
                + "}");
        record.setGasConcentration(new java.math.BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> c = reports.get(0).getReportData();
        String[] listKeys = {"orig_no_datas", "orig_nox_datas", "rem_no_datas", "rem_nox_datas"};
        for (String k : listKeys) {
            assertEquals(3, ((List<?>) c.get(k + "_num")).size(), k);
            assertEquals(3, ((List<?>) c.get(k + "_unit")).size(), k);
            assertEquals("ppb", ((List<?>) c.get(k + "_unit")).get(0), k);
        }
        assertEquals(new BigDecimal("100.12"), ((List<?>) c.get("orig_no_datas_num")).get(0));   // no 浓度 2 位：100.1234→100.12
        assertEquals("100.12 ppb", ((List<?>) c.get("orig_no_datas")).get(0));                   // 展示串 2 位：100.1234→100.12
        String[] scalarKeys = {"orig_no_avg", "orig_nox_avg", "rem_no_avg", "rem_nox_avg"};
        for (String k : scalarKeys) {
            assertNotNull(c.get(k + "_num"), k);
            assertEquals("ppb", c.get(k + "_unit"), k);
        }
        assertEquals(new BigDecimal("100.21"), c.get("orig_no_avg_num"));                        // no 浓度 2 位：100.20813→100.21
        assertEquals(new BigDecimal("-50.7"), c.get("efficiency_num"));                          // 百分比 1 位：-50.717754→-50.7
        assertEquals("%", c.get("efficiency_unit"));
        assertEquals("-50.7 %", c.get("efficiency"));                                            // 百分比 1 位：-50.717754→-50.7
        // 标气浓度两键：NO 与 NO₂ 现同源同值，机器值走受理定格档案对、单位键取档案展示单位词
        Map<String, Object> info = (Map<String, Object>) c.get("instrument_info");
        assertEquals("400 ppb", info.get("no_concentration"));
        assertEquals(new BigDecimal("400.00"), info.get("no_concentration_num"));                // 档案对 concentration()：SO₂ 口径 2 位
        assertEquals("ppb", info.get("no_concentration_unit"));
        assertEquals(new BigDecimal("400.00"), info.get("no2_concentration_num"));               // 同上 2 位
        assertEquals("ppb", info.get("no2_concentration_unit"));
    }

    @Test
    void conversionReport_no2Path_keysPresentButEmpty() {
        // NO₂ 路径键值恒空（composer 无此数据），兄弟键照常输出（列表 []/[]、标量 null + 单位）——
        // 键在值空保证上报面结构稳定，消费方按键取数不因缺数据改形态
        QcmRecord record = createConversionCheckRecord();
        record.setExecutionLog("{"
                + "\"origNoDatas\":[100.1234,100.2,100.3],"
                + "\"origNoxDatas\":[101.5,101.8,101.2],"
                + "\"origNoAvg\":100.2,"
                + "\"origNoxAvg\":101.5,"
                + "\"remNoDatas\":[200.5,200.8,200.2],"
                + "\"remNoxDatas\":[201.1,201.4,201.7],"
                + "\"remNoAvg\":200.5,"
                + "\"remNoxAvg\":201.4,"
                + "\"efficiency\":99.35"
                + "}");

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> c = reports.get(0).getReportData();
        assertEquals(Collections.emptyList(), c.get("orig_no2_datas_num"));
        assertEquals(Collections.emptyList(), c.get("orig_no2_datas_unit"));
        assertNull(c.get("orig_no2_avg_num"));
        assertEquals("ppb", c.get("orig_no2_avg_unit"));
        assertNull(c.get("no2_efficiency_num"));
        assertEquals("%", c.get("no2_efficiency_unit"));
        Map<String, Object> info = (Map<String, Object>) c.get("instrument_info");
        assertNull(info.get("no_concentration_num"));
        assertNull(info.get("no_concentration_unit"));
    }

    @Test
    void conversionReport_inListMissingRound_nullPlaceholderKeepsLength() {
        // 表内个别空——第 3 轮 null 经既有 convertToFloatList 跳过（展示串行为不动），
        // 机器值列表与展示列表等长（2 格），三键保持等长
        QcmRecord record = createConversionCheckRecord();
        record.setExecutionLog("{"
                + "\"origNoDatas\":[100.1234,100.2,null],"
                + "\"origNoxDatas\":[101.5,101.8,101.2],"
                + "\"origNoAvg\":100.2,"
                + "\"origNoxAvg\":101.5,"
                + "\"remNoDatas\":[200.5,200.8,200.2],"
                + "\"remNoxDatas\":[201.1,201.4,201.7],"
                + "\"remNoAvg\":200.5,"
                + "\"remNoxAvg\":201.4,"
                + "\"efficiency\":99.35"
                + "}");

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> c = reports.get(0).getReportData();
        assertEquals(2, ((List<?>) c.get("orig_no_datas")).size());
        assertEquals(2, ((List<?>) c.get("orig_no_datas_num")).size());
        assertEquals(2, ((List<?>) c.get("orig_no_datas_unit")).size());
        assertEquals(new BigDecimal("100.12"), ((List<?>) c.get("orig_no_datas_num")).get(0));   // no 浓度 2 位：100.1234→100.12
        assertEquals(new BigDecimal("100.20"), ((List<?>) c.get("orig_no_datas_num")).get(1));   // no 浓度 2 位：100.2→100.20
        assertEquals("100.2 ppb", ((List<?>) c.get("orig_no_datas")).get(1));
    }

    @Test
    void conversionReport_minutesCompressedAlongValues_middleNullReading() {
        DateTimeUtils.setZone(ZoneId.of("Asia/Shanghai"));
        // origNo 第 2 轮读数 null（无数据哨兵轮）→ 读数压缩 2 格，orig_no_datas_minute 与读数同步压缩：
        // 第 3 位读数的分钟必须还是它自己的分钟，不得错拿第 2 位（错位=对读者错误陈述读数出处）
        QcmRecord record = createConversionCheckRecord();
        record.setExecutionLog("{"
                + "\"origNoDatas\":[100.1234,null,100.3],"
                + "\"origNoxDatas\":[101.5,101.8,101.2],"
                + "\"origNoAvg\":100.2,"
                + "\"origNoxAvg\":101.5,"
                + "\"remNoDatas\":[200.5,200.8,200.2],"
                + "\"remNoxDatas\":[201.1,201.4,201.7],"
                + "\"remNoAvg\":200.5,"
                + "\"remNoxAvg\":201.4,"
                + "\"efficiency\":99.35,"
                + "\"origNoMinutes\":[\"2026-12-07T00:05:00Z\",\"2026-12-07T00:15:00Z\",\"2026-12-07T00:25:00Z\"]"
                + "}");
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));
        DeviceBase no2Device = createMockDevice("esa-no2", "NO2分析仪", "SN-NO2-001");
        lenient().when(mockDeviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> c = reports.get(0).getReportData();
        assertEquals(Arrays.asList("2026-12-07T08:05:00+08:00", "2026-12-07T08:25:00+08:00"),
                c.get("orig_no_datas_minute"), "中间 null 读数连同其分钟一起丢弃，分钟跟读数走");
        assertEquals(2, ((List<?>) c.get("orig_no_datas_minute")).size());
    }

    // ==================== 辅助方法 ====================

    private static float parseConcCell(String cell) {
        return Float.parseFloat(cell.replaceAll("(?i)ppb|ppm|\\s", "").trim());
    }

    private static float parsePercentCell(String cell) {
        return Float.parseFloat(cell.replace("%", "").trim());
    }

    /**
     * 创建转换效率检查记录
     */
    /**
     * D2（一本账 2026-09-18）：转换报告 no/no2 两格浓度按受理定格成对单位展示；
     * 一本账下 NO 与 NO₂ 同一钢瓶源、同一 record 定格，两格同值是有意为之。
     */
    @Test
    void ledgerPairedUnit_displayedVerbatim_notGasDefaultUnit() {
        QcmRecord record = createConversionCheckRecord();  // NO2 code，默认单位 ppb
        record.setGasConcentration(new java.math.BigDecimal("50"));
        record.setGasConcentrationUnit("ppm");
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(record));

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        @SuppressWarnings("unchecked")
        Map<String, String> instrumentInfo =
                (Map<String, String>) reports.get(0).getReportData().get("instrument_info");
        assertEquals("50 ppm", instrumentInfo.get("no_concentration"),
                "成对定格单位 ppm 不得被 NO2 默认 ppb 覆盖");
        assertEquals("50 ppm", instrumentInfo.get("no2_concentration"),
                "NO 与 NO₂ 同一 record 定格，两格同值（成对单位保留）");
    }

    private QcmRecord createConversionCheckRecord() {
        QcmRecord record = new QcmRecord();
        record.setId(1L);
        record.setQualityControlType("5");  // CONVERSION_CHECK code
        record.setParameter("2");  // NO2 code (使用 code 而不是 name)
        record.setStartTime(startTime);
        record.setEndTime(endTime);
        record.setExecutionStatus(2); // 成功状态
        
        // 模拟转换效率测试的执行日志
        String executionLog = "{"
                // NO2测试数据
                + "\"remNo2Datas\":[398.5,399.2,398.8],"
                + "\"origNo2Avg\":398.83,"
                + "\"efficiency2\":99.7,"
                // NO测试数据 - O3关
                + "\"origNoDatas\":[395.2,396.1,395.7],"
                + "\"origNoxDatas\":[397.5,398.2,397.8],"
                + "\"origNoAvg\":396.0,"
                + "\"origNoxAvg\":397.83,"
                // NO测试数据 - O3开
                + "\"remNoDatas\":[2.5,2.8,2.6],"
                + "\"remNoxDatas\":[398.1,399.0,398.5],"
                + "\"remNoAvg\":2.63,"
                + "\"remNoxAvg\":398.53,"
                // NO转换效率
                + "\"efficiency\":99.35"
                + "}";
        
        record.setExecutionLog(executionLog);
        record.setResultEvaluation("转换效率测试合格");
        record.setCreatedBy("admin");
        record.setUpdatedBy("admin");
        record.setCreateTime(startTime);
        
        return record;
    }

    /**
     * 创建模拟的设备对象
     */
    private DeviceBase createMockDevice(String id, String name, String sn) {
        DeviceBase device = mock(DeviceBase.class);
        lenient().when(device.getId()).thenReturn(id);
        lenient().when(device.getName()).thenReturn(name);
        lenient().when(device.getSn()).thenReturn(sn);
        
        // 设置属性
        Map<String, AttributeBase<?>> attrs = new HashMap<>();
        
        // 添加NO和NO2标气浓度属性
        AttributeBase<?> noConcentration = mock(AttributeBase.class);
        lenient().when(noConcentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put("NOStdGasConcentration", noConcentration);
        
        AttributeBase<?> no2Concentration = mock(AttributeBase.class);
        lenient().when(no2Concentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put("NO2StdGasConcentration", no2Concentration);
        
        lenient().when(device.getAttrs()).thenReturn(attrs);
        
        return device;
    }

    /**
     * 创建模拟的校准系统设备（sms-calib）
     */
    private DeviceBase createMockCalibDevice() {
        DeviceBase device = mock(DeviceBase.class);
        lenient().when(device.getId()).thenReturn("sms-calib");
        lenient().when(device.getName()).thenReturn("校准系统");
        lenient().when(device.getSn()).thenReturn("SN-CALIB-001");
        
        // 设置属性
        Map<String, AttributeBase<?>> attrs = new HashMap<>();
        
        // 添加NO和NO2标气浓度属性
        AttributeBase<?> noConcentration = mock(AttributeBase.class);
        lenient().when(noConcentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put("NOStdGasConcentration", noConcentration);
        
        AttributeBase<?> no2Concentration = mock(AttributeBase.class);
        lenient().when(no2Concentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put("NO2StdGasConcentration", no2Concentration);
        
        lenient().when(device.getAttrs()).thenReturn(attrs);
        
        return device;
    }
}

