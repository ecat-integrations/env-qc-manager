package com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report;

import com.ecat.core.Device.DeviceBase;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkCoefficient;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkDriftFormula;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkStandardGas;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkTimedQuantity;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkZeroDriftSource;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SpanCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.ZeroCheckMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.MeasurementAssembler;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ParameterEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlTypeEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ReportTypeEnum;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.PLACEHOLDER_DASH;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.appendRemarkLines;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.bareValueText;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.buildZeroSpanReportRemark;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.displayText;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.fmtReportTime;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.formatMinuteOffset;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.isCoReportGas;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineNum;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineUnit;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.machineUnitPercent;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.putMachineValue;
import static com.ecat.integration.EnvQualityControlManagerIntegration.tasks.report.ReportFormatSupport.zeroSpanTimeoutRemarkLines;

/**
 * GenZeroAndSpanReport
 * <p>生成仪器运行状况检查/校准记录表</p>
 * 生成零点及跨度检测报表：择优后的零点+跨度记录各至多一条，聚为单日单表。
 * <p>数据格单一来源（D43/D47）：全部机器值与展示串从装配器（MeasurementAssembler）产出的
 * measurement 派生（{@code SdkQuantity.display()} 即报告文本），本类只剩纯排版
 * （占位、时间格式、备注拼行）。备注叙事域（不通过原因汇总、超时说明行）按生成上下文
 * 由 {@code ReportFormatSupport} 喂记录组装。</p>
 *
 * @author caohongbo
 * @version 1.0
 */
public class GenZeroAndSpanReport extends ReportGenerator {

    private final EcatCore core;

    private final LocalDate businessDay;

    /** 表头/满量程冻结列的锚记录（零点优先；parseRecordToReport 定格）。 */
    private QcmRecord anchorRecord;

    /**
     * 取值分钟与超时说明数据（parseRecordToReport 解析定格，constructReportContent 只读）：
     * 存量记录无分钟键 = null（报告分钟键恒在、落 null）。
     */
    private Instant zeroDisplayMinute;
    private Instant zeroCalibrationMinute;
    private Instant span80DisplayMinute;
    private Instant span80CalibrationMinute;
    private List<String> timeoutRemarkLines = Collections.emptyList();

    @Getter
    private ZeroAndSpanReport report;

    /** 满量程展示常量（legacy 存量记录无完成时冻结列时的回落口径；新记录走 fullScaleQuantity 冻结量）。 */
    public static final String FULL_SPAN = "500 ppb";
    public static final String FULL_SPAN_CO = "50 ppm";

    /**
     * @param businessDay   监管日（与记录 start_time 在同一时区下的日历日一致）
     * @param chosenRecords 择优后的 1～2 条记录（零点、跨度各至多一条）
     */
    public GenZeroAndSpanReport(EcatCore core, LocalDate businessDay, List<QcmRecord> chosenRecords) {
        this(core, businessDay, chosenRecords, null);
    }

    /** AC-C8：传入 generate() 预取的参数级设备缓存（可 null=逐条查询）。 */
    public GenZeroAndSpanReport(EcatCore core, LocalDate businessDay, List<QcmRecord> chosenRecords,
                                Map<String, DeviceBase> devicePrefetch) {
        super(core, devicePrefetch);
        this.core = core;
        this.businessDay = businessDay;
        report = new ZeroAndSpanReport();
        report = parseRecordToReport(chosenRecords);
        report.setComponent(ReportTypeEnum.ZERO_SPAN.getComponent());
        attachReportData(report);
    }

