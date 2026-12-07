package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.ZeroRecordPairingService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.LongFunction;
import java.util.stream.Collectors;

/**
 * 同一质控参数、同一自然日（按记录 {@link QcmRecord#getStartTime()} 在站点时区的日历日）
 * 内的零点与跨度记录择一配对，生成一张「零点和跨度检查」报告所用的一组记录（0～2 条，零点在前），每日每参数至多一张。
 * <p>
 * 当日存在任一带漂移公式的跨度记录时，整日按时间顺序与触发已定的配对结果取数：
 * <ul>
 *   <li>人工录入零点值的跨度记录（来源 MANUAL）优先独占当日报告：零点行由报告侧按录入值呈现并注明人工录入，同日真实零点记录不进这张报告。</li>
 *   <li>有「零点在前、跨度在后」的组合 → 取最后一个这样的跨度及其之前的零点；带配对来源的跨度按 zero_record_id 解析零点
 *       （当日列表命中优先，否则按 id 查库；查不到 = 配对零点已删除 → 该跨度不构成组合，返回单条跨度，
 *       零点行由报告侧画横杠，不回退按时间另找）。</li>
 *   <li>只有先跨后零 → 取最后一条跨度与其后最近的零点配成一张（先执行跨度后零点，跨度漂移未扣零点漂移，由报告侧写明）。</li>
 *   <li>只有一侧 → 单边报告。</li>
 * </ul>
 * 存量日（当日没有任何漂移公式非空的跨度记录）沿既有按通过情况择优的逻辑，行为不变。
 *
 * @author coffee
 */
public final class ZeroSpanDayPairSelector {

    private ZeroSpanDayPairSelector() {
    }

    /**
     * 单参入口仅保留给既有单测与不涉及 zero_record_id 的调用方：
     * 等价于「按 id 一律解析不到」的配对解析，报告日循环与预览一律走双参重载。
     */
    public static List<QcmRecord> select(List<QcmRecord> sameParamSameDay) {
        return select(sameParamSameDay, id -> null);
    }

    /**
     * @param recordById 按记录 id 查单条（返回 null = 记录已删除），供解析生成窗未含的配对零点
     */
    public static List<QcmRecord> select(List<QcmRecord> sameParamSameDay, LongFunction<QcmRecord> recordById) {
        if (sameParamSameDay == null || sameParamSameDay.isEmpty()) {
            return Collections.emptyList();
        }
        List<QcmRecord> zeros = zerosOf(sameParamSameDay);
        List<QcmRecord> spans = spansOf(sameParamSameDay);

        if (zeros.isEmpty() && spans.isEmpty()) {
            return Collections.emptyList();
        }
        // 升级过渡日判定：当日存在任一带漂移公式的跨度记录，整日走顺序规则；否则整日沿既有择优
        boolean newEra = spans.stream().anyMatch(s -> s.getDriftFormula() != null);
        if (!newEra) {
            return selectLegacy(zeros, spans);
        }
        // 人工录入的跨度记录优先占用当日报告：零点行由报告侧按录入值呈现，同日真实零点记录不进这张报告
        Optional<QcmRecord> manual = latestManualSpan(spans);
        if (manual.isPresent()) {
            return Collections.singletonList(manual.get());
        }
        QcmRecord bestZero = null;
        QcmRecord bestSpan = null;
        for (QcmRecord s : spans) {
            // 升序遍历，保留最后一个「零点在前、跨度在后」
            QcmRecord z = zeroBefore(s, zeros, recordById);
            if (z != null) {
                bestZero = z;
                bestSpan = s;
            }
        }
        if (bestSpan != null) {
            return asOrderedList(bestZero, bestSpan);
        }
        if (zeros.isEmpty()) {
            return Collections.singletonList(latest(spans));
        }
        if (spans.isEmpty()) {
            return Collections.singletonList(latest(zeros));
        }
        QcmRecord lastSpan = latest(spans);
        if (lastSpan.getZeroRecordId() != null) {
            // 走到这里说明它的配对零点已删除（能解析的早在上面配上了）：不回退按时间另找，
            // 也不与同日更晚的零点配成「先跨后零」——那条跨度的漂移实际减过的是已删零点
            return Collections.singletonList(lastSpan);
        }
        // 只有先跨后零：最后一条跨度与其后最近的零点配成一张（跨度漂移未扣零点漂移，由报告侧写明）。
        // 同参数质控顺序执行，开始时间相同的零跨记录不该存在；真出现即数据时序不变量被破坏，报错留痕而非硬凑一张
        QcmRecord afterZero = latestZeroStrictlyAfter(zeros, lastSpan.getStartTime())
                .orElseThrow(() -> new IllegalStateException(
                        "零点与跨度记录开始时间相同，无法按时间顺序判先跨后零: spanId=" + lastSpan.getId()));
        return asOrderedList(afterZero, lastSpan);
    }

