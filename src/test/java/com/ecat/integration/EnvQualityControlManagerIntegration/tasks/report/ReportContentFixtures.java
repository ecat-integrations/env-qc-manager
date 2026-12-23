package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.Device.DeviceRegistry;
import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.core.State.AttributeBase;
import com.ecat.integration.EcatCoreRuoyiIntegration.EcatCoreRuoyiIntegration;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmRecordService;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 机检夹具工厂（{@link ReportContentMachineValueConformanceTest} 专用）：每类报告走真实生成器
 * 构造「所有数值键都非空」的 report_content，mock 装置沿各 {@code Gen*ReportTest} 既有记录/日志/设备夹具。
 * 机检断言只锁「展示串 ⇔ 机器值」逐键一致这一契约（位数随 composer 统一配置源按气种/指标取），
 * 不复述各 Gen 测试已有的具体数值断言。
 *
 * @author coffee
 */
final class ReportContentFixtures {

    /** 报告业务日（与各记录时刻同日，供零跨报告归日）。 */
    private static final LocalDate BUSINESS_DAY = LocalDate.of(2025, 1, 10);

    private static final Instant ZERO_START = Instant.parse("2025-01-10T00:00:00Z");
    private static final Instant ZERO_END = Instant.parse("2025-01-10T00:30:00Z");
    private static final Instant SPAN_START = Instant.parse("2025-01-10T01:00:00Z");
    private static final Instant SPAN_END = Instant.parse("2025-01-10T01:30:00Z");

    private ReportContentFixtures() {
    }