    /**
     * 解析质控记录中的用于报告的数据
     * @param chosenRecords 择优后的记录列表
     * @return report 质控报告
     */
    private ZeroAndSpanReport parseRecordToReport(List<QcmRecord> chosenRecords) {
        QcmRecord zero = null;
        QcmRecord span = null;
        for (QcmRecord r : chosenRecords) {
            // 零/跨识别与配对选择器同口径：按落库码取族，只检查记录（8/9）进对应行
            QualityControlTypeEnum t = QualityControlTypeEnum.fromCode(r.getQualityControlType());
            if (t != null && t.isZeroFamily()) {
                zero = r;
            } else if (t != null && t.isSpanFamily()) {
                span = r;
            }
        }
        QcmRecord anchor = zero != null ? zero : span;
        if (anchor == null) {
            throw new IllegalArgumentException("Zero/span report requires at least one record");
        }
        anchorRecord = anchor;

        report.setReportDate(businessDay);
        applyReportFilerAndEmptyReviewer(report, anchor, zero, span);
        report.setGasType(anchor.getParameter());
        String param = ParameterEnum.getNameByCode(report.getGasType());
        if (param == null) {
            logger.warn("Zero/span report: unknown parameter code {}, skip instrument / std gas resolution", report.getGasType());
        }
        report.setGasSource(param != null ? param : "");
        if (param != null) {
            applyStandardGasSourceAndNo(report, param, anchor);
            refreshReportGasSourceAndNoCombined(report);
        }
        String[] instrument = resolveInstrumentNameAndNo(anchor, param);
        report.setInstrumentName(instrument[0]);
        report.setReportName(instrument[0] + report.getReportName());
        report.setInstrumentNo(instrument[1]);
        report.setInstrumentNameAndNo(instrument[0] + instrument[1]);

        // measurement 装配（读面同源唯一入口）：配对零点记录查询面=已解析的零点记录（判定事实只在零点记录行上）
        ZeroCheckMeasurement zeroM = zero != null
                ? (ZeroCheckMeasurement) measurementOf(zero, pairedZeroRecordLookup(zero)) : null;
        SpanCheckMeasurement spanM = span != null
                ? (SpanCheckMeasurement) measurementOf(span, pairedZeroRecordLookup(zero)) : null;

        applyStandardGasCell(zero, span);
        if (zero != null) {
            report.setZeroStartTime(fmtTime(zero.getStartTime()));
            report.setZeroEndTime(fmtTime(zero.getEndTime() != null ? zero.getEndTime() : zero.getStartTime()));
            report.setZeroCalibrationResult(Boolean.TRUE.equals(zero.getIsPass()) ? "合格" : "不合格");
        }
        if (span != null) {
            report.setSpan80StartTime(fmtTime(span.getStartTime()));
            report.setSpan80EndTime(fmtTime(span.getEndTime() != null ? span.getEndTime() : span.getStartTime()));
            report.setSpanCalibrationResult(Boolean.TRUE.equals(span.getIsPass()) ? "合格" : "不合格");
        }
        report.setReportNote(buildZeroSpanReportRemark(zero, span));

        report.setKeyParameters(recordKeyParameterRows(zero, span));
        appendDeviceCoefficientRows(report.getKeyParameters(), zeroM, spanM);
        applyMachineValues(zeroM, spanM);
        applyZeroRowShape(zero, span, zeroM, spanM);
        applyReadingMinutes(zero, span, zeroM, spanM);

        return report;
    }

    /** 配对零点记录查询面：本报告内已由配对选择器装载的零点记录（id 相等才命中；未配对/已删如实 null，不另查库）。 */
    private static Function<Long, QcmRecord> pairedZeroRecordLookup(QcmRecord zero) {
        return id -> zero != null && zero.getId() != null && zero.getId().equals(id) ? zero : null;
    }

    /** 标气浓度格（受理定格钢瓶快照，SDK 头字段同一装配）：按零前跨后取第一条非 null 快照。 */
    private void applyStandardGasCell(QcmRecord zero, QcmRecord span) {
        SdkStandardGas gas = standardGasOfFirst(zero, span);
        SdkQuantity conc = gas != null ? gas.getConcentration() : null;
        report.setGasConcentration(displayText(conc));
        report.setGasConcentrationNum(machineNum(conc));
        report.setGasConcentrationUnit(conc != null ? conc.getUnitName() : null);
    }

