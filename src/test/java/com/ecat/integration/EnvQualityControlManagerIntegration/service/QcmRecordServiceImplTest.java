package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.core.EcatCore;
import com.ecat.core.Integration.IntegrationRegistry;
import com.ecat.core.Utils.DateTimeUtils;
import com.ecat.integration.EnvAirDeviceManagerIntegration.EnvAirDeviceManagerIntegration;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.AdmParamKind;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.AirDeviceDataSdk;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.SdkParamMeta;
import com.ecat.integration.EnvAirDeviceManagerIntegration.api.SdkSampleRow;
import com.ecat.integration.EnvQualityControlManagerIntegration.controller.QcmRecordController;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.impl.QcmRecordServiceImpl;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QcLiveProcessPayload;
import com.ruoyi.common.core.domain.AjaxResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 记录详情读出修约用例（设计 2 §3.8「修约只在后端，前端只展示」）：详情弹窗数据源
 * （记录列表行 + 单条详情）的 execution_log 下发前对浓度类与计算类指标（斜率/截距/标准差/相对误差）
 * 统一 3 位修约、相关系数保 4 位；
 * 落库值不改（判定凭证不动）。关键契约面：对外 SDK 走 {@code selectQcmRecordById} 原值——
 * 单条详情读出必须另走 {@code selectQcmRecordDetailById}，SDK 与报告生成链不受读出塑形污染。
 * 同一原始值在详情返回、报告机器值、面板 value 三处修约结果逐字相等。
 *
 * @author coffee
 */
class QcmRecordServiceImplTest {

    private static final String ADM_COORDINATE = "com.ecat:integration-env-air-device-manager";

    /** 分钟读出改写断言钉站点时区（平台时区可全局可变，测试内钉死保证字面期望确定，走后还原）。 */
    @BeforeEach
    void pinStationZone() {
        DateTimeUtils.setZone(ZoneId.of("Asia/Shanghai"));
    }

    @AfterEach
    void restoreZone() {
        DateTimeUtils.setZone(ZoneId.systemDefault());
    }

    /** 原始判定日志（composer 落库形态）：deviceValue 0.34999999 是修约可见性样例；slope/intercept/standardDeviation/relativeError
     * 为弹窗计算指标样例（composer 裸 float 统计量，长尾直达界面）；correlation 保 4 位。 */
    private static final String RAW_EXECUTION_LOG = "{"
            + "\"result\":{"
            + "\"deviceValue\":0.34999999,"
            + "\"stdValue\":400.0,"
            + "\"resultValue\":0.34999999,"
            + "\"checkPassLimit\":1000.0,"
            + "\"correlation\":0.999256,"
            + "\"slope\":0.94736842,"
            + "\"intercept\":2.3456789,"
            + "\"standardDeviation\":1.2345678,"
            + "\"relativeError\":-50.717754,"
            + "\"deviceValues\":[80.4567,160.9],"
            + "\"isPass\":true"
            + "},"
            + "\"statusMap\":{\"isPass\":true}"
            + "}";