    /** 零跨「全数值键非空」：零点+跨度各一条（含已完成校准相位与复测值），标气档案 400 ppb 定格在跨度行。 */
    static Map<String, Object> zeroSpanAllFilled() {
        QcmRecord zero = zeroSpanRecord("0", "1");
        zero.setExecutionLog("{"
                + "\"resultValue\":1.5,"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":-7.5,"
                + "\"verificationValue\":12.5,"
                + "\"isPass\":true,"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736470800000}]"
                + "}");
        QcmRecord span = zeroSpanRecord("1", "1");
        span.setExecutionLog("{"
                + "\"resultValue\":1.1,"
                + "\"stdValue\":400.0,"
                + "\"deviceValue\":398.7654,"
                + "\"verificationValue\":398.0,"
                + "\"isPass\":true,"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736474400000}]"
                + "}");
        span.setGasConcentration(new BigDecimal("400"));
        span.setGasConcentrationUnit("ppb");
        return new GenZeroAndSpanReport(mockCore(), BUSINESS_DAY, Arrays.asList(zero, span)).constructReportContent();
    }

    /** 档案单位角落夹具：同零跨全 filled，但标气档案单位为非 ppb/ppm 的 µL/L（值不换算）。 */
    static Map<String, Object> zeroSpanArchiveUnitMicroLitrePerLitre() {
        QcmRecord zero = zeroSpanRecord("0", "1");
        zero.setExecutionLog("{"
                + "\"resultValue\":1.5,"
                + "\"stdValue\":0.0,"
                + "\"deviceValue\":-7.5,"
                + "\"verificationValue\":12.5,"
                + "\"isPass\":true,"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736470800000}]"
                + "}");
        QcmRecord span = zeroSpanRecord("1", "1");
        span.setExecutionLog("{"
                + "\"resultValue\":1.1,"
                + "\"stdValue\":400.0,"
                + "\"deviceValue\":398.7654,"
                + "\"verificationValue\":398.0,"
                + "\"isPass\":true,"
                + "\"qcPhaseTimelines\":[{\"phaseCode\":\"calibration\",\"endTimeMillis\":1736474400000}]"
                + "}");
        span.setGasConcentration(new BigDecimal("400.556"));
        span.setGasConcentrationUnit("µL/L");
        return new GenZeroAndSpanReport(mockCore(), BUSINESS_DAY, Arrays.asList(zero, span)).constructReportContent();
    }

    /** 多点「全 filled」：SO2 五点曲线 + 档案 400 ppb。 */
    static Map<String, Object> multiAllFilled() {
        QcmRecord record = singleRecord("2", "1");
        record.setExecutionLog("{"
                + "\"correlation\":0.99925,"
                + "\"intercept\":-1.2345,"
                + "\"slope\":0.99945,"
                + "\"deviceValues\":[80.4567,160.9,239.4,321.1,399.8],"
                + "\"stdValues\":[80.1234,160.2,240.0,320.0,400.0004],"
                + "\"isPass\":true"
                + "}");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");
        return new GenMultiCheckReport(mockCore(), record).constructReportContent();
    }

    /** 多点只测两点的补位形态：展示列表补空到 dataCols=6，机器值空位为 null（契约空占位形态）。 */
    static Map<String, Object> multiTwoPoints() {
        QcmRecord record = singleRecord("2", "1");
        record.setExecutionLog("{"
                + "\"correlation\":0.99925,"
                + "\"intercept\":-1.2345,"
                + "\"slope\":0.99945,"
                + "\"deviceValues\":[80.4567,160.9],"
                + "\"stdValues\":[80.1234,160.2],"
                + "\"isPass\":true"
                + "}");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");
        return new GenMultiCheckReport(mockCore(), record).constructReportContent();
    }

    /** 精密度「全 filled」：设备标气 400 ppb 六轮读数 + 相对标准偏差；档案对同步定格（轨迹给轮数对齐面）。 */
    static Map<String, Object> precisionAllFilled() {
        QcmRecord record = singleRecord("3", "1");
        String stable = "{\"outcome\":\"STABLE\",\"elapsedSeconds\":130,\"bucketsSeen\":26,\"evaluations\":[]}";
        record.setExecutionLog("{"
                + "\"precision\":0.12345,"
                + "\"deviceStdGas\":400.0,"
                + "\"deviceValues\":[400.4,399.6,400.2,399.8,400.1,399.9],"
                + "\"isPass\":true,"
                + "\"stabilities\":[" + stable + "," + stable + "," + stable + ","
                + stable + "," + stable + "," + stable + "]"
                + "}");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");
        return new GenPrecisionReport(mockCore(), record).constructReportContent();
    }

    /** 精密度无读数：响应列表整表空 → _num/_unit 皆 []；标格与指标标量落空占位。 */
    static Map<String, Object> precisionNoResponses() {
        QcmRecord record = singleRecord("3", "1");
        record.setExecutionLog("{\"isPass\":true}");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");
        return new GenPrecisionReport(mockCore(), record).constructReportContent();
    }

    /** 准确度「全 filled」：三点 + 平均相对误差 + 曲线清单；档案 400 ppb。 */
    static Map<String, Object> accuracyAllFilled() {
        QcmRecord record = singleRecord("4", "1");
        record.setExecutionLog("{"
                + "\"correlation\":0.999256,"
                + "\"intercept\":-1.2345,"
                + "\"slope\":0.99945,"
                + "\"relativeError\":-2.34554,"
                + "\"deviceValues\":[49.5,148.2,297.8],"
                + "\"stdValues\":[50.0,150.0,300.0],"
                + "\"isPass\":true"
                + "}");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");
        return new GenAccuracyReport(mockCore(), record).constructReportContent();
    }

    /** 转换效率「全 filled」：NO 路径四列表四均值 + 效率；NO₂ 路径按 composer 事实恒空；档案 400 ppb。 */
    static Map<String, Object> conversionAllFilled() {
        QcmRecord record = singleRecord("5", "2");
        record.setExecutionLog("{"
                + "\"origNoDatas\":[100.1234,100.2,100.3],"
                + "\"origNoxDatas\":[101.5,101.8,101.2],"
                + "\"remNoDatas\":[200.5,200.8,200.2],"
                + "\"remNoxDatas\":[201.1,201.4,201.7],"
                + "\"origNoAvg\":100.2,"
                + "\"origNoxAvg\":101.5,"
                + "\"remNoAvg\":200.5,"
                + "\"remNoxAvg\":201.4,"
                + "\"efficiency\":99.35,"
                + "\"isPass\":true"
                + "}");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");
        return new GenConversionReport(mockCore(), record).constructReportContent();
    }

    /** 人工核查「全 filled」：CO 记录（设定 40 ppm、核查读数 40000 ppb），跨度漂移无源恒空占位。 */
    static Map<String, Object> auditSpanAllFilled() {
        QcmRecord record = singleRecord("6", "4");
        record.setCreateTime(SPAN_START);
        record.setStartTime(SPAN_START);
        record.setEndTime(SPAN_END);
        record.setExecutionLog("{"
                + "\"params\":{\"gas\":\"CO\",\"genGasConc\":40.0},"
                + "\"result\":[{\"checkData\":40000.0,\"checkTime\":\"2025-01-10 09:30:00\"}],"
                + "\"statusMap\":{\"isPass\":true}"
                + "}");
        record.setGasConcentration(new BigDecimal("40"));
        record.setGasConcentrationUnit("ppm");
        return new GenAuditSpanReport(mockCore(), Collections.singletonList(record)).constructReportContent();
    }

    /** 量值传递报告：只输出三个标题类键，无数值键（负向防空跑的零命中对照）。 */
    static Map<String, Object> transferAndTrace() {
        QcmRecord record = singleRecord("7", "3");
        record.setGasConcentration(new BigDecimal("400"));
        record.setGasConcentrationUnit("ppb");
        return new GenTransferAndTraceReport(mockCore(), record).constructReportContent();
    }

    /** 单条记录基础装置：类型码/参数码/时间/成功态/建人均落定，日志与档案由用例自定。 */
    private static QcmRecord singleRecord(String qualityControlType, String parameterCode) {
        QcmRecord record = new QcmRecord();
        record.setId(1L);
        record.setQualityControlType(qualityControlType);
        record.setParameter(parameterCode);
        record.setStartTime(SPAN_START);
        record.setEndTime(SPAN_END);
        record.setExecutionStatus(2);
        record.setResultEvaluation("合格");
        record.setCreatedBy("admin");
        record.setUpdatedBy("admin");
        record.setCreateTime(SPAN_START);
        return record;
    }

    /** 零跨记录基础装置：零点/跨度按族取类型码（"0"/"1"）。 */
    private static QcmRecord zeroSpanRecord(String qualityControlType, String parameterCode) {
        QcmRecord record = singleRecord(qualityControlType, parameterCode);
        if ("0".equals(qualityControlType)) {
            record.setStartTime(ZERO_START);
            record.setEndTime(ZERO_END);
        } else {
            record.setStartTime(SPAN_START);
            record.setEndTime(SPAN_END);
        }
        return record;
    }

    /**
     * 真实生成器所需的 core mock 链（沿 Gen*ReportTest 既有装置）：
     * EcatCore → IntegrationRegistry → ruoyi 集成 → 记录服务；设备注册表按逻辑入口 id 供设备。
     */
    private static EcatCore mockCore() {
        EcatCore core = mock(EcatCore.class);
        IntegrationRegistry registry = mock(IntegrationRegistry.class);
        EcatCoreRuoyiIntegration mry = mock(EcatCoreRuoyiIntegration.class);
        IQcmRecordService recordService = mock(IQcmRecordService.class);
        lenient().when(core.getIntegrationRegistry()).thenReturn(registry);
        lenient().when(registry.getIntegration("integration-ecat-core-ruoyi")).thenReturn(mry);
        lenient().when(mry.getSpringBean(IQcmRecordService.class)).thenReturn(recordService);
        DeviceRegistry deviceRegistry = mock(DeviceRegistry.class);
        lenient().when(core.getDeviceRegistry()).thenReturn(deviceRegistry);
        DeviceBase so2Device = device("esa-so2", "SO2分析仪", "SN-SO2-001");
        DeviceBase no2Device = device("esa-no2", "NO2分析仪", "SN-NO2-001");
        DeviceBase o3Device = device("esa-o3", "O3分析仪", "SN-O3-001");
        DeviceBase coDevice = device("esa-co", "CO分析仪", "SN-CO-001");
        lenient().when(deviceRegistry.getDeviceByID("esa-so2")).thenReturn(so2Device);
        lenient().when(deviceRegistry.getDeviceByID("esa-no2")).thenReturn(no2Device);
        lenient().when(deviceRegistry.getDeviceByID("esa-o3")).thenReturn(o3Device);
        lenient().when(deviceRegistry.getDeviceByID("esa-co")).thenReturn(coDevice);
        return core;
    }

    /** 分析仪设备 mock：名称/编号供报告头部；标气浓度属性供标准气溯源扫描兜底（夹具已定格档案对，一般不触达）。 */
    private static DeviceBase device(String id, String name, String sn) {
        DeviceBase device = mock(DeviceBase.class);
        lenient().when(device.getId()).thenReturn(id);
        lenient().when(device.getName()).thenReturn(name);
        lenient().when(device.getSn()).thenReturn(sn);
        Map<String, AttributeBase<?>> attrs = new HashMap<>();
        AttributeBase<?> gasConcentration = mock(AttributeBase.class);
        lenient().when(gasConcentration.getDisplayValue()).thenReturn("400.0ppb");
        attrs.put("stdGasConcentration", gasConcentration);
        lenient().when(device.getAttrs()).thenReturn(attrs);
        return device;
    }
}
