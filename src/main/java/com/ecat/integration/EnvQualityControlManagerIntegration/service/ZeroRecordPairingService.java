package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import com.ecat.core.Utils.DateTimeUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionLogHelper;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import lombok.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 零点配对规则的唯一实现：找同参数、零点族落库码、执行成功、同站点业务自然日（按 start_time 归日）
 * 且严格早于触发时刻的最近一条零点记录并取其零点漂移读数。跨度触发扣减与报告侧展示共用这一个口径，
 * 跨度漂移才不会一处减零点、另一处不减。人工录入零点漂移的优先级判断在编排器（有录入值不查本服务）。
 *
 * <p>失败语义三分：「查不了」（查询异常）原样抛出，不得退化成「没有」；「没配到」返回
 * {@link Optional#empty()}；执行成功却读不出零点读数属数据自洽性破坏，硬抛暴露。</p>
 *
 * <p>本类是 ruoyi 内省路径上的 bean，禁引用 composer 类型（见 QcmExecutionOrchestratorBeanIsolationTest
 * 类清单锁），词汇常量在此自有定义、与 composer 词汇的同值性由测试对锁。归日时区每次现取
 * {@link DateTimeUtils#getZone()}（平台时区启动时从配置加载、volatile 可变，不缓存）。</p>
 *
 * @author coffee
 */
@Service
public class ZeroRecordPairingService {

    /** 零点漂移来源：系统配对到历史零点记录（与 composer 词汇同值，测试对锁） */
    public static final String SOURCE_PAIRED = "PAIRED";

    /** 零点漂移来源：人工录入值 */
    public static final String SOURCE_MANUAL = "MANUAL";

    /** 跨度漂移公式：跨度漂移扣减同日零点漂移 */
    public static final String DRIFT_FORMULA_SPAN_MINUS_ZERO = "SPAN_MINUS_ZERO";

    /** 跨度漂移公式：跨度漂移原值（当日无可配对零点） */
    public static final String DRIFT_FORMULA_SPAN_ONLY = "SPAN_ONLY";

    private final QcmRecordMapper recordMapper;

    @Autowired
    public ZeroRecordPairingService(QcmRecordMapper recordMapper) {
        this.recordMapper = recordMapper;
    }

    /**
     * 找跨度时刻之前、同一自然日内最近一条执行成功的零点族记录并取其零点漂移读数。
     * 零点记录做过自动校准（时间线含带结束时间的 calibration 相位）→ 取校准后复测值
     * {@code verificationValue}/{@code verificationMinute}——再减校前读数会重复扣除；
     * 否则取 {@code deviceValue}/{@code deviceValueMinute}。零点记录不合格照常配对，
     * {@code passed} 如实回传由调用方决定展示。
     *
     * @param parameter      气种参数编码
     * @param beforeInstant  跨度触发时刻（配对窗严格上界，含归日）
     * @return 配对结果；同窗内无候选零点时为 empty
     */
    public Optional<ZeroPairing> findZeroBefore(String parameter, Instant beforeInstant) {
        LocalDate day = beforeInstant.atZone(DateTimeUtils.getZone()).toLocalDate();
        Instant dayStart = day.atStartOfDay(DateTimeUtils.getZone()).toInstant();
        List<String> zeroFamilyCodes = Arrays.stream(QualityControlTypeEnum.values())
                .filter(QualityControlTypeEnum::isZeroFamily).map(QualityControlTypeEnum::getCode)
                .collect(Collectors.toList());
        List<QcmRecord> rows = recordMapper.selectLatestZeroFamilySuccessBefore(parameter, zeroFamilyCodes, dayStart, beforeInstant);
        if (rows.isEmpty()) {
            return Optional.empty();        // 没配到 = 没有（查询失败会抛，走不到这里）
        }
        QcmRecord zero = rows.get(0);
        Map<String, Object> result = QualityControlExecutionLogHelper.metricsForReport(zero.getExecutionLog());
        boolean calibrated = QualityControlExecutionLogHelper.hasCompletedCalibrationPhase(zero.getExecutionLog());
        String valueKey = calibrated ? "verificationValue" : "deviceValue";
        String minuteKey = calibrated ? "verificationMinute" : "deviceValueMinute";
        Object value = result.get(valueKey);
        if (!(value instanceof Number)) {
            // 执行成功却没有可取的读数属数据自洽性破坏，硬抛暴露，不猜默认值
            throw new IllegalStateException("零点记录缺少可取读数: recordId=" + zero.getId() + " key=" + valueKey);
        }
        // 取值分钟三分：缺键=已知边界（4.1.0 之前落库的零点记录没有取值分钟键，升级过渡日会被配到），
        // valueMinute 如实 null 不冒充；键在而非串=数据自洽性破坏，硬抛暴露，不静默 null 掩盖；
        // 串交 Instant.parse，不合 ISO-8601 时它自己抛，不兜
        Object minute = result.get(minuteKey);
        Instant valueMinute = null;
        if (minute != null) {
            if (!(minute instanceof String)) {
                throw new IllegalStateException("零点记录取值分钟格式异常: recordId=" + zero.getId() + " key=" + minuteKey);
            }
            valueMinute = Instant.parse((String) minute);
        }
        return Optional.of(new ZeroPairing(zero.getId(), ((Number) value).floatValue(), valueMinute, calibrated,
                QualityControlExecutionLogHelper.readIsPass(zero.getExecutionLog())));
    }

    /**
     * 配对结果值对象：零点记录 id 供跨度记录落 {@code zero_record_id} 溯源（记录被删时报告据此
     * 显示「配对的零点记录已删除」而非按日期另找）；{@code valueMinute} 为所取读数的采样时刻。
     */
    @Value
    public static class ZeroPairing {
        long recordId;
        float zeroResponsePpb;
        Instant valueMinute;
        boolean calibrated;
        boolean passed;
    }
}