    @Test
    @SuppressWarnings("unchecked")
    void detailReadout_roundsConcentrationMetrics_sameAsReportAndPanel() {
        QcmRecordServiceImpl service = serviceWithRecords(Collections.singletonList(
                recordWithLog(RAW_EXECUTION_LOG)));

        List<QcmRecord> rows = service.selectQcmRecordList(new QcmRecord());
        assertEquals(1, rows.size());
        double detailValue = numberAt(rows.get(0), "result", "deviceValue");
        double expected = ReportFormatSupport.roundForDisplay(0.34999999d);
        assertEquals(expected, detailValue, 0d, "详情读出按 DISPLAY_DECIMALS 修约");
        // 三处同源：报告机器值（报告 _num 的修约源）与面板 value 与详情返回逐字相等
        assertEquals(expected, com.ecat.integration.EnvCalibrationComposerIntegration.QcQuantity
                .of(com.ecat.integration.EnvQualityControlManagerIntegration.util.QcmGasResolver.fromParameter("1"),
                        0.34999999f, com.ecat.core.State.Unit.AirVolumeUnit.PPB).getValue().doubleValue(), 0d,
                "报告 _num 同源（装配面量工厂同一修约）");
        assertEquals(expected, panelValueOf(0.34999999d), 0d, "面板 attrs.value 同一修约");

        Map<String, Object> result = (Map<String, Object>) parsed(rows.get(0)).get("result");
        assertEquals(0.9993, (Double) result.get("correlation"), 0d, "相关系数沿现状 4 位");
        // 弹窗计算指标读出修约：slope/intercept/standardDeviation/relativeError 是 composer 裸 float 统计量，
        // 前端已去除写死位数、只展示下发值，读出不修约则浮点长尾直达界面；原值仍在落库串与 SDK 路径（判定证据不动）。
        // 位数按统一配置源：斜率指标 2 位、浓度量纲键（standardDeviation 等）SO₂ 口径 2 位
        assertEquals(0.95, (Double) result.get("slope"), 0d,
                "斜率读出修约（指标 2 位）：0.94736842→0.95");
        assertEquals(2.346, (Double) result.get("intercept"), 0d,
                "截距（ppb 量纲键）读出修约");
        assertEquals(1.23, (Double) result.get("standardDeviation"), 0d,
                "标准偏差（ppb 量纲键）读出修约（SO₂ 口径 2 位）：1.2345678→1.23");
        assertEquals(-50.7, (Double) result.get("relativeError"), 0d,
                "相对误差（百分数键）读出修约");
        assertEquals(80.46, (Double) ((List<?>) result.get("deviceValues")).get(0), 0d, "读数列表逐位修约（SO₂ 2 位）：80.4567→80.46");
        assertEquals(Boolean.TRUE, result.get("isPass"), "布尔判定不动");
        assertEquals(Boolean.TRUE, ((Map<String, Object>) parsed(rows.get(0)).get("statusMap")).get("isPass"),
                "result 外的分支不动");
    }

    /** 落库值不改：SDK 原值路径与详情读出路径分离——SDK 走 selectQcmRecordById 拿到的是未塑形原串。 */
    @Test
    void detailReadout_keepsDbValueUntouched_andSdkPathRaw() {
        QcmRecord listRow = recordWithLog(RAW_EXECUTION_LOG);
        QcmRecord stored = recordWithLog(RAW_EXECUTION_LOG);
        QcmRecordServiceImpl service = serviceWithRecords(Arrays.asList(listRow), stored);

        QcmRecord rawViaSdk = service.selectQcmRecordById(7L);
        assertEquals(RAW_EXECUTION_LOG, rawViaSdk.getExecutionLog(), "SDK 契约面保持原值（判定证据不修约）");

        QcmRecord shaped = service.selectQcmRecordDetailById(7L);
        assertNotEquals(RAW_EXECUTION_LOG, shaped.getExecutionLog());
        assertEquals(0.35, numberAt(shaped, "result", "deviceValue"), 0d);
    }

    /** 详情接口（getInfo）下发的是已修约行——弹窗轮询与列表初渲两侧同口径。 */
    @Test
    @SuppressWarnings("unchecked")
    void getInfo_returnsShapedDetailRow() throws Exception {
        QcmRecordServiceImpl service = serviceWithRecords(Collections.singletonList(
                recordWithLog(RAW_EXECUTION_LOG)));
        QcmRecordController controller = new QcmRecordController();
        Field serviceField = QcmRecordController.class.getDeclaredField("qcmRecordService");
        serviceField.setAccessible(true);
        serviceField.set(controller, service);
        // measurement 信封装配走原值记录轻量路径：本测试只关心已修约记录行，mock 点表空表即可
        QcmRecordPointMapper pointMapper = mock(QcmRecordPointMapper.class);
        when(pointMapper.selectByRecordId(7L)).thenReturn(Collections.emptyList());
        Field pointField = QcmRecordController.class.getDeclaredField("pointMapper");
        pointField.setAccessible(true);
        pointField.set(controller, pointMapper);

        AjaxResult response = controller.getInfo(7L);
        QcmRecord row = (QcmRecord) response.get(AjaxResult.DATA_TAG);
        assertEquals(0.35, numberAt(row, "result", "deviceValue"), 0d, "详情接口返回已修约 execution_log");
    }