    /**
     * 零点行形态判定（报告顺序规则的呈现面）：跨度记录带漂移公式时，零点行按配对事实呈现——
     * 人工录入显示录入值其余横杠、配对零点已删与只做跨度全横杠、先跨后零照常显示并注明未扣、
     * 正常配对注明所减零点值与来源（零点不合格必注明：零点行展示检查读数、实际减的是复测值，
     * 不注明读者复算对不上）。存量跨度（漂移公式为空）零点行沿现状、无说明。
     * 叙事从跨度 measurement 的配对零点组字段渲染（pairedZero*，冻结列唯一真相），不另查记录。
     * 须在 {@link #applyMachineValues} 之后执行：形态①的录入值直接落零点行机器值。
     */
    private void applyZeroRowShape(QcmRecord zero, QcmRecord span,
                                   ZeroCheckMeasurement zeroM, SpanCheckMeasurement spanM) {
        report.setZeroRowFromRecord(zero != null);
        if (span == null || spanM == null || spanM.getDriftFormula() == null) {
            return;
        }
        if (spanM.getPairedZeroSource() == SdkZeroDriftSource.MANUAL) {
            // 形态①人工录入：零点行时间两格/标准浓度/标定值与结论画横杠，显示值与漂移写录入值（机器值同源）；
            // 录入值快照与公式同写、必非空，缺失即数据破坏，同⑤硬抛可定位
            SdkQuantity entered = spanM.getPairedZeroDrift();
            if (entered == null) {
                throw new IllegalStateException("人工录入零点漂移的跨度记录缺少零点漂移快照: spanId=" + span.getId());
            }
            dashZeroRowPlaceholders();
            report.setZeroDisplayResponse(entered.display());
            report.setZeroDisplayResponseNum(entered.getValue());
            report.setZeroDisplayResponseUnit(entered.getUnitName());
            report.setZeroDriftResult(entered.display());
            report.setZeroDriftResultNum(entered.getValue());
            report.setZeroDriftResultUnit(entered.getUnitName());
            report.setSpanZeroNote("零点漂移为人工录入");
        } else if (zero == null && spanM.getPairedZeroRecordId() != null) {
            // 形态②配对零点已删：五格与结论全横杠（快照不回退另找零点）
            dashZeroRowPlaceholders();
            report.setSpanZeroNote("配对的零点记录已删除");
        } else if (zero == null) {
            // 形态③只做跨度：执行时未配到零点，漂移未减零点
            dashZeroRowPlaceholders();
            report.setSpanZeroNote("未配对零点记录，跨度漂移未减零点");
        } else if (zero.getStartTime() != null && span.getStartTime() != null
                && zero.getStartTime().isAfter(span.getStartTime())) {
            // 形态④先跨后零：零点行照常取零点记录，仅注明顺序
            report.setSpanZeroNote("先执行跨度后零点，跨度漂移未扣零点漂移");
        } else if (spanM.getDriftFormula() == SdkDriftFormula.SPAN_MINUS_ZERO) {
            // 形态⑤正常配对：所减零点值只认跨度快照（pairedZeroDrift 冻结量）——快照的意义就是零点记录
            // 被改/被删也不丢，保证「判定与报告是同一个数」；SPAN_MINUS_ZERO 必带快照，缺失即数据破坏，
            // 硬抛不重算（重算可能不是 composer 实际所减的数）。来源=零点记录 measurement 的复测适用门
            //（校准完成才有复测值），零点不合格（配对判定结论为 false）必注明。
            SdkQuantity snapshot = spanM.getPairedZeroDrift();
            if (snapshot == null) {
                throw new IllegalStateException("减过零点漂移的跨度记录缺少零点漂移快照: spanId=" + span.getId());
            }
            String source = zeroM != null && zeroM.getVerification() != null
                    ? "配对记录的校准后复测值" : "配对记录的检查读数";
            String note = "已减零点漂移 " + snapshot.display() + "（来源：" + source + "）";
            if (Boolean.FALSE.equals(spanM.getPairedZeroPass())) {
                note += "\n零点检查不合格";
            }
            report.setSpanZeroNote(note);
        } else {
            // SPAN_ONLY 跨度被报告按时间配到前零：跨度自身未配对、漂移未减零点，零点行照常显示
            report.setSpanZeroNote("未配对零点记录，跨度漂移未减零点");
        }
    }

    /**
     * 零点行占位：时间两格与结论置横杠（这三格直读模型字段）；标准浓度/显示值/标定值/漂移的横杠
     * 由 {@link #constructReportContent} 按占位形态落键——那几格是量格，不能把横杠写进模型字段。
     */
    private void dashZeroRowPlaceholders() {
        report.setZeroStartTime(PLACEHOLDER_DASH);
        report.setZeroEndTime(PLACEHOLDER_DASH);
        report.setZeroCalibrationResult(PLACEHOLDER_DASH);
    }

