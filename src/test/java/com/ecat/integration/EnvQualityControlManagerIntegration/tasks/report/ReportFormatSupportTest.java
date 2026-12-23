package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Utils.DateTimeUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 报表支持层口径锁：时间类辅助方法的时区源 = ecat 平台时区（DateTimeUtils，不写死）；
 * composerGasKey 废弃壳（二进制兼容保留）委托 QcmGasResolver 逐键一致。
 * 单位拼装链（appendConcUnit 族）随报告改线删除——量格文本出口=SdkQuantity.display()，
 * 系数类裸值出口=bareValueText（展示口径 A 表 2026-12-24：系数不带单位）。
 *
 * @author coffee
 */
class ReportFormatSupportTest {

    @AfterEach
    void restorePlatformZone() {
        DateTimeUtils.setZone(ZoneId.systemDefault());
    }

    /** 时区跟随锁：平台时区切到 UTC 后，归日与展示必须随 UTC 走（东八凌晨 01:00 = UTC 前一日 17:00）。 */
    @Test
    void reportDateAndTimeFollowPlatformZoneNotHardcoded() {
        DateTimeUtils.setZone(ZoneId.of("UTC"));
        Instant t = LocalDateTime.of(2026, 8, 20, 1, 0, 0).atZone(ZoneId.of("Asia/Shanghai")).toInstant();
        assertEquals(LocalDate.of(2026, 8, 19), ReportFormatSupport.reportDateOf(t));
        assertEquals("2026-08-19 17:00:00", ReportFormatSupport.fmtReportTime(t));
    }

    /** composerGasKey 废弃壳（二进制兼容保留）：委托 QcmGasResolver，词汇与旧实现逐键一致。 */
    @Test
    @SuppressWarnings("deprecation")
    void composerGasKey_deprecatedShellDelegatesToResolver() {
        assertEquals("so2", ReportFormatSupport.composerGasKey("1"));
        assertEquals("no", ReportFormatSupport.composerGasKey("2"));
        assertEquals("o3", ReportFormatSupport.composerGasKey("3"));
        assertEquals("co", ReportFormatSupport.composerGasKey("4"));
        assertEquals("co", ReportFormatSupport.composerGasKey("CO"));
        assertEquals("no", ReportFormatSupport.composerGasKey("NOX"));
    }

    /**
     * 量格两文本出口口径锁（展示口径 A/D 表，2026-12-24）：
     * displayText=display() 原样（值+单位，浓度格带单位）；bareValueText=裸值去尾零不拼单位
     * （斜率/截距/相关系数按分析仪口径裸显）；两出口的空值（量缺失/值为 null 的哨兵量）统一半角 {@code -}。
     */
    @Test
    void quantityTextExits_displayWithUnit_bareWithoutUnit_emptyBothDash() {
        SdkQuantity withUnit = SdkQuantity.builder()
                .value(new BigDecimal("0.400")).unit("ppb").unitName("ppb").decimals(3).build();
        assertEquals("0.4 ppb", ReportFormatSupport.displayText(withUnit));
        assertEquals("0.4", ReportFormatSupport.bareValueText(withUnit));

        SdkQuantity sentinel = SdkQuantity.builder()
                .value(null).unit("ppb").unitName("ppb").decimals(3).build();
        assertEquals("-", ReportFormatSupport.displayText(null), "量缺失统一占位横杠");
        assertEquals("-", ReportFormatSupport.displayText(sentinel), "哨兵量（值为 null）统一占位横杠");
        assertEquals("-", ReportFormatSupport.bareValueText(null));
        assertEquals("-", ReportFormatSupport.bareValueText(sentinel));

        assertEquals("-", ReportFormatSupport.auditCheckTimeText(null), "核查时刻缺失统一占位横杠");
    }
}