    /**
     * 详情弹窗渲染的浓度结果键全量修约：deviceStdGas（展示键，与兼容孪生键 devicesStdGas 同值同修约）、
     * 人工核查读数 checkData（result 逐行 map）、精密度结果值 precision——原始浮点按统一配置源位数
     * （浓度 SO₂ 口径 2 位）HALF_EVEN 下发，null 保持 null；两键同值双写（EnvQualityControlTask 落库形态）不落双份展示差异。
     */
    @Test
    @SuppressWarnings("unchecked")
    void detailReadout_roundsAllRenderedConcentrationKeys() {
        QcmRecordServiceImpl service = serviceWithRecords(Arrays.asList(
                recordWithLog("{"
                        + "\"deviceStdGas\":0.34999999,"
                        + "\"devicesStdGas\":0.34999999,"
                        + "\"precision\":12.34567,"
                        + "\"result\":[{\"checkData\":40000.12345,\"checkTime\":\"2025-01-10 09:30:00\"}]"
                        + "}"),
                recordWithLog("{\"deviceStdGas\":null,\"slope\":null,\"relativeError\":null}")));

        QcmRecord shaped = service.selectQcmRecordDetailById(7L);
        Map<String, Object> root = parsed(shaped);
        assertEquals(0.35, ((Number) root.get("deviceStdGas")).doubleValue(), 0d, "展示键 deviceStdGas 修约");
        assertEquals(0.35, ((Number) root.get("devicesStdGas")).doubleValue(), 0d, "兼容孪生键同值同修约");
        assertEquals(12.3, ((Number) root.get("precision")).doubleValue(), 0d, "精密度 RSD 百分比 1 位");
        assertEquals(40000.12, ((Number) ((List<Map<String, Object>>) root.get("result"))
                .get(0).get("checkData")).doubleValue(), 0d, "人工核查读数逐行修约（SO₂ 口径 2 位）：40000.12345→40000.12");

        assertNull(parsed(service.selectQcmRecordList(new QcmRecord()).get(1)).get("deviceStdGas"),
                "占位 null 保持 null");
        assertNull(parsed(service.selectQcmRecordList(new QcmRecord()).get(1)).get("slope"),
                "计算指标占位 null 保持 null（数值键）");
        assertNull(parsed(service.selectQcmRecordList(new QcmRecord()).get(1)).get("relativeError"),
                "计算指标占位 null 保持 null（百分数键）");
    }

    /**
     * 设备系数与所减零点漂移的详情读出修约（AC4-04 展示面）：四个数值字段非 null 按统一配置源位数
     * （斜率指标 2 位、截距 3 位）修约、校准后未发生的 null 如实保留、文本字段不动；zeroResponsePpb
     * 只在返回值上修约——存储与 SDK 契约面保持原值；畸形 device_coeffs 读出回退原串并带 recordId 告警——
     * 一条坏行不得让整个记录列表/导出 500（坏行可见、不拖垮整页；SDK 契约面维持硬抛）。
     */
    @Test
    @SuppressWarnings("unchecked")
    void detailReadout_roundsDeviceCoefficients_nullsKept_badJsonFallsBackToRaw() {
        String rawCoeffsJson = "[{\"channel\":\"SO2\",\"slopeBefore\":1.02345,\"interceptBefore\":0.123456,"
                + "\"slopeAfter\":null,\"interceptAfter\":null,\"reason\":\"跨度校准\"}]";
        QcmRecord good = recordWithLog("");
        good.setDeviceCoeffs(rawCoeffsJson);
        good.setZeroResponsePpb(new BigDecimal("0.35001"));
        QcmRecord stored = recordWithLog("");
        stored.setDeviceCoeffs(rawCoeffsJson);
        stored.setZeroResponsePpb(new BigDecimal("0.35001"));
        QcmRecordServiceImpl service = serviceWithRecords(Collections.singletonList(good), stored);

        // SDK 契约面先取（读出塑形按返回值写回会就地改动 byId 对象，沿既有用例「原值先取」形态）
        QcmRecord rawViaSdk = service.selectQcmRecordById(7L);
        Map<?, ?> rawCoeff = (Map<?, ?>) JsonUtils.parseList(rawViaSdk.getDeviceCoeffs(), Object.class).get(0);
        assertEquals(1.02345, ((Number) rawCoeff.get("slopeBefore")).doubleValue(), 0d, "SDK 契约面保持原值");
        assertEquals(0, new BigDecimal("0.35001").compareTo(rawViaSdk.getZeroResponsePpb()),
                "SDK 契约面零点漂移保持原值");

        QcmRecord shaped = service.selectQcmRecordDetailById(7L);
        Map<?, ?> coeff = (Map<?, ?>) JsonUtils.parseList(shaped.getDeviceCoeffs(), Object.class).get(0);
        assertEquals(1.02, ((Number) coeff.get("slopeBefore")).doubleValue(), 0d, "校准前斜率修约（指标 2 位）：1.02345→1.02");
        assertEquals(0.123, ((Number) coeff.get("interceptBefore")).doubleValue(), 0d, "校准前截距修约 3 位");
        assertNull(coeff.get("slopeAfter"), "校准后未发生 null 保持 null");
        assertNull(coeff.get("interceptAfter"), "校准后未发生 null 保持 null");
        assertEquals("跨度校准", coeff.get("reason"), "文本字段不动");
        assertEquals(0, new BigDecimal("0.35").compareTo(shaped.getZeroResponsePpb()),
                "所减零点漂移详情返回值修约");
        assertEquals(0.35, service.selectQcmRecordList(new QcmRecord()).get(0).getZeroResponsePpb().doubleValue(),
                0d, "列表读出口同塑形");

        QcmRecord bad = recordWithLog("");
        bad.setId(9L);
        bad.setDeviceCoeffs("{not json");
        QcmRecord badRow = serviceWithRecords(Collections.singletonList(bad)).selectQcmRecordList(new QcmRecord()).get(0);
        assertEquals("{not json", badRow.getDeviceCoeffs(), "畸形 JSON 读出回退原串：坏行可见、不拖垮整页");
    }