    /**
     * 关键参数表末尾追加设备系数行（R4：从 measurement 的 {@code SdkCoefficient} 渲染——修约量
     * 裸值（A 表系数不带单位）+ modified==false 时「（未修改）」，不可读侧量缺失统一占位横杠）。
     * 零点与跨度两条记录都有系数时行名加「零点·」「跨度·」前缀；多通道（如 NOx 的 NO/NOX）行名加通道前缀。
     */
    private void appendDeviceCoefficientRows(List<Map<String, Object>> rows,
                                             ZeroCheckMeasurement zeroM, SpanCheckMeasurement spanM) {
        List<SdkCoefficient> zeroCoeffs =
                zeroM != null ? zeroM.getCoefficients() : null;
        List<SdkCoefficient> spanCoeffs =
                spanM != null ? spanM.getCoefficients() : null;
        boolean hasZero = zeroCoeffs != null && !zeroCoeffs.isEmpty();
        boolean hasSpan = spanCoeffs != null && !spanCoeffs.isEmpty();
        if (!hasZero && !hasSpan) {
            return;
        }
        boolean bothSides = hasZero && hasSpan;
        if (hasZero) {
            appendCoeffChannelRows(rows, zeroCoeffs, bothSides ? "零点·" : "");
        }
        if (hasSpan) {
            appendCoeffChannelRows(rows, spanCoeffs, bothSides ? "跨度·" : "");
        }
    }

    private void appendCoeffChannelRows(List<Map<String, Object>> rows,
                                        List<SdkCoefficient> coeffs,
                                        String sidePrefix) {
        boolean multiChannel = coeffs.size() > 1;
        for (SdkCoefficient coeff : coeffs) {
            String channel = coeff.getChannel() != null ? coeff.getChannel().name() : "";
            String channelPrefix = multiChannel && !channel.isEmpty() ? channel + "·" : "";
            rows.add(deviceCoefficientValueRow(sidePrefix + channelPrefix + "校准前斜率", coeff.getBefore() != null ? coeff.getBefore().getSlope() : null));
            rows.add(deviceCoefficientValueRow(sidePrefix + channelPrefix + "校准前截距", coeff.getBefore() != null ? coeff.getBefore().getIntercept() : null));
            rows.add(deviceCoefficientValueRow(sidePrefix + channelPrefix + "校准后斜率", coeff.getAfter() != null ? coeff.getAfter().getSlope() : null,
                    coeff.getBefore() != null ? coeff.getBefore().getSlope() : null, coeff.isModified()));
            rows.add(deviceCoefficientValueRow(sidePrefix + channelPrefix + "校准后截距", coeff.getAfter() != null ? coeff.getAfter().getIntercept() : null,
                    coeff.getBefore() != null ? coeff.getBefore().getIntercept() : null, coeff.isModified()));
        }
    }

    /** 系数行沿关键参数行形状 {tName, tValue, tRange}；值=修约量裸值（A 表：系数按分析仪口径不带单位），无值统一占位横杠。 */
    private Map<String, Object> deviceCoefficientValueRow(String name, SdkQuantity value) {
        return deviceCoefficientValueRow(name, value, null, false);
    }

