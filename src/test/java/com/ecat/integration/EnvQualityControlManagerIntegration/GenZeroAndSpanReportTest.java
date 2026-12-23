package com.ecat.integration.EnvQualityControlManagerIntegration;

import com.ecat.core.State.AttributeBase;
import com.ecat.core.Device.DeviceBase;
import com.ecat.core.Device.DeviceRegistry;
import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.core.Utils.DateTimeUtils;
import com.ecat.integration.EcatCoreRuoyiIntegration.EcatCoreRuoyiIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecordKeyParam;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmReport;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordKeyParamMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmRecordService;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ZeroRecordPairingService;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.GenZeroAndSpanReport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * GenZeroAndSpanReport 单元测试类
 * 测试仪器运行状况检查/校准记录表（零跨报告）生成
 * 
 * @version 1.0
 *
 * @author coffee
 */
@ExtendWith(MockitoExtension.class)
class GenZeroAndSpanReportTest {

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
        cal.set(2025, Calendar.JANUARY, 10, 8, 0, 0);
        startTime = cal.toInstant();
        
        cal.set(2025, Calendar.JANUARY, 10, 10, 0, 0);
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

    /** 零跨日循环逐日隔离：坏日（execution_log 分钟键非合法时刻 → 报告构造硬抛）只跳过该日并告警，
     * 不让整窗报告中断——本分支新增抛点（非法时刻/快照缺失/选择器）任一命中都不得一坏毁全窗；
     * 好日照常出报告，坏数据由日志可见。 */
    @Test
    void generate_brokenDay_skipsOnlyThatDay_goodDayStillReports() {
        QcmRecord goodZero = createZeroCheckRecord("1");
        QcmRecord goodSpan = createSpanCheckRecord("1");
        // 坏日：另一自然日，零点记录的分钟键被外部改坏（非合法时刻）
        QcmRecord brokenZero = createZeroCheckRecord("1");
        brokenZero.setId(11L);
        Calendar badDay = Calendar.getInstance();
        badDay.set(2025, Calendar.JANUARY, 11, 8, 0, 0);
        brokenZero.setStartTime(badDay.toInstant());
        brokenZero.setExecutionLog("{\"resultValue\":1.5,\"deviceValue\":-7.5,"
                + "\"deviceValueMinute\":\"not-a-time\"}");
        QcmRecord brokenDaySpan = createSpanCheckRecord("1");
        brokenDaySpan.setId(12L);
        Calendar badDaySpan = Calendar.getInstance();
        badDaySpan.set(2025, Calendar.JANUARY, 11, 9, 0, 0);
        brokenDaySpan.setStartTime(badDaySpan.toInstant());

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(brokenZero, brokenDaySpan, goodZero, goodSpan));

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        assertEquals(1, reports.size(), "坏日逐日跳过，好日零跨报告照常产出");
    }

    @Test
    void testGenZeroAndSpanReport_SO2() {
        // 准备测试数据 - SO2零跨检查（零点 + 跨度，使用 parameter code="1"）
        List<QcmRecord> records = Arrays.asList(
            createZeroCheckRecord("1"),  // SO2 code
            createSpanCheckRecord("1")   // SO2 code
        );
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟SO2设备和校准系统
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        // DeviceBase calibDevice = createMockCalibDevice();
        when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);
        // when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证结果
        assertNotNull(reports);
        assertEquals(1, reports.size());
        
        QcmReport report = reports.get(0);
        assertNotNull(report);
        assertEquals("ReportD2", report.getComponent());
        assertNotNull(report.getReportData());
        
        // 验证报告数据
        @SuppressWarnings("unchecked")
        Map<String, Object> reportData = report.getReportData();
        assertTrue(reportData.containsKey("title"));
        assertTrue(reportData.containsKey("instrument_info"));
        assertTrue(reportData.containsKey("calibration_points"));
        assertTrue(reportData.containsKey("zero_drift_result"));
        assertTrue(reportData.containsKey("span_80_drift_result"));
        assertTrue(reportData.containsKey("key_parameters"));
    }

    @Test
    void testGenZeroAndSpanReport_MultipleGases() {
        // 准备测试数据 - 多种气体的零跨检查（使用 parameter code）
        List<QcmRecord> records = Arrays.asList(
            createZeroCheckRecord("1"),  // SO2 code
            createSpanCheckRecord("1"),  // SO2 code
            createZeroCheckRecord("2"),  // NO2 code
            createSpanCheckRecord("2")   // NO2 code
        );
        
        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(records);

        // 模拟所有气体设备和校准系统
        setupMockDevices();

        // 执行测试
        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        // 验证结果 - 应生成2个报告（SO2、NO2各一个）
        assertNotNull(reports);
        assertEquals(2, reports.size());
        
        // 验证每个报告都有正确的组件
        for (QcmReport report : reports) {
            assertEquals("ReportD2", report.getComponent());
            assertNotNull(report.getReportData());
        }
    }

    @Test
    void calibrationResponse_usesVerificationValue_notStdValue() {
        QcmRecord zero = createZeroCheckRecord("1");
        zero.setExecutionLog("{"
                + "\"result\":{"
                + "\"resultValue\":1.5,"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":-7.5,"
                + "\"verificationValue\":12.5,"
                + "\"isPass\":true"
                + "},"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736470800000}],"
                + "\"stdGasConcentration\":\"400\""
                + "}");
        QcmRecord span = createSpanCheckRecord("1");
        span.setExecutionLog("{"
                + "\"result\":{"
                + "\"resultValue\":1.1,"
                + "\"stdValue\":400.0,"
                + "\"deviceValue\":395.0,"
                + "\"verificationValue\":398.0,"
                + "\"isPass\":true"
                + "},"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736474400000}]"
                + "}");
        // 一本账 2026-09-18 定案：报告浓度唯一读源 = qcm_record 表列成对（受理定格）；
        // zero 行残留的旧 stdGasConcentration JSON 键作废不兜底，定格取 span 行
        span.setGasConcentration(new java.math.BigDecimal("400"));
        span.setGasConcentrationUnit("ppb");

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(zero, span));
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        @SuppressWarnings("unchecked")
        Map<String, Object> reportData = reports.get(0).getReportData();
        @SuppressWarnings("unchecked")
        Map<String, Object> instrumentInfo = (Map<String, Object>) reportData.get("instrument_info");
        assertEquals("400 ppb", instrumentInfo.get("gas_concentration"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> points = (List<Map<String, Object>>) reportData.get("calibration_points");
        assertEquals("12.5 ppb", points.get(0).get("calibration_value"));
        assertEquals("398 ppb", points.get(1).get("calibration_value"));
    }

    @Test
    void keyParameters_fromFrozenTable_liveFallbackAndEnrichDropped() {
        // 关键参数行改线（R5）：唯一来源=qcm_record_key_param 冻结子表（SDK KeyParameter 同源），
        // 行值原文渲染（写入侧契约=单位已并入 value）；log 快照合并与 live 设备表兜底、单位补全删除——
        // 日志快照里的主浓度残留行不再出现，SDK 给什么报告显示什么。
        QcmRecord zero = zeroUnchecked(0.2);
        QcmRecord span = createSpanCheckRecord("1");
        span.setExecutionLog("{"
                + "\"resultValue\":1.1,\"stdValue\":400.0,\"deviceValue\":395.0,\"isPass\":true},"
                + "\"keyParametersSnapshot\":["
                + "{\"tName\":\"CO浓度\",\"tValue\":\"1\"},"
                + "{\"tName\":\"样气流量\",\"tValue\":\"0.5\"}"
                + "]}");
        QcmRecordKeyParamMapper keyParamMapper = mock(QcmRecordKeyParamMapper.class);
        lenient().when(mockMry.getSpringBean(QcmRecordKeyParamMapper.class)).thenReturn(keyParamMapper);
        lenient().when(keyParamMapper.selectByRecordId(1L)).thenReturn(Collections.emptyList());
        QcmRecordKeyParam flowRow = new QcmRecordKeyParam();
        flowRow.setName("样气流量");
        flowRow.setValue("0.5");
        flowRow.setUnit("L/min");
        flowRow.setRefRange("");
        lenient().when(keyParamMapper.selectByRecordId(2L)).thenReturn(Collections.singletonList(flowRow));

        Map<String, Object> c = contentOf(gen(zero, span));
        List<Map<String, Object>> keyParams = keyParametersOf(c);
        assertEquals(1, keyParams.size(), "关键参数只出冻结子表行（log 快照合并已删）");
        assertEquals("样气流量", keyParams.get(0).get("tName"));
        assertEquals("0.5 L/min", keyParams.get(0).get("tValue"), "unit 非空时补拼在值后");
        assertEquals("", keyParams.get(0).get("tRange"));
    }

    @Test
    void calibrationResponse_emptyWhenCalibratedButNoVerification() {
        // 已完成自动校准相位但无复测值/复测分钟：标定值列空、机器值 null、单位照常（不适用与无值同形输出）
        QcmRecord zero = createZeroCheckRecord("1");
        zero.setExecutionLog("{"
                + "\"result\":{"
                + "\"resultValue\":1.5,"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":-7.5,"
                + "\"isPass\":true"
                + "},"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736470800000}]"
                + "}");
        Map<String, Object> c = contentOf(gen(zero, spanStable()));
        List<Map<String, Object>> pts = calibrationPoints(c);
        assertEquals("-", pts.get(0).get("calibration_value"), "量缺失统一占位横杠（展示口径 D 表）");
        assertNull(pts.get(0).get("calibration_value_num"));
        assertEquals("ppb", pts.get(0).get("calibration_value_unit"));
    }

    @Test
    void checkOnlyRecord_zeroSide_calibrationValueEmpty_spanSideUntouched() {
        QcmRecord checkOnlyZero = createCheckOnlyZeroRecord("1");          // 码 8；无已完成 calibration 相位、无 verificationValue
        QcmRecord calibratedSpan = createCalibratedSpanRecord("1");        // 检查及校准跨度：日志补已完成 calibration 相位与 verificationValue

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(checkOnlyZero, calibratedSpan));
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);

        assertEquals(1, reports.size());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> pts = (List<Map<String, Object>>) reports.get(0).getReportData().get("calibration_points");
        assertEquals("-", pts.get(0).get("calibration_value"), "只检查侧标定值无值占位横杠（展示口径 D 表）");
        assertNotEquals("", pts.get(0).get("display_value"), "只检查侧显示值有值");
        assertNotEquals("", pts.get(1).get("calibration_value"), "及校准侧各自独立判断");
        assertFalse(QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(checkOnlyZero.getExecutionLog()),
                "前提自证：只检查记录无已完成校准相位");
    }

    @Test
    void reportContent_carriesMachineValuesBesideDisplayStrings() {
        // SO2 零点记录（deviceValue=0.35, stdValue=0, resultValue=0.35）+ 跨度记录
        // （档案浓度 400ppb、deviceValue=398.7654、resultValue=-0.30865）；
        // 期望值由源值按气种/指标位数（composer 统一配置源：SO₂ 浓度 2 位、百分比 1 位）HALF_EVEN 独立复算
        QcmRecord zero = createZeroCheckRecord("1");
        zero.setExecutionLog("{"
                + "\"resultValue\":0.35,"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":0.35,"
                + "\"isPass\":true"
                + "}");
        QcmRecord span = createSpanCheckRecord("1");
        span.setExecutionLog("{"
                + "\"resultValue\":-0.30865,"
                + "\"stdValue\":400.0,"
                + "\"deviceValue\":398.7654,"
                + "\"isPass\":true"
                + "}");
        // 一本账定案：报告标气浓度唯一读源 = 受理定格成对表列，定格在跨度行
        span.setGasConcentration(new BigDecimal("400"));
        span.setGasConcentrationUnit("ppb");

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(zero, span));
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> content = reports.get(0).getReportData();
        Map<String, Object> info = (Map<String, Object>) content.get("instrument_info");
        assertEquals("400 ppb", info.get("gas_concentration"));
        assertEquals(new BigDecimal("400"), info.get("gas_concentration_num"));      // 受理定格档案量落库原值直取（不再二次修约）
        assertEquals("ppb", info.get("gas_concentration_unit"));
        List<Map<String, Object>> pts = (List<Map<String, Object>>) content.get("calibration_points");
        assertEquals("0.35 ppb", pts.get(0).get("display_value"));
        assertEquals(new BigDecimal("0.35"), pts.get(0).get("display_value_num"));   // SO₂ 2 位：0.35→0.35
        assertEquals("ppb", pts.get(0).get("display_value_unit"));
        assertEquals("398.77 ppb", pts.get(1).get("display_value"));                 // SO₂ 2 位：398.7654→398.77
        assertEquals(new BigDecimal("398.77"), pts.get(1).get("display_value_num")); // SO₂ 2 位：398.7654→398.77
        assertEquals("500 ppb", content.get("full_span"));   // 满量程展示常量与 display() 同一「值+空格+单位」口径
        assertEquals(new BigDecimal("500.00"), content.get("full_span_num"));        // 满量程常量机器值走 concentration()：SO₂ 口径 2 位，500→500.00
        assertEquals("ppb", content.get("full_span_unit"));
        assertEquals("-0.3 %", content.get("span_80_drift_result"));  // 跨度漂移百分比 1 位，与机器值 -0.3 同源
        assertEquals(new BigDecimal("-0.3"), content.get("span_80_drift_result_num"));   // 百分比 1 位：-0.30865→-0.3
        assertEquals("%", content.get("span_80_drift_result_unit"));
        assertEquals("0.35 ppb", content.get("zero_drift_result"));
        assertEquals(new BigDecimal("0.35"), content.get("zero_drift_result_num"));  // SO₂ 2 位：0.35→0.35
    }

    @Test
    void checkOnlySide_emptyCalibrationValue_nullNumWithGasUnit() {
        // 只检查零点记录（码 8；无已完成 calibration 相位、无 verificationValue）+ 检查及校准跨度记录
        QcmRecord checkOnlyZero = createCheckOnlyZeroRecord("1");
        QcmRecord calibratedSpan = createCalibratedSpanRecord("1");

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(checkOnlyZero, calibratedSpan));
        DeviceBase so2Device = createMockDevice("esa-so2", "SO2分析仪", "SN-SO2-001", "SO2");
        when(mockDeviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        List<Map<String, Object>> pts =
                (List<Map<String, Object>>) reports.get(0).getReportData().get("calibration_points");
        assertEquals("-", pts.get(0).get("calibration_value"));
        assertNull(pts.get(0).get("calibration_value_num"));
        assertEquals("ppb", pts.get(0).get("calibration_value_unit"));
        assertNotEquals("-", pts.get(1).get("calibration_value"));
        assertNotNull(pts.get(1).get("calibration_value_num"));
    }

    @Test
    void coReport_readingsInPpm() {
        // CO：零点记录 = createZeroCheckRecord 同体但 parameter "4"（"4"=CO）、deviceValue 40000.0；
        // 跨度记录 = createCalibratedSpanRecord 同体但 parameter "4"。
        // 期望由夹具源值推导：40000 ppb ÷ 1000 = 40 → CO ppm 3 位 HALF_EVEN = 40.000，展示串去尾零 "40 ppm"
        QcmRecord zero = createZeroCheckRecord("4");
        zero.setExecutionLog("{"
                + "\"resultValue\":1.5,"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":40000.0,"
                + "\"isPass\":true"
                + "}");
        QcmRecord span = createCalibratedSpanRecord("4");

        when(mockQualityControlRecordsService.selectQcmRecordByTypeTime(
                any(Instant.class), any(Instant.class), any(), any(Integer.class)))
                .thenReturn(Arrays.asList(zero, span));
        DeviceBase coDevice = createMockDevice("esa-co", "CO分析仪", "SN-CO-001", "CO");
        when(mockDeviceRegistry.getDeviceByID("esa-co")).thenReturn(coDevice);

        List<QcmReport> reports = reportGenerator.generate(startTime, endTime);
        assertEquals(1, reports.size());
        Map<String, Object> content = reports.get(0).getReportData();
        List<Map<String, Object>> pts = (List<Map<String, Object>>) content.get("calibration_points");
        assertEquals("40 ppm", pts.get(0).get("display_value"));
        assertEquals(new BigDecimal("40.000"), pts.get(0).get("display_value_num"));
        assertEquals("ppm", pts.get(0).get("display_value_unit"));
        assertEquals("50 ppm", content.get("full_span"));
        assertEquals(new BigDecimal("50.00"), content.get("full_span_num"));  // CO 满量程常量 2 位（同 SO2 侧 500.00）
        assertEquals("ppm", content.get("full_span_unit"));
    }

    // ==================== 跨度漂移配对呈现（零点行形态 / span_zero_note / 设备系数行） ====================
    // 期望值均由 execution_log 源值独立复算：漂移 = (deviceValue − 所减零点 − stdValue) ÷ stdValue × 100，
    // 百分比 1 位 HALF_EVEN；浓度展示经量工厂同一修约（SO₂ 2 位，display() 口径）。

    @Test
    void reportSpanDrift_equalsRecordCalculatedValue_andNoteNamesSource() {
        // 独立复算：(398.765 − 0.35 − 400) ÷ 400 × 100 = −0.39625 → 百分比 1 位 HALF_EVEN 得 −0.4
        Map<String, Object> c = contentOf(gen(zeroUnchecked(0.35), spanPaired(398.765, 400, -0.39625, 0.35f)));
        List<Map<String, Object>> pts = calibrationPoints(c);
        assertEquals(new BigDecimal("-0.4"), c.get("span_80_drift_result_num"));    // 百分比 1 位：-0.39625→-0.4
        assertEquals("-0.4 %", c.get("span_80_drift_result"));                      // 1 位与 2 位修约去尾零后同串（-0.40→-0.4）
        assertEquals("已减零点漂移 0.35 ppb（来源：配对记录的检查读数）", c.get("span_zero_note"));
        assertEquals("0.35 ppb", pts.get(0).get("display_value"));
    }

    @Test
    void zeroRow_manual_displaysEnteredValue_othersDash_stampFromSpanOnly() {
        // 录入 0.5；夹具漂移 (398.375 − 0.5 − 400) ÷ 400 × 100 = −0.53125，源值与示意一致
        Map<String, Object> c = contentOf(gen(spanManual(0.5, -0.53125)));
        List<Map<String, Object>> pts = calibrationPoints(c);
        assertEquals("-", pts.get(0).get("start_time"));
        assertEquals("-", pts.get(0).get("end_time"));
        assertEquals("-", pts.get(0).get("standard_concentration"));
        assertEquals("-", pts.get(0).get("calibration_value"));
        assertEquals("0.5 ppb", pts.get(0).get("display_value"));
        assertEquals("0.5 ppb", c.get("zero_drift_result"));
        assertEquals(new BigDecimal("0.50"), pts.get(0).get("display_value_num"));   // SO₂ 2 位：0.5→0.50
        assertNull(pts.get(0).get("standard_concentration_num"));
        assertEquals("ppb", pts.get(0).get("standard_concentration_unit"));
        assertEquals("-", c.get("zero_calibration_result"));
        assertEquals("零点漂移为人工录入", c.get("span_zero_note"));
        assertEquals("pass", instrumentInfoOf(c).get("qc_stamp"), "零点侧无结论，合格章只看跨度侧");
    }

    @Test
    void zeroRow_spanOnly_allDash_noteSaysZeroNotSubtracted() {
        Map<String, Object> c = contentOf(gen(spanOnly(400, 400.4)));
        List<Map<String, Object>> pts = calibrationPoints(c);
        for (String k : new String[]{"start_time", "end_time", "standard_concentration", "display_value", "calibration_value"}) {
            assertEquals("-", pts.get(0).get(k), k);
        }
        assertEquals("-", c.get("zero_drift_result"));
        assertNull(c.get("zero_drift_result_num"));
        assertEquals("未配对零点记录，跨度漂移未减零点", c.get("span_zero_note"));
        assertEquals("pass", instrumentInfoOf(c).get("qc_stamp"));
    }

    @Test
    void zeroRow_pairedZeroDeleted_allDash_noteSaysDeleted() {
        Map<String, Object> c = contentOf(gen(null, spanWithDeletedPair()));
        assertEquals("-", calibrationPoints(c).get(0).get("display_value"));
        assertEquals("配对的零点记录已删除", c.get("span_zero_note"));
    }

    @Test
    void zeroRow_spanThenZero_showsLaterZero_noteSaysOrder() {
        // 先跨后零：零点 start_time 晚于跨度（跨度夹具 09:00，零点挪到 10:00）
        QcmRecord zero = zeroUnchecked(0.2);
        zero.setStartTime(endTime);
        Map<String, Object> c = contentOf(gen(zero, spanOnly(400, 400.4)));
        assertNotEquals("-", calibrationPoints(c).get(0).get("start_time"));
        assertEquals("先执行跨度后零点，跨度漂移未扣零点漂移", c.get("span_zero_note"));
    }

    @Test
    void zeroRow_spanOnlyWithEarlierZero_showsRealZeroRow_noteSaysNotSubtracted() {
        // 跨度触发（SPAN_ONLY）时同日前零尚未成功，报告按时间配到前零：零点行照真实记录、只注明未减；
        // 零点造为不合格以证合格章计入零点侧（零点侧有结论即参与 overall）
        QcmRecord zero = zeroUnchecked(0.2);
        zero.setExecutionLog("{"
                + "\"resultValue\":0.2,"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":0.2,"
                + "\"isPass\":false"
                + "}");
        zero.setIsPass(false);
        Map<String, Object> c = contentOf(gen(zero, spanOnly(400, 400.4)));
        assertEquals("0.2 ppb", calibrationPoints(c).get(0).get("display_value"));
        assertEquals("未配对零点记录，跨度漂移未减零点", c.get("span_zero_note"));
        assertEquals("fail", instrumentInfoOf(c).get("qc_stamp"), "零点侧有结论，合格章计入零点侧");
    }

    @Test
    void spanMinusZeroWithoutSnapshot_throws() {
        // SPAN_MINUS_ZERO 必带零点漂移快照（完成时五列成组冻结）；缺失即数据破坏，硬抛不重算——
        // 重算值可能不是 composer 实际所减的数，破坏「判定与报告是同一个数」
        QcmRecord zero = zeroUnchecked(0.35);
        QcmRecord span = spanPaired(398.765, 400, -0.39625, 0.35f);
        span.setZeroResponsePpb(null);
        assertThrows(IllegalStateException.class, () -> gen(zero, span));
    }

    @Test
    void spanManualWithoutSnapshot_throws() {
        // 人工录入必有录入值快照（composer 写公式时同写值）；缺失即数据破坏，同⑤硬抛带记录 id 可定位
        QcmRecord span = spanManual(0.5, -0.53125);
        span.setZeroResponsePpb(null);
        assertThrows(IllegalStateException.class, () -> gen(span));
    }

    @Test
    void pairedZeroCalibrated_noteNamesVerificationValue_andFailedZeroIsNoted() {
        // 零点行展示检查读数 0.5，实际减的是校准后复测值 0.12——不注明来源则读者复算对不上；
        // 跨度夹具源值自洽：(398.536 − 0.12 − 400) ÷ 400 × 100 = −0.396
        Map<String, Object> c = contentOf(gen(zeroCalibrated(0.5, 0.12, false), spanPaired(398.536, 400, -0.396, 0.12f)));
        assertEquals("已减零点漂移 0.12 ppb（来源：配对记录的校准后复测值）\n零点检查不合格", c.get("span_zero_note"));
        assertEquals("0.5 ppb", calibrationPoints(c).get(0).get("display_value"), "零点行展示检查读数、实际减的是复测值");
    }

    @Test
    void legacyRecords_noSpanZeroNote_andDisplayUnchanged() {
        Map<String, Object> c = contentOf(gen(legacyZero(), legacySpan()));
        assertEquals("", c.get("span_zero_note"));
    }

    // ==================== 取值分钟键与超时说明 ====================
    // 分钟键期望值由夹具 UTC 分钟按站点业务时区（Asia/Shanghai）推导：00:05Z = 08:05+08:00。

    @Test
    void minuteKeys_besideReadings_aligned_andIso() {
        DateTimeUtils.setZone(ZoneId.of("Asia/Shanghai"));
        // 零点：deviceValue 0.35 @00:05Z 未校准；跨度：device 398.765 @00:20Z，复测 398.9 @00:26Z（已校准）
        Map<String, Object> c = contentOf(gen(zeroAt("0.35", "2026-12-07T00:05:00Z"),
                spanCalibratedAt("398.765", "2026-12-07T00:20:00Z", "398.9", "2026-12-07T00:26:00Z")));
        List<Map<String, Object>> pts = calibrationPoints(c);
        assertEquals("2026-12-07T08:05:00+08:00", pts.get(0).get("display_value_minute"),
                "ISO-8601 带时区偏移（站点业务时区）");
        assertNull(pts.get(0).get("calibration_value_minute"), "未校准无复测分钟");
        assertEquals("2026-12-07T08:20:00+08:00", pts.get(1).get("display_value_minute"));
        assertEquals("2026-12-07T08:26:00+08:00", pts.get(1).get("calibration_value_minute"));
        // 存量记录（execution_log 无分钟键）：minute 键为 null
        Map<String, Object> legacy = contentOf(gen(legacyZero(), legacySpan()));
        assertNull(calibrationPoints(legacy).get(0).get("display_value_minute"));
    }

    @Test
    void timeoutReading_addsRemarkLine_stableAddsNone() {
        DateTimeUtils.setZone(ZoneId.of("Asia/Shanghai"));
        // 00:21Z = 08:21（Asia/Shanghai）；夹具配置 t=1280、轨迹实际耗时 elapsed=1283（轮询节拍使
        // elapsed∈[t, t+poll)）——备注断言写配置值不写 elapsed，锁定「t 取有效配置值」口径
        assertEquals("零点：等待 1280 秒未达稳定，取 08:21 均值",
                contentOf(gen(zeroTimedOut("0.35", "2026-12-07T00:21:00Z", 1280, 1283), spanStable())).get("remark"));
        assertEquals("", contentOf(gen(zeroStable(), spanStable())).get("remark"), "稳定取值不写说明");
    }

    @Test
    void verificationTimeout_remarkUsesVerificationWaitOverride() {
        DateTimeUtils.setZone(ZoneId.of("Asia/Shanghai"));
        // 复测段超时：主段 STABLE 不写说明；复测等待秒数取 params 覆盖值 250（≠默认 300），
        // 锁「复测段专用访问点」与「覆盖值分支」；分钟 = 复测取值分钟 00:26Z = 08:26
        Map<String, Object> c = contentOf(gen(zeroVerificationTimedOut(), spanStable()));
        assertEquals("零点：等待 250 秒未达稳定，取 08:26 均值", c.get("remark"));
        assertEquals("2026-12-07T08:26:00+08:00", calibrationPoints(c).get(0).get("calibration_value_minute"),
                "已校准零点的复测分钟键取复测取值分钟");
    }

    @Test
    void keyParameters_deviceCoefficientRows_singleChannelFour_noxEight_nullShownAsDash() {
        Map<String, Object> c = contentOf(genWithCoeffs(singleChannel("SO2", 1.023f, 0.4f, null, null)));
        List<Map<String, Object>> tail = tailRows(c, 4);
        assertEquals(Arrays.asList("校准前斜率", "校准前截距", "校准后斜率", "校准后截距"),
                Arrays.asList(tail.get(0).get("tName"), tail.get(1).get("tName"),
                        tail.get(2).get("tName"), tail.get(3).get("tName")));
        assertEquals("1.02", tail.get(0).get("tValue"));   // 系数裸值：斜率按 CURVE_SLOPE 2 位修约、不带单位（A 表）
        assertEquals("-", tail.get(2).get("tValue"));
        assertEquals("", tail.get(0).get("tRange"));
        Map<String, Object> nox = contentOf(genWithCoeffs(
                noxChannels("NO", 1.1f, 0.1f, 1.2f, 0.2f, "NOX", 1.3f, 0.3f, null, null)));
        List<Map<String, Object>> noxTail = tailRows(nox, 8);
        assertEquals(8, noxTail.size());
        assertEquals("NO·校准后截距", noxTail.get(3).get("tName"));
        assertEquals("0.2", noxTail.get(3).get("tValue"));      // 截距按通道原生单位 ppb 3 位修约、裸值不带单位
        assertEquals("NOX·校准前斜率", noxTail.get(4).get("tName"));
        assertEquals("1.3", noxTail.get(4).get("tValue"));
        assertEquals("NOX·校准后斜率", noxTail.get(6).get("tName"));
        assertEquals("-", noxTail.get(6).get("tValue"));
        assertFalse(hasCoeffRows(contentOf(gen(legacyZero(), legacySpan()))), "存量无 device_coeffs 列不出系数行");
    }

    @Test
    void keyParameters_coeffRows_doubleRecordMultiChannel_sidePrefixBeforeChannel() {
        // 双记录 × 多通道组合前缀：侧前缀（零点·/跨度·）在前、通道前缀（NO·/NOX·）在后，零点 8 行在前跨度 8 行在后
        String noxCoeffs = noxChannels("NO", 1.1f, 0.1f, 1.2f, 0.2f, "NOX", 1.3f, 0.3f, null, null);
        QcmRecord zero = zeroUnchecked(0.2);
        zero.setDeviceCoeffs(noxCoeffs);
        QcmRecord span = spanOnly(400, 400.4);
        span.setDeviceCoeffs(noxCoeffs);
        List<Map<String, Object>> tail = tailRows(contentOf(gen(zero, span)), 16);
        assertEquals(16, tail.size());
        assertEquals("零点·NO·校准前斜率", tail.get(0).get("tName"));
        assertEquals("零点·NOX·校准后截距", tail.get(7).get("tName"));
        assertEquals("跨度·NO·校准前斜率", tail.get(8).get("tName"));
        assertEquals("跨度·NOX·校准后斜率", tail.get(14).get("tName"));
    }

    @Test
    void keyParameters_coeffRows_afterEqualsBefore_markedUnmodified() {
        // 校准后系数按结构位 modified=false 判定 →「数值（未修改）」（系数裸值不带单位）；不同 → 裸值；校准前行不加标注
        Map<String, Object> unchanged = contentOf(genWithCoeffs(singleChannel("SO2", 1.023f, 0.4f, 1.023f, 0.4f)));
        List<Map<String, Object>> unchangedTail = tailRows(unchanged, 4);
        assertEquals("1.02（未修改）", unchangedTail.get(2).get("tValue"), "校准后斜率与前值同值→标注未修改");
        assertEquals("0.4（未修改）", unchangedTail.get(3).get("tValue"), "校准后截距与前值同值→标注未修改");
        assertEquals("1.02", unchangedTail.get(0).get("tValue"), "校准前斜率行不加标注");
        assertEquals("0.4", unchangedTail.get(1).get("tValue"), "校准前截距行不加标注");

        Map<String, Object> changed = contentOf(genWithCoeffs(singleChannel("SO2", 1.023f, 0.4f, 1.5f, 0.3f)));
        List<Map<String, Object>> changedTail = tailRows(changed, 4);
        assertEquals("1.5", changedTail.get(2).get("tValue"), "校准后斜率与前值不同→裸值");
        assertEquals("0.3", changedTail.get(3).get("tValue"), "校准后截距与前值不同→裸值");
    }

    @Test
    void keyParameters_coeffRows_checkOnlyDerivesAfterFromBefore() {
        // 只检查任务（码 8/9）契约不下发自动校准，校准后系数快照 null 是「未发生校准」而非「没有值」：
        // 展示推导 after := before（装配面同一规则面，5.2.0 已发布行为）→ 与前值同值落「（未修改）」；
        // 检查及校准任务（码 0/1）null 维持占位横杠不推导。跨度侧只检查落码 9（跨度族），码 8 属零点族——
        // 族归属决定报告行位，推导规则与族无关。
        QcmRecord zero = zeroUnchecked(0.2);
        zero.setDeviceCoeffs(singleChannel("SO2", 1.023f, 0.4f, null, null));
        QcmRecord span = createSpanCheckRecord("1");
        span.setQualityControlType("9");
        span.setExecutionLog(spanCheckLog(400.4, 400.0, 0.1));
        span.setDriftFormula(ZeroRecordPairingService.DRIFT_FORMULA_SPAN_ONLY);
        span.setDeviceCoeffs(singleChannel("SO2", 1.023f, 0.4f, null, null));
        List<Map<String, Object>> tail = tailRows(contentOf(gen(zero, span)), 8);
        assertEquals("-", tail.get(2).get("tValue"), "检查及校准记录（码 0）校准后 null 维持占位横杠");
        assertEquals("1.02（未修改）", tail.get(6).get("tValue"), "只检查记录（码 9）校准后斜率推导为前值并标注未修改");
        assertEquals("0.4（未修改）", tail.get(7).get("tValue"), "只检查记录（码 9）校准后截距推导为前值并标注未修改");
    }

    // ==================== 辅助方法 ====================

    /**
     * 创建零点检查记录
     * @param parameterCode 参数 code（"1"=SO2, "2"=NO2, "3"=O3, "4"=CO）
     */
    private QcmRecord createZeroCheckRecord(String parameterCode) {
        QcmRecord record = new QcmRecord();
        record.setId(1L);
        record.setQualityControlType("0");  // ZERO_CHECK code
        record.setParameter(parameterCode);  // 使用参数 code 而不是 name
        
        Calendar cal = Calendar.getInstance();
        cal.set(2025, Calendar.JANUARY, 10, 8, 0, 0);
        record.setStartTime(cal.toInstant());
        
        cal.set(2025, Calendar.JANUARY, 10, 8, 30, 0);
        record.setEndTime(cal.toInstant());
        
        record.setExecutionStatus(2); // 成功状态
        
        // 零点检查执行日志
        String executionLog = "{"
                + "\"resultValue\":1.5,"  // 漂移结果
                + "\"checkCalibLimit\":2500.0,"
                + "\"stdValue\":0.0,"  // 标准值
                + "\"deviceValue\":-7.5,"  // 设备显示值
                + "\"checkPassLimit\":1000.0"
                + "}";
        
        record.setExecutionLog(executionLog);
        record.setIsPass(true);   // 判定结论同源读面=冻结列（D47 三源一致锁），log JSON 同键仅留痕
        record.setResultEvaluation("零点检查合格");
        record.setCreatedBy("admin");
        record.setUpdatedBy("admin");
        record.setCreateTime(record.getStartTime());
        
        return record;
    }

    /**
     * 创建跨度检查记录
     * @param parameterCode 参数 code（"1"=SO2, "2"=NO2, "3"=O3, "4"=CO）
     */
    private QcmRecord createSpanCheckRecord(String parameterCode) {
        QcmRecord record = new QcmRecord();
        record.setId(2L);
        record.setQualityControlType("1");  // SPAN_CHECK code
        record.setParameter(parameterCode);  // 使用参数 code 而不是 name
        
        Calendar cal = Calendar.getInstance();
        cal.set(2025, Calendar.JANUARY, 10, 9, 0, 0);
        record.setStartTime(cal.toInstant());
        
        cal.set(2025, Calendar.JANUARY, 10, 9, 30, 0);
        record.setEndTime(cal.toInstant());
        
        record.setExecutionStatus(2); // 成功状态
        
        // 跨度检查执行日志
        String executionLog = "{"
                + "\"resultValue\":1.1,"  // 漂移结果
                + "\"checkCalibLimit\":10.0,"
                + "\"stdValue\":40000.0,"  // 标准值（满量程80%）
                + "\"deviceValue\":39556.0,"  // 设备显示值
                + "\"checkPassLimit\":5.0"
                + "}";
        
        record.setExecutionLog(executionLog);
        record.setIsPass(true);   // 判定结论同源读面=冻结列（D47 三源一致锁），log JSON 同键仅留痕
        record.setResultEvaluation("跨度检查合格");
        record.setCreatedBy("admin");
        record.setUpdatedBy("admin");
        record.setCreateTime(record.getStartTime());
        
        return record;
    }

    /**
     * 创建只检查零点记录（码 8）：与 {@link #createZeroCheckRecord} 同体、仅类型码不同；
     * 其执行日志本无 qcPhaseTimelines（未做自动校准），报告「标定值」列因此留空。
     */
    private QcmRecord createCheckOnlyZeroRecord(String parameterCode) {
        QcmRecord record = createZeroCheckRecord(parameterCode);
        record.setQualityControlType("8");  // ZERO_CHECK_ONLY code
        return record;
    }

    /**
     * 创建已校准跨度记录：在既有跨度夹具的执行日志上补已完成的 calibration 相位
     * （phaseCode=calibration 且 endTimeMillis>0）与标定值 verificationValue，
     * 表示「检查及校准」记录实际执行过自动校准，报告「标定值」列应有值。
     */
    private QcmRecord createCalibratedSpanRecord(String parameterCode) {
        QcmRecord record = createSpanCheckRecord(parameterCode);
        record.setExecutionLog("{"
                + "\"resultValue\":1.1,"  // 漂移结果
                + "\"checkCalibLimit\":10.0,"
                + "\"stdValue\":40000.0,"  // 标准值（满量程80%）
                + "\"deviceValue\":39556.0,"  // 设备显示值
                + "\"checkPassLimit\":5.0,"
                + "\"verificationValue\":39556.0,"  // 校准后标定值
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736810400000}]"
                + "}");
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
     * 创建模拟的校准系统设备
     */
    private DeviceBase createMockCalibDevice() {
        DeviceBase device = mock(DeviceBase.class);
        lenient().when(device.getId()).thenReturn("sms-calib");
        lenient().when(device.getName()).thenReturn("校准系统");
        lenient().when(device.getSn()).thenReturn("SN-CALIB-001");
        
        // 设置属性
        Map<String, AttributeBase<?>> attrs = new HashMap<>();
        
        // 添加各种标气浓度属性
        AttributeBase<?> so2Concentration = mock(AttributeBase.class);
        lenient().when(so2Concentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put("so2_std_gas_concentration", so2Concentration);
        
        AttributeBase<?> noConcentration = mock(AttributeBase.class);
        lenient().when(noConcentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put("no_std_gas_concentration", noConcentration);
        
        AttributeBase<?> o3Concentration = mock(AttributeBase.class);
        lenient().when(o3Concentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put("o3_gas_concentration", o3Concentration);
        
        AttributeBase<?> coConcentration = mock(AttributeBase.class);
        lenient().when(coConcentration.getDisplayValue()).thenReturn("40.0ppm");
        attrs.put("co_std_gas_concentration", coConcentration);
        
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
        
        // 校准系统设备
        DeviceBase calibDevice = createMockCalibDevice();
        lenient().when(mockDeviceRegistry.getDeviceByID("sms-calib")).thenReturn(calibDevice);
    }

    // ==================== 跨度漂移配对呈现用例助手 ====================

    /** 直构零跨报告（绕过择优：顺序规则行为归 ZeroSpanDayPairSelectorTest，本类只钉呈现）。 */
    private GenZeroAndSpanReport gen(QcmRecord zero, QcmRecord span) {
        List<QcmRecord> records = new ArrayList<>();
        if (zero != null) {
            records.add(zero);
        }
        records.add(span);
        return new GenZeroAndSpanReport(mockEcatCore, LocalDate.of(2025, 1, 10), records);
    }

    private GenZeroAndSpanReport gen(QcmRecord span) {
        return gen(null, span);
    }

    /** 报告 JSON 内容：构造器已把内容 Map 挂到 reportData，直接取。 */
    private Map<String, Object> contentOf(GenZeroAndSpanReport gen) {
        return gen.getReport().getReportData();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> calibrationPoints(Map<String, Object> content) {
        return (List<Map<String, Object>>) content.get("calibration_points");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> instrumentInfoOf(Map<String, Object> content) {
        return (Map<String, Object>) content.get("instrument_info");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> keyParametersOf(Map<String, Object> content) {
        return (List<Map<String, Object>>) content.get("key_parameters");
    }

    /** 关键参数表末 count 行。 */
    private List<Map<String, Object>> tailRows(Map<String, Object> content, int count) {
        List<Map<String, Object>> rows = keyParametersOf(content);
        return rows.subList(rows.size() - count, rows.size());
    }

    /** 是否已有设备系数行（行名以「校准前斜率」结尾即系数行；存量关键参数无此名）。 */
    private boolean hasCoeffRows(Map<String, Object> content) {
        for (Map<String, Object> row : keyParametersOf(content)) {
            Object name = row.get("tName");
            if (name != null && String.valueOf(name).endsWith("校准前斜率")) {
                return true;
            }
        }
        return false;
    }

    /** 零点夹具：deviceValue 可指定、检查通过、未做自动校准（无 calibration 相位）→ 漂移来源=检查读数。 */
    private QcmRecord zeroUnchecked(double deviceValue) {
        QcmRecord record = createZeroCheckRecord("1");
        record.setExecutionLog("{"
                + "\"resultValue\":" + deviceValue + ","
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":" + deviceValue + ","
                + "\"isPass\":true"
                + "}");
        record.setIsPass(true);
        return record;
    }

    /** 已做自动校准的零点夹具：「已减」说明按复测值溯源；pass=false 时说明须追加不合格行。 */
    private QcmRecord zeroCalibrated(double deviceValue, double verificationValue, boolean pass) {
        QcmRecord record = zeroUnchecked(deviceValue);
        record.setExecutionLog("{"
                + "\"resultValue\":" + deviceValue + ","
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":" + deviceValue + ","
                + "\"verificationValue\":" + verificationValue + ","
                + "\"isPass\":" + pass + ","
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736470800000}]"
                + "}");
        record.setIsPass(pass);
        return record;
    }

    /** 系统配对跨度夹具：漂移公式 SPAN_MINUS_ZERO、配对零点指零点夹具 id 1。 */
    private QcmRecord spanPaired(double deviceValue, double std, double resultValue, float zeroResponsePpb) {
        QcmRecord record = createSpanCheckRecord("1");
        record.setExecutionLog(spanCheckLog(deviceValue, std, resultValue));
        record.setDriftFormula(ZeroRecordPairingService.DRIFT_FORMULA_SPAN_MINUS_ZERO);
        record.setZeroRecordId(1L);
        record.setZeroResponseSource(ZeroRecordPairingService.SOURCE_PAIRED);
        record.setZeroResponsePpb(BigDecimal.valueOf(zeroResponsePpb));
        return record;
    }

    /** 人工录入跨度夹具：来源 MANUAL、录入值入 zeroResponsePpb、无配对零点 id。 */
    private QcmRecord spanManual(double enteredPpb, double resultValue) {
        QcmRecord record = createSpanCheckRecord("1");
        record.setExecutionLog(spanCheckLog(398.375, 400.0, resultValue));
        record.setDriftFormula(ZeroRecordPairingService.DRIFT_FORMULA_SPAN_MINUS_ZERO);
        record.setZeroResponseSource(ZeroRecordPairingService.SOURCE_MANUAL);
        record.setZeroResponsePpb(BigDecimal.valueOf(enteredPpb));
        return record;
    }

    /** 只做跨度夹具：漂移公式 SPAN_ONLY（执行时未配到零点），无配对字段。 */
    private QcmRecord spanOnly(double std, double deviceValue) {
        QcmRecord record = createSpanCheckRecord("1");
        record.setExecutionLog(spanCheckLog(deviceValue, std, (deviceValue - std) / std * 100));
        record.setDriftFormula(ZeroRecordPairingService.DRIFT_FORMULA_SPAN_ONLY);
        return record;
    }

    /** 配对零点已删的跨度夹具：zero_record_id 指向不在报告记录集里的 id 99。 */
    private QcmRecord spanWithDeletedPair() {
        QcmRecord record = createSpanCheckRecord("1");
        record.setExecutionLog(spanCheckLog(398.65, 400.0, -0.425));
        record.setDriftFormula(ZeroRecordPairingService.DRIFT_FORMULA_SPAN_MINUS_ZERO);
        record.setZeroRecordId(99L);
        record.setZeroResponseSource(ZeroRecordPairingService.SOURCE_PAIRED);
        record.setZeroResponsePpb(new BigDecimal("0.35"));
        return record;
    }

    /** 存量记录：无漂移公式、无配对与系数字段（升级过渡期前的历史行）。 */
    private QcmRecord legacyZero() {
        return createZeroCheckRecord("1");
    }

    private QcmRecord legacySpan() {
        return createSpanCheckRecord("1");
    }

    // ==================== 取值分钟键与超时说明用例助手 ====================
    // 新格式执行日志（params 留痕 + result 判定键），与 toExecutionLogJson 落库形态一致。

    /** 带取值分钟的未校准零点：读数与分钟成对（完成时冻结），无复测键。 */
    private QcmRecord zeroAt(String deviceValue, String minute) {
        QcmRecord record = createZeroCheckRecord("1");
        record.setExecutionLog("{"
                + "\"result\":{"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":" + deviceValue + ","
                + "\"resultValue\":" + deviceValue + ","
                + "\"isPass\":true,"
                + "\"deviceValueMinute\":\"" + minute + "\""
                + "}}");
        return record;
    }

    /** 带取值分钟与复测分钟的已校准跨度（calibration 相位已完成）：漂移源值自洽可复算。 */
    private QcmRecord spanCalibratedAt(String deviceValue, String minute, String verificationValue,
                                       String verificationMinute) {
        double dv = Double.parseDouble(deviceValue);
        double std = 400.0;
        QcmRecord record = createSpanCheckRecord("1");
        record.setExecutionLog("{"
                + "\"result\":{"
                + "\"stdValue\":" + std + ","
                + "\"deviceValue\":" + deviceValue + ","
                + "\"resultValue\":" + ((dv - std) / std * 100) + ","
                + "\"verificationValue\":" + verificationValue + ","
                + "\"isPass\":true,"
                + "\"deviceValueMinute\":\"" + minute + "\","
                + "\"verificationMinute\":\"" + verificationMinute + "\""
                + "},"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736474400000}]"
                + "}");
        return record;
    }

    /** 超时取值的零点：配置等待 t 落 params 留痕，轨迹实际耗时 elapsed 单独落（两者语义不同）。 */
    private QcmRecord zeroTimedOut(String deviceValue, String minute, int waitSeconds, long elapsedSeconds) {
        QcmRecord record = createZeroCheckRecord("1");
        // 等待秒数覆盖的列源=受理定格快照 durationOverrides（与执行留痕同值）
        record.setRecordSnapshot("{\"durationOverrides\":{\"stableMaxWaitSeconds\":" + waitSeconds + "}}");
        record.setExecutionLog("{"
                + "\"result\":{"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":" + deviceValue + ","
                + "\"resultValue\":" + deviceValue + ","
                + "\"isPass\":true,"
                + "\"deviceValueMinute\":\"" + minute + "\","
                + "\"deviceStability\":{\"outcome\":\"TIMEOUT\",\"elapsedSeconds\":" + elapsedSeconds
                + ",\"bucketsSeen\":256,\"evaluations\":[]}"
                + "}}");
        return record;
    }

    /** 复测段超时的零点：已做自动校准（calibration 相位完成），主段 STABLE、复测轨迹 TIMEOUT（elapsed 302），
     *  复测等待覆盖值 250 单落受理定格快照（≠默认 300），复测取值分钟 00:26Z。 */
    private QcmRecord zeroVerificationTimedOut() {
        QcmRecord record = createZeroCheckRecord("1");
        // 等待秒数覆盖的列源=受理定格快照 durationOverrides（与执行留痕同值）
        record.setRecordSnapshot("{\"durationOverrides\":{\"verificationMaxWaitSeconds\":250}}");
        record.setExecutionLog("{"
                + "\"result\":{"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":0.35,"
                + "\"resultValue\":0.35,"
                + "\"verificationValue\":0.12,"
                + "\"isPass\":true,"
                + "\"deviceValueMinute\":\"2026-12-07T00:20:00Z\","
                + "\"deviceStability\":{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]},"
                + "\"verificationStability\":{\"outcome\":\"TIMEOUT\",\"elapsedSeconds\":302,\"bucketsSeen\":16,\"evaluations\":[]},"
                + "\"verificationMinute\":\"2026-12-07T00:26:00Z\""
                + "},"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736470800000}]"
                + "}");
        return record;
    }

    /** 稳定取值的零点：STABLE 轨迹 + 取值分钟（不应产生超时说明行）。 */
    private QcmRecord zeroStable() {
        QcmRecord record = createZeroCheckRecord("1");
        record.setExecutionLog("{"
                + "\"result\":{"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":0.35,"
                + "\"resultValue\":0.35,"
                + "\"isPass\":true,"
                + "\"deviceValueMinute\":\"2026-12-07T00:05:00Z\","
                + "\"deviceStability\":{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]}"
                + "}}");
        return record;
    }

    /** 稳定取值的跨度：STABLE 轨迹 + 取值分钟（不应产生超时说明行）。 */
    private QcmRecord spanStable() {
        QcmRecord record = createSpanCheckRecord("1");
        record.setExecutionLog("{"
                + "\"result\":{"
                + "\"stdValue\":400.0,"
                + "\"deviceValue\":400.4,"
                + "\"resultValue\":0.1,"
                + "\"isPass\":true,"
                + "\"deviceValueMinute\":\"2026-12-07T00:26:00Z\","
                + "\"deviceStability\":{\"outcome\":\"STABLE\",\"elapsedSeconds\":132,\"bucketsSeen\":26,\"evaluations\":[]}"
                + "}}");
        return record;
    }

    /** 跨度执行日志（源值自洽，供期望值独立复算）。 */
    private String spanCheckLog(double deviceValue, double std, double resultValue) {
        return "{"
                + "\"resultValue\":" + resultValue + ","
                + "\"stdValue\":" + std + ","
                + "\"deviceValue\":" + deviceValue + ","
                + "\"isPass\":true"
                + "}";
    }

    /** 只带设备系数快照的跨度报告（单跨度；零点行形态不属本组断言）。 */
    private GenZeroAndSpanReport genWithCoeffs(String coeffsJson) {
        QcmRecord span = createSpanCheckRecord("1");
        span.setExecutionLog(spanCheckLog(400.4, 400.0, 0.1));
        span.setDriftFormula(ZeroRecordPairingService.DRIFT_FORMULA_SPAN_ONLY);
        span.setDeviceCoeffs(coeffsJson);
        return gen(span);
    }

    /** 单通道设备系数 JSON（键序与落库写入一致；校准后未发生即 null）。 */
    private String singleChannel(String channel, float slopeBefore, float interceptBefore,
                                 Float slopeAfter, Float interceptAfter) {
        return coeffJson(coeffChannel(channel, slopeBefore, interceptBefore, slopeAfter, interceptAfter));
    }

    /** NOx 双通道设备系数 JSON。 */
    private String noxChannels(String channelA, float sbA, float ibA, Float saA, Float iaA,
                               String channelB, float sbB, float ibB, Float saB, Float iaB) {
        return coeffJson(coeffChannel(channelA, sbA, ibA, saA, iaA),
                coeffChannel(channelB, sbB, ibB, saB, iaB));
    }

    private Map<String, Object> coeffChannel(String channel, Float slopeBefore, Float interceptBefore,
                                             Float slopeAfter, Float interceptAfter) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("channel", channel);
        row.put("slopeBefore", slopeBefore);
        row.put("interceptBefore", interceptBefore);
        row.put("slopeAfter", slopeAfter);
        row.put("interceptAfter", interceptAfter);
        row.put("reason", null);
        return row;
    }

    private String coeffJson(Map<String, Object>... channels) {
        return JsonUtils.toJsonString(Arrays.asList(channels));
    }
}