    /**
     * 只检查记录（码 8/9）校准后系数的详情读出推导：只检查契约不下发自动校准，校准后快照 null 是
     * 「未发生校准」而非「没有值」，展示推导 after := before（随后按同口径修约）；检查及校准任务（码 0）
     * 的 null 维持 null 不推导；推导只落读出展示面，SDK 契约面与落库原串不动。
     */
    @Test
    @SuppressWarnings("unchecked")
    void detailReadout_checkOnlyCoeffs_deriveAfterFromBefore() {
        String rawCoeffsJson = "[{\"channel\":\"SO2\",\"slopeBefore\":1.02345,\"interceptBefore\":0.123456,"
                + "\"slopeAfter\":null,\"interceptAfter\":null,\"reason\":\"零点只检查\"}]";

        QcmRecord checkOnly = recordWithLog("");
        checkOnly.setQualityControlType("8");
        checkOnly.setDeviceCoeffs(rawCoeffsJson);
        QcmRecordServiceImpl service = serviceWithRecords(Collections.singletonList(checkOnly), checkOnly);
        // 原值先取（读出塑形就地改写行对象，沿既有用例形态）：SDK 契约面即落库串，校准后 null 原样
        assertNull(((Map<?, ?>) JsonUtils.parseList(service.selectQcmRecordById(7L).getDeviceCoeffs(), Object.class)
                .get(0)).get("slopeAfter"), "SDK 契约面保持原值（推导只在读出展示面）");

        QcmRecord shapedCheckOnly = service.selectQcmRecordDetailById(7L);
        Map<?, ?> checkOnlyCoeff = (Map<?, ?>) JsonUtils.parseList(shapedCheckOnly.getDeviceCoeffs(), Object.class).get(0);
        assertEquals(1.02, ((Number) checkOnlyCoeff.get("slopeAfter")).doubleValue(), 0d,
                "只检查记录校准后斜率推导为校准前值并按同口径修约：1.02345→1.02");
        assertEquals(0.123, ((Number) checkOnlyCoeff.get("interceptAfter")).doubleValue(), 0d,
                "只检查记录校准后截距推导为校准前值并修约：0.123456→0.123");
        assertEquals("零点只检查", checkOnlyCoeff.get("reason"), "文本字段不动");

        QcmRecord calibrated = recordWithLog("");
        calibrated.setQualityControlType("0");
        calibrated.setDeviceCoeffs(rawCoeffsJson);
        QcmRecord shapedCalibrated = serviceWithRecords(Collections.singletonList(calibrated))
                .selectQcmRecordList(new QcmRecord()).get(0);
        Map<?, ?> calibratedCoeff = (Map<?, ?>) JsonUtils.parseList(shapedCalibrated.getDeviceCoeffs(), Object.class).get(0);
        assertNull(calibratedCoeff.get("slopeAfter"), "检查及校准任务（码 0）校准后 null 维持 null");
        assertNull(calibratedCoeff.get("interceptAfter"), "检查及校准任务校准后截距 null 同维持");
    }