    /**
     * 校准后系数行：{@code modified==false}（按原值判定）→「数值（未修改）」——校准后系数与前值相同
     * 说明仪器系数未被改动，标注让读者不把同值误读成漏报；modified 只看结构位，参照值仅用于语义说明。
     */
    private Map<String, Object> deviceCoefficientValueRow(String name, SdkQuantity value,
                                                          SdkQuantity referenceValue, boolean modified) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("tName", name);
        if (value == null || value.getValue() == null) {
            row.put("tValue", PLACEHOLDER_DASH);
        } else {
            String text = bareValueText(value);
            if (!modified && referenceValue != null && referenceValue.getValue() != null) {
                text = text + "（未修改）";
            }
            row.put("tValue", text);
        }
        row.put("tRange", "");
        return row;
    }

    /**
     * 机器值落模型（与既有展示串赋值同源）：全部从 measurement 量派生——机器值 {@code _num}=量值、
     * 展示串=display()、单位键=量单位符号（量缺失空槽位单位按气种规则照常）。无记录的行与
     * 「不适用/无复测值」的标定值列按契约落空占位（机器值 null、单位照常）。
     */
    private void applyMachineValues(ZeroCheckMeasurement zeroM, SpanCheckMeasurement spanM) {
        String gasCode = report.getGasType();
        SdkQuantity zeroStd = zeroM != null ? zeroM.getStandardConcentration() : null;
        report.setZeroStandardConcentration(displayText(zeroStd));
        report.setZeroStandardConcentrationNum(machineNum(zeroStd));
        report.setZeroStandardConcentrationUnit(machineUnit(zeroStd, gasCode));
        SdkQuantity zeroReading = timedValue(zeroM != null ? zeroM.getReading() : null);
        report.setZeroDisplayResponse(displayText(zeroReading));
        report.setZeroDisplayResponseNum(machineNum(zeroReading));
        report.setZeroDisplayResponseUnit(machineUnit(zeroReading, gasCode));
        SdkQuantity zeroCal = timedValue(zeroM != null ? zeroM.getVerification() : null);
        report.setZeroCalibrationResponse(displayText(zeroCal));
        report.setZeroCalibrationResponseNum(machineNum(zeroCal));
        report.setZeroCalibrationResponseUnit(machineUnit(zeroCal, gasCode));
        SdkQuantity zeroDrift = zeroM != null ? zeroM.getZeroDrift() : null;
        report.setZeroDriftResult(displayText(zeroDrift));
        report.setZeroDriftResultNum(machineNum(zeroDrift));
        report.setZeroDriftResultUnit(machineUnit(zeroDrift, gasCode));

        SdkQuantity spanStd = spanM != null ? spanM.getStandardConcentration() : null;
        report.setSpan80StandardConcentration(displayText(spanStd));
        report.setSpan80StandardConcentrationNum(machineNum(spanStd));
        report.setSpan80StandardConcentrationUnit(machineUnit(spanStd, gasCode));
        SdkQuantity spanReading = timedValue(spanM != null ? spanM.getReading() : null);
        report.setSpan80DisplayResponse(displayText(spanReading));
        report.setSpan80DisplayResponseNum(machineNum(spanReading));
        report.setSpan80DisplayResponseUnit(machineUnit(spanReading, gasCode));
        SdkQuantity spanCal = timedValue(spanM != null ? spanM.getVerification() : null);
        report.setSpan80CalibrationResponse(displayText(spanCal));
        report.setSpan80CalibrationResponseNum(machineNum(spanCal));
        report.setSpan80CalibrationResponseUnit(machineUnit(spanCal, gasCode));
        SdkQuantity spanDrift = spanM != null ? spanM.getSpanDrift() : null;
        report.setSpan80DriftResult(displayText(spanDrift));
        report.setSpan80DriftResultNum(machineNum(spanDrift));
        report.setSpan80DriftResultUnit(machineUnitPercent(spanDrift));
    }

    /** 带时刻读数槽位 → 量（整槽 null 如实 null）。 */
    private static SdkQuantity timedValue(SdkTimedQuantity timed) {
        return timed != null ? timed.getValue() : null;
    }

    private String fmtTime(Instant d) {
        return fmtReportTime(d);
    }

    /**
     * 取值分钟与超时说明的定格：分钟读 measurement 读数/复测槽位（存量缺键 = null → 报告键落 null）；
     * 超时说明行判据=measurement 稳定度结局（复测行=复测轨迹），等待秒数取受理定格快照的时长覆盖。
     */
    private void applyReadingMinutes(QcmRecord zero, QcmRecord span,
                                     ZeroCheckMeasurement zeroM, SpanCheckMeasurement spanM) {
        // 字段初值为不可变空表（无记录实例沿用），进入解析即换可变表承载超时说明行
        timeoutRemarkLines = new ArrayList<>();
        if (zero != null) {
            zeroDisplayMinute = slotMinute(zeroM != null ? zeroM.getReading() : null);
            zeroCalibrationMinute = slotMinute(zeroM != null ? zeroM.getVerification() : null);
            timeoutRemarkLines.addAll(zeroSpanTimeoutRemarkLines(zero, "零点",
                    zeroM != null ? zeroM.getStability() : null, zeroDisplayMinute,
                    zeroM != null ? zeroM.getVerificationStability() : null, zeroCalibrationMinute));
        }
        if (span != null) {
            span80DisplayMinute = slotMinute(spanM != null ? spanM.getReading() : null);
            span80CalibrationMinute = slotMinute(spanM != null ? spanM.getVerification() : null);
            timeoutRemarkLines.addAll(zeroSpanTimeoutRemarkLines(span, "跨度",
                    spanM != null ? spanM.getStability() : null, span80DisplayMinute,
                    spanM != null ? spanM.getVerificationStability() : null, span80CalibrationMinute));
        }
    }

    /** 槽位分钟（无槽位/存量缺键 null）。 */
    private static Instant slotMinute(SdkTimedQuantity timed) {
        return timed != null ? timed.getMinute() : null;
    }

    /** 分钟键落 JSON：无分钟落 null（键恒在）；有分钟经 formatMinuteOffset 产出带偏移串。 */
    private static String minuteOffsetOrNull(Instant minute) {
        return minute != null ? formatMinuteOffset(minute) : null;
    }

    /**
     * 组装报表数据
     * return reportContent 对应到数据库字段 report_content
     */
    @Override
    public Map<String, Object> constructReportContent() {

        Map<String, Object> reportContent = new HashMap<>();

        // 标题
        reportContent.put("title", report.getReportName());
        reportContent.put("component", report.getComponent());
        reportContent.put("report_display_type", report.getReportDisplayType());
        reportContent.put("gas_type", report.getGasType());

        Map<String, Object> instrumentInfo = new HashMap<>();
        // 设备名称及编号
        instrumentInfo.put("instrument_name_and_no", report.getInstrumentNameAndNo());
        instrumentInfo.put("instrument_name", report.getInstrumentName());
        instrumentInfo.put("instrument_no", report.getInstrumentNo());
        // 校准日期
        LocalDate reportDate = report.getReportDate();
        instrumentInfo.put("report_date", reportDate != null ? reportDate.toString() : "");
        // 标气来源及编号
        instrumentInfo.put("gas_source_and_no", report.getGasSourceAndNo());
        instrumentInfo.put("gas_source", report.getGasSource());
        instrumentInfo.put("gas_no", report.getGasNo());
        // 标气浓度
        instrumentInfo.put("gas_concentration", report.getGasConcentration());
        instrumentInfo.put("gas_concentration_num", report.getGasConcentrationNum());
        instrumentInfo.put("gas_concentration_unit", report.getGasConcentrationUnit());
        boolean hasSpan = report.getSpan80StartTime() != null && !report.getSpan80StartTime().trim().isEmpty();
        boolean passOverall = true;
        if (report.isZeroRowFromRecord()) {
            // 合格章只计有结论的一侧：零点行占位形态（人工录入/已删/只做跨度）不参与 overall
            passOverall &= "合格".equals(report.getZeroCalibrationResult());
        }
        if (hasSpan) {
            passOverall &= "合格".equals(report.getSpanCalibrationResult());
        }
        instrumentInfo.put("qc_stamp", passOverall ? "pass" : "fail");
        reportContent.put("instrument_info", instrumentInfo);
        // 零点和跨度结果
        List<Map<String, Object>> calibrationPoints = new ArrayList<>();
        // 零点行占位形态（人工录入/已删/只做跨度）：无真实零点记录且带新公式说明；存量单边报告说明为空、沿现状空串
        final boolean zeroPlaceholder = !report.isZeroRowFromRecord() && !report.getSpanZeroNote().isEmpty();
        calibrationPoints.add(
                new LinkedHashMap<String, Object>() {{
                    put("point_name", "零点");
                    put("start_time", report.getZeroStartTime());
                    put("end_time", report.getZeroEndTime());
                    put("standard_concentration", zeroPlaceholder ? PLACEHOLDER_DASH
                            : report.getZeroStandardConcentration());
                    put("standard_concentration_num", report.getZeroStandardConcentrationNum());
                    put("standard_concentration_unit", report.getZeroStandardConcentrationUnit());
                    put("display_value", zeroPlaceholder && report.getZeroDisplayResponseNum() == null ? PLACEHOLDER_DASH
                            : report.getZeroDisplayResponse());
                    put("display_value_num", report.getZeroDisplayResponseNum());
                    put("display_value_unit", report.getZeroDisplayResponseUnit());
                    put("calibration_value", zeroPlaceholder ? PLACEHOLDER_DASH
                            : report.getZeroCalibrationResponse());
                    put("calibration_value_num", zeroPlaceholder ? null : report.getZeroCalibrationResponseNum());
                    put("calibration_value_unit", report.getZeroCalibrationResponseUnit());
                    // 取值分钟键（与读数成对可追溯）：无复测/存量记录落 null，键恒在
                    put("display_value_minute", minuteOffsetOrNull(zeroDisplayMinute));
                    put("calibration_value_minute", minuteOffsetOrNull(zeroCalibrationMinute));
                }}
        );
        calibrationPoints.add(
                new LinkedHashMap<String, Object>() {{
                    put("point_name", "满量程的80%");
                    put("start_time", report.getSpan80StartTime());
                    put("end_time", report.getSpan80EndTime());
                    put("standard_concentration", report.getSpan80StandardConcentration());
                    put("standard_concentration_num", report.getSpan80StandardConcentrationNum());
                    put("standard_concentration_unit", report.getSpan80StandardConcentrationUnit());
                    put("display_value", report.getSpan80DisplayResponse());
                    put("display_value_num", report.getSpan80DisplayResponseNum());
                    put("display_value_unit", report.getSpan80DisplayResponseUnit());
                    put("calibration_value", report.getSpan80CalibrationResponse());
                    put("calibration_value_num", report.getSpan80CalibrationResponseNum());
                    put("calibration_value_unit", report.getSpan80CalibrationResponseUnit());
                    put("display_value_minute", minuteOffsetOrNull(span80DisplayMinute));
                    put("calibration_value_minute", minuteOffsetOrNull(span80CalibrationMinute));
                }}
        );
        reportContent.put("calibration_points", calibrationPoints);
        // 满量程（R5 冻结列）：完成时冻结的 fullScale 列成量；存量无冻结回落展示常量（历史口径，注释保留）
        SdkQuantity fullScaleQuantity = MeasurementAssembler.fullScaleQuantityOf(anchorRecord);
        String fullSpan;
        ReportValue fullSpanMachine;
        if (fullScaleQuantity != null) {
            fullSpan = fullScaleQuantity.display();
            fullSpanMachine = ReportValue.of(fullScaleQuantity);
        } else {
            fullSpan = isCoReportGas(report.getGasType()) ? FULL_SPAN_CO : FULL_SPAN;
            fullSpanMachine = isCoReportGas(report.getGasType())
                    ? ReportValue.concentration(50, "ppm") : ReportValue.concentration(500, "ppb");
        }
        reportContent.put("full_span", fullSpan);
        putMachineValue(reportContent, "full_span", fullSpanMachine);
        reportContent.put("zero_drift_result", zeroPlaceholder && report.getZeroDriftResultNum() == null
                ? PLACEHOLDER_DASH : report.getZeroDriftResult());
        reportContent.put("zero_drift_result_num", report.getZeroDriftResultNum());
        reportContent.put("zero_drift_result_unit", report.getZeroDriftResultUnit());
        reportContent.put("span_80_drift_result", report.getSpan80DriftResult());
        reportContent.put("span_80_drift_result_num", report.getSpan80DriftResultNum());
        reportContent.put("span_80_drift_result_unit", report.getSpan80DriftResultUnit());
        reportContent.put("key_parameters", report.getKeyParameters());
        reportContent.put("span_calibration_result", report.getSpanCalibrationResult());
        reportContent.put("zero_calibration_result", report.getZeroCalibrationResult());
        // 备注只在末尾追加超时取值说明行，既有内容（不通过原因汇总）原样保留
        reportContent.put("remark", appendRemarkLines(report.getReportNote(), timeoutRemarkLines));
        reportContent.put("span_zero_note", report.getSpanZeroNote());
        reportContent.put("filer", report.getFiler() != null ? report.getFiler() : "");
        reportContent.put("reviewer", report.getReviewer() != null ? report.getReviewer() : "");

        return reportContent;
    }
}