    /**
     * 存量日按通过情况择优（既有逻辑原样整体保留，勿改行为）：
     * 双通过优先、其后无跨/零时与更早一侧配对、再按通过数与时间退化，仅单侧返回一条。
     */
    private static List<QcmRecord> selectLegacy(List<QcmRecord> zeros, List<QcmRecord> spans) {
        if (zeros.isEmpty()) {
            return Collections.singletonList(latest(spans));
        }
        if (spans.isEmpty()) {
            return Collections.singletonList(latest(zeros));
        }

        // Tier 1: both pass, any order; tie-break: latest by sum of end times
        QcmRecord t1z = null;
        QcmRecord t1s = null;
        long t1Score = Long.MIN_VALUE;
        for (QcmRecord z : zeros) {
            if (!pass(z)) {
                continue;
            }
            for (QcmRecord s : spans) {
                if (!pass(s)) {
                    continue;
                }
                long score = endMillis(z) + endMillis(s);
                if (score > t1Score) {
                    t1Score = score;
                    t1z = z;
                    t1s = s;
                }
            }
        }
        if (t1z != null && t1s != null) {
            return asOrderedList(t1z, t1s);
        }

        // Tier 2a: last passing zero, no span on/after its start; pair with latest span strictly before zero.start
        for (int i = zeros.size() - 1; i >= 0; i--) {
            QcmRecord z = zeros.get(i);
            if (!pass(z)) {
                continue;
            }
            if (hasSpanOnOrAfter(spans, z.getStartTime())) {
                continue;
            }
            Optional<QcmRecord> predSpan = latestSpanStrictlyBefore(spans, z.getStartTime());
            if (predSpan.isPresent()) {
                return asOrderedList(z, predSpan.get());
            }
        }

        // Tier 2b: last passing span, no zero on/after its start; pair with latest zero strictly before span.start
        for (int i = spans.size() - 1; i >= 0; i--) {
            QcmRecord s = spans.get(i);
            if (!pass(s)) {
                continue;
            }
            if (hasZeroOnOrAfter(zeros, s.getStartTime())) {
                continue;
            }
            Optional<QcmRecord> predZero = latestZeroStrictlyBefore(zeros, s.getStartTime());
            if (predZero.isPresent()) {
                return asOrderedList(predZero.get(), s);
            }
        }

        // Tier 3: best (zero, span) by pass count then time
        QcmRecord bestZ = null;
        QcmRecord bestS = null;
        int bestPass = -1;
        long bestScore = Long.MIN_VALUE;
        for (QcmRecord z : zeros) {
            for (QcmRecord s : spans) {
                int pc = passCount(z, s);
                long score = endMillis(z) + endMillis(s);
                if (pc > bestPass || (pc == bestPass && score > bestScore)) {
                    bestPass = pc;
                    bestScore = score;
                    bestZ = z;
                    bestS = s;
                }
            }
        }
        if (bestZ != null && bestS != null) {
            return asOrderedList(bestZ, bestS);
        }

        // Tier 4: only one type (should not reach if both lists non-empty)
        QcmRecord zLast = latest(zeros);
        QcmRecord sLast = latest(spans);
        if (endMillis(zLast) >= endMillis(sLast)) {
            return Collections.singletonList(zLast);
        }
        return Collections.singletonList(sLast);
    }

    private static List<QcmRecord> zerosOf(List<QcmRecord> sameParamSameDay) {
        return sameParamSameDay.stream()
                .filter(ZeroSpanDayPairSelector::isZeroRow)
                .sorted(Comparator.comparing(QcmRecord::getStartTime, Comparator.nullsFirst(Comparator.naturalOrder())))
                .collect(Collectors.toList());
    }

    private static List<QcmRecord> spansOf(List<QcmRecord> sameParamSameDay) {
        return sameParamSameDay.stream()
                .filter(ZeroSpanDayPairSelector::isSpanRow)
                .sorted(Comparator.comparing(QcmRecord::getStartTime, Comparator.nullsFirst(Comparator.naturalOrder())))
                .collect(Collectors.toList());
    }

    private static List<QcmRecord> asOrderedList(QcmRecord zero, QcmRecord span) {
        List<QcmRecord> out = new ArrayList<>(2);
        out.add(zero);
        out.add(span);
        return out;
    }

    /**
     * 记录行按落库码归零点族（零点检查及校准落 0、只检查落 8；多仪器两类型的台账行也落这两个码）。
     * 族定义只在 {@link QualityControlTypeEnum} 收敛一次，此处按码取族、不硬编码码值。
     */
    private static boolean isZeroRow(QcmRecord r) {
        QualityControlTypeEnum t = QualityControlTypeEnum.fromCode(r.getQualityControlType());
        return t != null && t.isZeroFamily();
    }