    /**
     * 稳定度轨迹评估项补 windowMinutes（详情展示面）：窗口=截至 atMinute 的连续 x 条有值分钟，
     * 第 i 个窗口值对应 atMinute−(x−1−i) 分钟、末位即 atMinute——前端渲染「分钟→窗口值」需要逐值分钟。
     * 推导只落读出展示面（SDK 契约面与落库串不动）；单轨迹（deviceStability/verificationStability）
     * 与轨迹数组（stabilities[]）同一代码路径一并补齐；windowValues 缺失的评估项不落键（形态不齐不猜）。
     */
    @Test
    @SuppressWarnings("unchecked")
    void traceEvaluations_windowMinutesDerived_matchingWindowValuesAndAtMinuteFormat() {
        String traceLog = "{"
                + "\"result\":{"
                + "\"deviceStability\":{\"outcome\":\"STABLE\",\"evaluations\":["
                + "{\"atMinute\":\"2026-12-07T00:05:00Z\",\"windowValues\":[398.1,398.2,398.3],\"p\":0.08,\"stable\":true},"
                + "{\"atMinute\":\"2026-12-07T00:07:00Z\",\"windowValues\":[398.4,398.5],\"p\":0.07,\"stable\":true}"
                + "]},"
                + "\"verificationStability\":{\"outcome\":\"STABLE\",\"evaluations\":["
                + "{\"atMinute\":\"2026-12-07T01:10:00Z\",\"windowValues\":[400.0,400.1,400.2,400.3],\"p\":0.1,\"stable\":true}"
                + "]},"
                + "\"stabilities\":[{"
                + "\"outcome\":\"STABLE\","
                + "\"evaluations\":["
                + "{\"atMinute\":\"2026-12-07T02:20:00Z\",\"windowValues\":[401.0],\"p\":0.0,\"stable\":true},"
                + "{\"atMinute\":\"2026-12-07T02:25:00Z\",\"p\":0.0,\"stable\":true}"
                + "]}"
                + "]}"
                + "},"
                + "\"statusMap\":{}"
                + "}";
        QcmRecord listRow = recordWithLog(traceLog);
        QcmRecord stored = recordWithLog(traceLog);
        QcmRecordServiceImpl service = serviceWithRecords(Arrays.asList(listRow), stored);

        assertEquals(traceLog, service.selectQcmRecordById(7L).getExecutionLog(), "SDK 契约面保持原值（推导只在读出展示面）");

        QcmRecord shaped = service.selectQcmRecordDetailById(7L);
        Map<String, Object> result = (Map<String, Object>) parsed(shaped).get("result");
        List<Map<String, Object>> deviceEvals = (List<Map<String, Object>>) ((Map<String, Object>) result
                .get("deviceStability")).get("evaluations");
        assertEquals(Arrays.asList("2026-12-07 08:03:00", "2026-12-07 08:04:00", "2026-12-07 08:05:00"),
                deviceEvals.get(0).get("windowMinutes"), "3 值窗口首元素=atMinute−2 分，站点时区展示串与 atMinute 同款");
        assertEquals(3, ((List<?>) deviceEvals.get(0).get("windowMinutes")).size(), "与 windowValues 等长同序");
        assertEquals(deviceEvals.get(0).get("atMinute"), ((List<?>) deviceEvals.get(0).get("windowMinutes")).get(2),
                "末位窗口分钟=该评估项 atMinute 展示串");
        assertEquals(Arrays.asList("2026-12-07 08:06:00", "2026-12-07 08:07:00"),
                deviceEvals.get(1).get("windowMinutes"), "逐评估项各自锚定自身 atMinute");
        List<Map<String, Object>> verificationEvals = (List<Map<String, Object>>) ((Map<String, Object>) result
                .get("verificationStability")).get("evaluations");
        assertEquals(Arrays.asList("2026-12-07 09:07:00", "2026-12-07 09:08:00", "2026-12-07 09:09:00", "2026-12-07 09:10:00"),
                verificationEvals.get(0).get("windowMinutes"), "复测轨迹同一代码路径覆盖");
        List<Map<String, Object>> arrayEvals = (List<Map<String, Object>>) ((List<Map<String, Object>>) result
                .get("stabilities")).get(0).get("evaluations");
        assertEquals(Collections.singletonList("2026-12-07 10:20:00"),
                arrayEvals.get(0).get("windowMinutes"), "轨迹数组同一代码路径覆盖（单值窗口即 atMinute）");
        assertFalse(arrayEvals.get(1).containsKey("windowMinutes"), "windowValues 缺失的评估项不落 windowMinutes");

        QcmRecord listShaped = service.selectQcmRecordList(new QcmRecord()).get(0);
        List<Map<String, Object>> listEvals = (List<Map<String, Object>>) ((Map<String, Object>) ((Map<String, Object>) parsed(
                listShaped).get("result")).get("deviceStability")).get("evaluations");
        assertEquals(Arrays.asList("2026-12-07 08:03:00", "2026-12-07 08:04:00", "2026-12-07 08:05:00"),
                listEvals.get(0).get("windowMinutes"), "列表读出口同塑形");
    }

