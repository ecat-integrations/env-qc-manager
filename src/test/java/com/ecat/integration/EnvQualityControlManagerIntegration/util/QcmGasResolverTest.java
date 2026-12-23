package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import com.ecat.integration.EnvCalibrationComposerIntegration.QcGas;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 气种解析单点词汇锁：参数码/名与系数通道全词汇 + 未知显形（工单 F）。
 *
 * @author coffee
 */
class QcmGasResolverTest {

    @Test
    void parameterCodes_resolveToClosedVocabulary() {
        assertEquals(QcGas.SO2, QcmGasResolver.fromParameter("1"));
        assertEquals(QcGas.NO, QcmGasResolver.fromParameter("2"));
        assertEquals(QcGas.O3, QcmGasResolver.fromParameter("3"));
        assertEquals(QcGas.CO, QcmGasResolver.fromParameter("4"));
    }

    @Test
    void parameterNames_resolveNo2AndNoxToNoChannel() {
        assertEquals(QcGas.SO2, QcmGasResolver.fromParameter("SO2"));
        assertEquals(QcGas.CO, QcmGasResolver.fromParameter("co"));
        assertEquals(QcGas.NO, QcmGasResolver.fromParameter("NO2"));
        assertEquals(QcGas.NO, QcmGasResolver.fromParameter("NO"));
        assertEquals(QcGas.NO, QcmGasResolver.fromParameter("NOX"));
        assertEquals(QcGas.O3, QcmGasResolver.fromParameter("O3"));
    }

    @Test
    void unknownParameter_throwsIaeWithOriginalValue() {
        IllegalArgumentException e1 = assertThrows(IllegalArgumentException.class,
                () -> QcmGasResolver.fromParameter("5"));
        assertEquals(true, e1.getMessage().contains("5"));
        IllegalArgumentException e2 = assertThrows(IllegalArgumentException.class,
                () -> QcmGasResolver.fromParameter("PM2.5"));
        assertEquals(true, e2.getMessage().contains("PM2.5"));
        assertThrows(IllegalArgumentException.class, () -> QcmGasResolver.fromParameter(null));
        assertThrows(IllegalArgumentException.class, () -> QcmGasResolver.fromParameter("  "));
    }

    @Test
    void coefficientChannels_resolveNoxToNo() {
        assertEquals(QcGas.SO2, QcmGasResolver.fromCoefficientChannel("SO2"));
        assertEquals(QcGas.NO, QcmGasResolver.fromCoefficientChannel("NOX"));
        assertEquals(QcGas.CO, QcmGasResolver.fromCoefficientChannel("CO"));
        assertThrows(IllegalArgumentException.class, () -> QcmGasResolver.fromCoefficientChannel("PM10"));
        assertThrows(IllegalArgumentException.class, () -> QcmGasResolver.fromCoefficientChannel(null));
    }
}
