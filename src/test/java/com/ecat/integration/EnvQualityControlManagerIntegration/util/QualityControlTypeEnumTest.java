package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQcType;

/**
 * 质控类型词汇单测：锁码 / 内部名 / 类名键 / 显示名的单一真相，以及零点、跨度两族的归属定义。
 * 显示名纪律（用户拍板）：任何用户可见名称不含「只检查」字样——「只检查」只是概念术语。
 *
 * @author coffee
 */
class QualityControlTypeEnumTest {

    @Test
    void vocabulary_elevenTypes_codeNameClassDisplayName() {
        String[][] expected = {
            {"ZERO_CHECK", "0", "zero_check", "air.monitor.calibration.zero_check", "零点检查及校准"},
            {"SPAN_CHECK", "1", "span_check", "air.monitor.calibration.span_check", "跨度检查及校准"},
            {"MULTI_ZERO_CHECK", "7", "multi_zero_check", "air.monitor.calibration.multi_zero_check", "多仪器零点检查及校准"},
            {"ZERO_CHECK_ONLY", "8", "zero_check_only", "air.monitor.calibration.zero_check_only", "零点检查"},
            {"SPAN_CHECK_ONLY", "9", "span_check_only", "air.monitor.calibration.span_check_only", "跨度检查"},
            {"MULTI_ZERO_CHECK_ONLY", "10", "multi_zero_check_only", "air.monitor.calibration.multi_zero_check_only", "多仪器零点检查"}};
        for (String[] row : expected) {
            QualityControlTypeEnum e = QualityControlTypeEnum.valueOf(row[0]);
            assertEquals(row[1], e.getCode());
            assertEquals(row[2], e.getName());
            assertEquals(row[3], e.getClassName());
            assertEquals(row[4], e.getDisplayName());
            assertFalse(row[4].contains("只检查"), "用户可见名称不得含「只检查」");
        }
        assertEquals(11, QualityControlTypeEnum.values().length);
        assertEquals(11, SdkQcType.values().length, "SDK 与内部枚举同名一一对应");
        for (SdkQcType t : SdkQcType.values()) {
            assertEquals(t.name(), QualityControlTypeEnum.valueOf(t.name()).name());
        }
    }

    @Test
    void family_zeroAndSpan_byEnumAndByStoredCode() {
        assertTrue(QualityControlTypeEnum.ZERO_CHECK.isZeroFamily());
        assertTrue(QualityControlTypeEnum.ZERO_CHECK_ONLY.isZeroFamily());
        assertTrue(QualityControlTypeEnum.MULTI_ZERO_CHECK.isZeroFamily());
        assertTrue(QualityControlTypeEnum.MULTI_ZERO_CHECK_ONLY.isZeroFamily());
        assertTrue(QualityControlTypeEnum.SPAN_CHECK.isSpanFamily());
        assertTrue(QualityControlTypeEnum.SPAN_CHECK_ONLY.isSpanFamily());
        for (QualityControlTypeEnum e : new QualityControlTypeEnum[]{QualityControlTypeEnum.ZERO_CHECK,
                QualityControlTypeEnum.ZERO_CHECK_ONLY, QualityControlTypeEnum.MULTI_ZERO_CHECK,
                QualityControlTypeEnum.MULTI_ZERO_CHECK_ONLY, QualityControlTypeEnum.SPAN_CHECK,
                QualityControlTypeEnum.SPAN_CHECK_ONLY}) {
            assertFalse(e.isZeroFamily() && e.isSpanFamily(), e + "不得同属两族");
        }
        // 记录侧按落库码取族：零点族 {0,8}、跨度族 {1,9}
        assertTrue(QualityControlTypeEnum.fromCode("0").isZeroFamily());
        assertTrue(QualityControlTypeEnum.fromCode("8").isZeroFamily());
        assertTrue(QualityControlTypeEnum.fromCode("1").isSpanFamily());
        assertTrue(QualityControlTypeEnum.fromCode("9").isSpanFamily());
        assertNull(QualityControlTypeEnum.fromCode("11"), "未知码仍返回 null（现状严格语义）");
    }

    /** 非零点/跨度族的五个类型（多点/精密度/准确度/转换率/人工核查）两族皆否：按枚举与按落库码各断一遍，
     * 防止族判定误把不参与零跨配对的类型圈进来（报告配对与上报判断都依赖族归属收口）。 */
    @Test
    void family_nonFamilyTypes_belongToNeitherFamily() {
        QualityControlTypeEnum[] nonFamily = {QualityControlTypeEnum.MULTI_CHECK,
                QualityControlTypeEnum.PRECISION_CHECK, QualityControlTypeEnum.ACCURACY_CHECK,
                QualityControlTypeEnum.CONVERSION_CHECK, QualityControlTypeEnum.AUDIT_SPAN_CHECK};
        for (QualityControlTypeEnum e : nonFamily) {
            assertFalse(e.isZeroFamily(), e + "不属于零点族");
            assertFalse(e.isSpanFamily(), e + "不属于跨度族");
            QualityControlTypeEnum byCode = QualityControlTypeEnum.fromCode(e.getCode());
            assertFalse(byCode.isZeroFamily(), e + "按落库码不属于零点族");
            assertFalse(byCode.isSpanFamily(), e + "按落库码不属于跨度族");
        }
    }
}