    /**
     * 稳定度轨迹读出塑形（与读数列表同口径展示）：轨迹评估项里 windowValues[] 逐元素与 p（窗口样本
     * 标准差，ppb 量纲）按 SO₂ 口径 2 位修约，atMinute 分钟串由 UTC ISO 改写为站点时区展示串
     * （与记录列 @JsonFormat 同口径），elapsedSeconds/outcome/stable/statusesSummary 等其余键原样；
     * 只改读出展示，落库串与 SDK 原值路径不动；单条详情与列表两个读出口都经过。
     */
    @Test
    @SuppressWarnings("unchecked")
    void traceWindowValues_roundedOnRead_onlyForDisplay() {
        String traceLog = "{"
                + "\"params\":{},"
                + "\"result\":{"
                + "\"deviceValue\":0.34999999,"
                + "\"deviceStability\":{"
                + "\"outcome\":\"STABLE\","
                + "\"elapsedSeconds\":412,"
                + "\"evaluations\":[{"
                + "\"atMinute\":\"2026-12-07T00:05:00Z\","
                + "\"windowValues\":[398.123456789,398.2],"
                + "\"p\":0.08371234,"
                + "\"stable\":true,"
                + "\"valid\":true,"
                + "\"statusesSummary\":\"NORMAL\""
                + "}]}"
                + "},"
                + "\"statusMap\":{}"
                + "}";
        QcmRecord listRow = recordWithLog(traceLog);
        QcmRecord stored = recordWithLog(traceLog);
        QcmRecordServiceImpl service = serviceWithRecords(Arrays.asList(listRow), stored);

        // 原值先取（读出塑形就地改写 byId 对象，沿既有用例形态）：SDK 契约面即落库串，长尾原样
        assertEquals(traceLog, service.selectQcmRecordById(7L).getExecutionLog(), "SDK 契约面保持原值（判定证据不修约）");

        QcmRecord shaped = service.selectQcmRecordDetailById(7L);
        Map<String, Object> trace = (Map<String, Object>) ((Map<String, Object>) parsed(shaped).get("result"))
                .get("deviceStability");
        Map<String, Object> evaluation = ((List<Map<String, Object>>) trace.get("evaluations")).get(0);
        assertEquals(398.12, (Double) ((List<?>) evaluation.get("windowValues")).get(0), 0d,
                "窗口值逐元素修约（SO₂ 口径 2 位）：398.123456789→398.12");
        assertEquals(0.08, (Double) evaluation.get("p"), 0d,
                "p 为窗口值样本标准差（ppb 量纲），SO₂ 口径 2 位：0.08371234→0.08");
        assertEquals("2026-12-07 08:05:00", evaluation.get("atMinute"),
                "轨迹分钟读出为站点时区展示串（与记录列 @JsonFormat 同口径）");
        assertEquals(412, ((Number) trace.get("elapsedSeconds")).intValue(), "耗时秒原样");
        assertEquals("STABLE", trace.get("outcome"), "结论词汇原样");
        assertEquals(Boolean.TRUE, evaluation.get("stable"), "布尔键不动");
        assertEquals("NORMAL", evaluation.get("statusesSummary"), "文本键不动");

        Map<String, Object> listEvaluation = ((List<Map<String, Object>>) ((Map<String, Object>) ((Map<String, Object>) parsed(
                service.selectQcmRecordList(new QcmRecord()).get(0)).get("result")).get("deviceStability"))
                .get("evaluations")).get(0);
        assertEquals(0.08, (Double) listEvaluation.get("p"), 0d, "列表读出口同塑形（p SO₂ 口径 2 位）");
    }

