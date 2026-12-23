package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * SdkResultQuery 构造期强校验（设计稿 D38）：kind 推 qcType 子集、越界子过滤 IAE、
 * 无条件 IAE（防全表扫）、页必填、0 基 index。上限 500 归实现侧（api 不持该数），
 * 见 QualityControlSdkImplTest。
 *
 * @author coffee
 */
class SdkResultQueryTest {

    @Test
    void builder_rejectsUnknownMeasurementType() {
        assertThrows(IllegalArgumentException.class, () -> SdkResultQuery.builder(null));
        assertThrows(IllegalArgumentException.class,
                () -> SdkResultQuery.builder(SdkMeasurement.class),
                "基类不是分型（7 个 final 子类才是）");
    }

    @Test
    void qcTypeSubFilter_outsideKind_rejectedAtConstruction() {
        // 零点分型的子集是四零点类型；跨度类型越界即拒（构造期闭环，运行期必查空的查询不让你拼出来）
        assertThrows(IllegalArgumentException.class, () -> SdkResultQuery.builder(ZeroCheckMeasurement.class)
                .timeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(60))
                .page(10, 0)
                .qcType(SdkQcType.SPAN_CHECK)
                .build());
    }

    @Test
    void qcTypeSubFilter_insideKind_accepted() {
        SdkResultQuery<ZeroCheckMeasurement> query = SdkResultQuery.builder(ZeroCheckMeasurement.class)
                .timeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(60))
                .page(10, 0)
                .qcType(SdkQcType.MULTI_ZERO_CHECK_ONLY)
                .build();
        assertEquals(SdkQcType.MULTI_ZERO_CHECK_ONLY, query.getQcType());
    }

    @Test
    void noCondition_rejected() {
        // 防全表扫沿 ResultFilter 同一纪律：条件一个不给（只有页）构造期即拒
        assertThrows(IllegalArgumentException.class, () -> SdkResultQuery.builder(PrecisionMeasurement.class)
                .page(10, 0)
                .build());
    }

    @Test
    void pageMissingOrInvalid_rejected() {
        // 页大小必填（D38：无页大小即无翻页契约）
        assertThrows(IllegalArgumentException.class, () -> SdkResultQuery.builder(PrecisionMeasurement.class)
                .timeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(60))
                .build());
        assertThrows(IllegalArgumentException.class, () -> SdkResultQuery.builder(PrecisionMeasurement.class)
                .timeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(60))
                .page(0, 0)
                .build());
        // index 0 基：负页序号拒绝
        assertThrows(IllegalArgumentException.class, () -> SdkResultQuery.builder(PrecisionMeasurement.class)
                .timeRange(Instant.EPOCH, Instant.EPOCH.plusSeconds(60))
                .page(10, -1)
                .build());
    }

    @Test
    void kindCoverage_allSevenTypesEachMapsItsQcTypes() {
        // 七分型全覆盖 + 分型↔质控类型集自洽：一个 SdkQcType 恰属一个分型（11 = 4+2+1+1+1+1+1）
        SdkResultQuery.builder(ZeroCheckMeasurement.class).qcType(SdkQcType.ZERO_CHECK);
        SdkResultQuery.builder(ZeroCheckMeasurement.class).qcType(SdkQcType.ZERO_CHECK_ONLY);
        SdkResultQuery.builder(ZeroCheckMeasurement.class).qcType(SdkQcType.MULTI_ZERO_CHECK);
        SdkResultQuery.builder(ZeroCheckMeasurement.class).qcType(SdkQcType.MULTI_ZERO_CHECK_ONLY);
        SdkResultQuery.builder(SpanCheckMeasurement.class).qcType(SdkQcType.SPAN_CHECK);
        SdkResultQuery.builder(SpanCheckMeasurement.class).qcType(SdkQcType.SPAN_CHECK_ONLY);
        SdkResultQuery.builder(MultiPointMeasurement.class).qcType(SdkQcType.MULTI_CHECK);
        SdkResultQuery.builder(PrecisionMeasurement.class).qcType(SdkQcType.PRECISION_CHECK);
        SdkResultQuery.builder(AccuracyMeasurement.class).qcType(SdkQcType.ACCURACY_CHECK);
        SdkResultQuery.builder(ConversionMeasurement.class).qcType(SdkQcType.CONVERSION_CHECK);
        SdkResultQuery.builder(AuditSpanMeasurement.class).qcType(SdkQcType.AUDIT_SPAN_CHECK);
    }

    @Test
    void minimalQuery_withSingleCondition_builds() {
        // 单条件（如只按 batchId）即合法——不必给时间窗
        SdkResultQuery<SpanCheckMeasurement> query = SdkResultQuery.builder(SpanCheckMeasurement.class)
                .batchId("batch-1")
                .page(50, 2)
                .build();
        assertEquals("batch-1", query.getBatchId());
        assertEquals(50, query.getPageSize());
        assertEquals(2, query.getPageIndex());
        assertNotNull(query);
    }
}