    /** 记录行按落库码归跨度族（检查及校准落 1、只检查落 9），与零点族互斥。 */
    private static boolean isSpanRow(QcmRecord r) {
        QualityControlTypeEnum t = QualityControlTypeEnum.fromCode(r.getQualityControlType());
        return t != null && t.isSpanFamily();
    }

    private static QcmRecord latest(List<QcmRecord> sortedAsc) {
        return sortedAsc.get(sortedAsc.size() - 1);
    }

    private static boolean pass(QcmRecord r) {
        return QualityControlExecutionLogHelper.readIsPass(r.getExecutionLog());
    }

    private static int passCount(QcmRecord z, QcmRecord s) {
        return (pass(z) ? 1 : 0) + (pass(s) ? 1 : 0);
    }

    private static long endMillis(QcmRecord r) {
        Instant e = r.getEndTime() != null ? r.getEndTime() : r.getStartTime();
        return e != null ? e.toEpochMilli() : 0L;
    }

    private static boolean hasSpanOnOrAfter(List<QcmRecord> spans, Instant pivot) {
        if (pivot == null) {
            return false;
        }
        long t = pivot.toEpochMilli();
        for (QcmRecord s : spans) {
            if (s.getStartTime() != null && s.getStartTime().toEpochMilli() >= t) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasZeroOnOrAfter(List<QcmRecord> zeros, Instant pivot) {
        if (pivot == null) {
            return false;
        }
        long t = pivot.toEpochMilli();
        for (QcmRecord z : zeros) {
            if (z.getStartTime() != null && z.getStartTime().toEpochMilli() >= t) {
                return true;
            }
        }
        return false;
    }

    private static Optional<QcmRecord> latestSpanStrictlyBefore(List<QcmRecord> spans, Instant zeroStart) {
        if (zeroStart == null) {
            return Optional.empty();
        }
        long t = zeroStart.toEpochMilli();
        QcmRecord best = null;
        for (QcmRecord s : spans) {
            if (s.getStartTime() == null) {
                continue;
            }
            if (s.getStartTime().toEpochMilli() < t) {
                if (best == null || s.getStartTime().isAfter(best.getStartTime())) {
                    best = s;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static Optional<QcmRecord> latestZeroStrictlyBefore(List<QcmRecord> zeros, Instant spanStart) {
        if (spanStart == null) {
            return Optional.empty();
        }
        long t = spanStart.toEpochMilli();
        QcmRecord best = null;
        for (QcmRecord z : zeros) {
            if (z.getStartTime() == null) {
                continue;
            }
            if (z.getStartTime().toEpochMilli() < t) {
                if (best == null || z.getStartTime().isAfter(best.getStartTime())) {
                    best = z;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** 与 {@link #latestZeroStrictlyBefore} 对称：start_time 严格晚于 spanStart 的零点里最近一条。 */
    private static Optional<QcmRecord> latestZeroStrictlyAfter(List<QcmRecord> zeros, Instant spanStart) {
        if (spanStart == null) {
            return Optional.empty();
        }
        long t = spanStart.toEpochMilli();
        QcmRecord best = null;
        for (QcmRecord z : zeros) {
            if (z.getStartTime() == null) {
                continue;
            }
            if (z.getStartTime().toEpochMilli() > t) {
                if (best == null || z.getStartTime().isBefore(best.getStartTime())) {
                    best = z;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** 人工录入零点值的跨度（来源 MANUAL）里 start_time 最近一条——顺序规则下其优先独占当日报告。 */
    private static Optional<QcmRecord> latestManualSpan(List<QcmRecord> spansAsc) {
        for (int i = spansAsc.size() - 1; i >= 0; i--) {
            QcmRecord s = spansAsc.get(i);
            if (ZeroRecordPairingService.SOURCE_MANUAL.equals(s.getZeroResponseSource())) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }

    /**
     * 该跨度「之前的零点」：带配对来源的按 zero_record_id 解析（当日列表命中优先，否则按 id 查库；
     * 查不到 = 配对零点已删除，返回 null，不回退按时间另找）；无配对来源（存量或只记跨度）按时间取其之前最近一条。
     */
    private static QcmRecord zeroBefore(QcmRecord span, List<QcmRecord> zeros, LongFunction<QcmRecord> recordById) {
        if (span.getZeroRecordId() != null) {
            for (QcmRecord z : zeros) {
                if (span.getZeroRecordId().longValue() == z.getId()) {
                    return z;
                }
            }
            return recordById.apply(span.getZeroRecordId());
        }
        return latestZeroStrictlyBefore(zeros, span.getStartTime()).orElse(null);
    }
}