    /**
     * 日志来源分钟键的读出显示改写（详情弹窗三处分钟与记录列同口径上屏）：params.zeroResponseMinute、
     * result.deviceValueMinute/verificationMinute、列表键 *Minutes[]（中间 null 位保留）、
     * 单轨迹与轨迹数组里 evaluations[].atMinute，落库为 UTC ISO 串、读出统一改写为站点时区
     * 「yyyy-MM-dd HH:mm:ss」——同屏对照不差时区、按轨迹分钟回查 ADM 可对上。改写只命中键名为
     * *Minute/*Minutes 且值为 ISO 时刻串的入口（非时刻串与其它键原样）；落库串与 SDK 契约面不动，
     * 单条详情与列表两个读出口都经过。
     */
    @Test
    @SuppressWarnings("unchecked")
    void detailReadout_logMinuteKeysShownInStationZone_storageUntouched() {
        String traceLog = "{"
                + "\"params\":{\"zeroResponseMinute\":\"2026-12-07T00:05:00Z\",\"triggerType\":\"1\","
                + "\"legacyMinute\":\"2026-12-07 00:05:00\"},"
                + "\"result\":{"
                + "\"deviceValue\":0.35,"
                + "\"deviceValueMinute\":\"2026-12-07T02:30:00Z\","
                + "\"verificationMinute\":\"2026-12-07T03:10:00Z\","
                + "\"deviceValueMinutes\":[\"2026-12-07T04:00:00Z\",null,\"2026-12-07T04:02:00Z\"],"
                + "\"deviceStability\":{\"outcome\":\"STABLE\",\"evaluations\":["
                + "{\"atMinute\":\"2026-12-07T02:30:00Z\",\"stable\":true}]},"
                + "\"stabilities\":[null,{\"outcome\":\"TIMEOUT\",\"evaluations\":["
                + "{\"atMinute\":\"2026-12-07T05:00:00Z\",\"stable\":false}]}]"
                + "},"
                + "\"statusMap\":{}"
                + "}";
        QcmRecord listRow = recordWithLog(traceLog);
        QcmRecord stored = recordWithLog(traceLog);
        QcmRecordServiceImpl service = serviceWithRecords(Arrays.asList(listRow), stored);

        // 原值先取（读出塑形就地改写 byId 对象，沿既有用例形态）：SDK 契约面即落库串，UTC 原样
        assertEquals(traceLog, service.selectQcmRecordById(7L).getExecutionLog(), "SDK 契约面保持 UTC 原串");

        QcmRecord shaped = service.selectQcmRecordDetailById(7L);
        Map<String, Object> root = parsed(shaped);
        Map<String, Object> params = (Map<String, Object>) root.get("params");
        assertEquals("2026-12-07 08:05:00", params.get("zeroResponseMinute"), "触发留痕分钟转站点时区上屏");
        assertEquals("1", params.get("triggerType"), "非分钟键不动");
        assertEquals("2026-12-07 00:05:00", params.get("legacyMinute"), "非 ISO 时刻串不转（历史/非时刻值原样）");
        Map<String, Object> result = (Map<String, Object>) root.get("result");
        assertEquals("2026-12-07 10:30:00", result.get("deviceValueMinute"), "判定读数分钟转站点时区上屏");
        assertEquals("2026-12-07 11:10:00", result.get("verificationMinute"), "复测段分钟转站点时区上屏");
        assertEquals(Arrays.asList("2026-12-07 12:00:00", null, "2026-12-07 12:02:00"),
                result.get("deviceValueMinutes"), "分钟列表逐元素同转，哨兵 null 位保留");
        List<Map<String, Object>> stabilities = (List<Map<String, Object>>) result.get("stabilities");
        assertNull(stabilities.get(0), "轨迹数组哨兵 null 位保留");
        assertEquals("2026-12-07 13:00:00",
                ((Map<String, Object>) ((List<?>) stabilities.get(1).get("evaluations")).get(0)).get("atMinute"),
                "轨迹数组内评估项分钟同转");
        Map<String, Object> singleTrace = (Map<String, Object>) result.get("deviceStability");
        assertEquals("2026-12-07 10:30:00",
                ((Map<String, Object>) ((List<?>) singleTrace.get("evaluations")).get(0)).get("atMinute"),
                "单轨迹评估项分钟同转");
        assertEquals(0.35, ((Number) result.get("deviceValue")).doubleValue(), 0d, "数值键不动");

        QcmRecord listShaped = service.selectQcmRecordList(new QcmRecord()).get(0);
        Map<String, Object> listRoot = parsed(listShaped);
        assertEquals("2026-12-07 08:05:00",
                ((Map<String, Object>) listRoot.get("params")).get("zeroResponseMinute"), "列表读出口同塑形");
    }

    // ---------- 装置 ----------

    private static QcmRecordServiceImpl serviceWithRecords(List<QcmRecord> records) {
        return serviceWithRecords(records, records.get(0));
    }

    private static QcmRecordServiceImpl serviceWithRecords(List<QcmRecord> records, QcmRecord byIdRow) {
        QcmRecordMapper mapper = mock(QcmRecordMapper.class);
        when(mapper.selectList(any(QcmRecord.class))).thenReturn(records);
        when(mapper.selectById(7L)).thenReturn(byIdRow);
        return new QcmRecordServiceImpl(mapper, mock(QcmExecutionOrchestrator.class));
    }

    private static QcmRecord recordWithLog(String executionLog) {
        QcmRecord record = new QcmRecord();
        record.setId(7L);
        record.setParameter("1");
        record.setQualityControlType("0");
        record.setExecutionStatus(2);
        record.setExecutionLog(executionLog);
        return record;
    }

    /** 解析塑形后的 execution_log 并按路径取数值（路径只支持根键或 result 内键）。 */
    @SuppressWarnings("unchecked")
    private static double numberAt(QcmRecord record, String rootKey, String leafKey) {
        Map<String, Object> root = parsed(record);
        Object value = rootKey.isEmpty() ? root.get(leafKey)
                : ((Map<String, Object>) root.get(rootKey)).get(leafKey);
        return ((Number) value).doubleValue();
    }

    private static Map<String, Object> parsed(QcmRecord record) {
        return JsonUtils.parseMap(record.getExecutionLog(), String.class, Object.class);
    }

    /** 面板 leg：payload attrs.value 对同一原始值的修约结果（mock ADM SDK 目录与最新行）。 */
    @SuppressWarnings("unchecked")
    private static double panelValueOf(double rawValue) {
        AirDeviceDataSdk sdk = mock(AirDeviceDataSdk.class);
        when(sdk.listStatParams()).thenReturn(Collections.singletonList(meta("logicdevice.so2", "so2", "SO2浓度")));
        when(sdk.queryLatest(any(), any())).thenReturn(Collections.singletonList(sample(rawValue)));
        EcatCore core = mock(EcatCore.class);
        IntegrationRegistry integrations = mock(IntegrationRegistry.class);
        EnvAirDeviceManagerIntegration adm = mock(EnvAirDeviceManagerIntegration.class);
        when(core.getIntegrationRegistry()).thenReturn(integrations);
        when(integrations.getIntegration(ADM_COORDINATE)).thenReturn(adm);
        when(adm.getAirDeviceDataSdk()).thenReturn(sdk);

        QcmRecord record = new QcmRecord();
        record.setId(7L);
        record.setParameter("1");
        record.setQualityControlType("0");
        record.setExecutionStatus(1);
        record.setStartTime(Instant.now().minus(Duration.ofMinutes(10)));
        Map<String, Object> payload = QcLiveProcessPayload.build(core, record);
        List<Map<String, Object>> attrs = (List<Map<String, Object>>) payload.get("attrs");
        return ((Number) attrs.get(0).get("value")).doubleValue();
    }

    private static SdkParamMeta meta(String uid, String attrId, String displayName) {
        return SdkParamMeta.builder()
                .logicDeviceUniqueId(uid)
                .attrId(attrId)
                .paramDisplayName(displayName)
                .storageUnit("AirVolumeUnit.PPB")
                .applicableGranularityMask(15)
                .paramKind(AdmParamKind.MONITOR)
                .build();
    }

    private static SdkSampleRow sample(double valueNum) {
        return SdkSampleRow.builder()
                .logicDeviceUniqueId("logicdevice.so2")
                .attrId("so2")
                .paramDisplayName("so2")
                .dataTime(Instant.ofEpochMilli(1_700_000_000_000L))
                .valueNum(valueNum)
                .unit("AirVolumeUnit.PPB")
                .statuses(Arrays.asList("NORMAL"))
                .source("POLL")
                .build();
    }
}
