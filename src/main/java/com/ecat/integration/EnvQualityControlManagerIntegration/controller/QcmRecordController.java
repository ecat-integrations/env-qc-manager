package com.ecat.integration.EnvQualityControlManagerIntegration.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.common.exception.ServiceException;
import com.ecat.core.EcatCore;
import com.ecat.integration.EnvQualityControlManagerIntegration.api.SdkMeasurement;
import com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto.QcmRecordExportVo;
import com.ecat.integration.EnvQualityControlManagerIntegration.controller.dto.RecordStopDto;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmRecord;
import com.ecat.integration.EnvQualityControlManagerIntegration.mapper.QcmRecordPointMapper;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmRecordService;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.MeasurementAssembler;
import com.ecat.integration.EnvQualityControlManagerIntegration.tasks.ReportGenerator;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.ExecutionStatusEnum;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.JsonUtils;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.PagedExportSupport;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QcLiveProcessPayload;
import com.ecat.integration.EnvQualityControlManagerIntegration.util.QualityControlExecutionPhasePayload;
import com.github.pagehelper.PageHelper;
import com.ruoyi.common.utils.poi.ExcelUtil;
import com.ruoyi.common.core.page.TableDataInfo;
import org.springframework.validation.annotation.Validated;

/**
 * 质控记录Controller
 *
 * <p><b>按 id 操作的归属校验说明（G-SEC-4 评估留档）</b>：本系统按单站单租户部署模型设计
 * （一个站点一套 ruoyi + qcm 实例，全站共享同一质控数据域），质控记录不存在跨租户归属维度。
 * 因此按 id 的操作不做归属过滤，id 越权面 = 已登录用户；由 {@code @PreAuthorize}
 * 的功能权限分层（quality_control:records:*）覆盖「谁能操作记录」，即访问控制的边界在功能权限而非数据行归属。
 * 若未来演进为多租户部署，需在此层补充租户归属校验。</p>
 *
 * @author caohongbo
 * @date 2025-05-26
 */
@RestController
@RequestMapping("/quality_control/records")
public class QcmRecordController extends BaseController
{
    @Autowired
    protected IQcmRecordService qcmRecordService;

    @Autowired
    private QcmRecordPointMapper pointMapper;

    @Autowired
    private EcatCore core;

    /**
     * 导出聚合行数硬上限：导出 VO 为轻量 12 列（execution_log/record_snapshot 大字段已丢），
     * 云端库实测 VO 列集均值约 118B、Java 物化约 0.6KB/行，20 万行约 120MB——
     * 与 env-data-manager 报警导出（0.7KB/行 × 20 万 = 133MB）同量级。
     */
    static final int MAX_EXPORT_ROWS = 200_000;

    /**
     * 查询质控记录列表
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:list')")
    @GetMapping("/list")
    public TableDataInfo list(QcmRecord query)
    {
        // params[key] 查询绑定绕过 setParams（Spring 自动生长 Map），时间窗须在此显式解析
        query.resolveQueryWindows();
        startPage();
        List<QcmRecord> list = qcmRecordService.selectQcmRecordList(query);
        return getDataTable(list);
    }

    /**
     * 导出质控记录列表（AC-C7：分批取数。记录表含 execution_log 大字段，逐页加载后即时转轻量 VO，
     * 任一时刻内存仅持一页原始记录 + 全量 VO，替代旧「单条 SQL 全表载入」）
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:export')")
    @Log(title = "质控记录", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, QcmRecord query)
    {
        // 与 list 同一筛选口径（导出跟随当前查询条件）
        query.resolveQueryWindows();
        requireExportTimeWindow(query);
        List<QcmRecordExportVo> vos = loadExportRows(query);
        writeExcel(response, vos);
    }

    /**
     * 导出时间窗必填防呆（与 env-data-manager 导出守卫同口径）：mapper 时间条件双填才拼，
     * 缺起止即无界全表查询。records 查询有 start_time/end_time 两个时间维度，任一维度起止双填
     * 即视为已指定数据时间范围（前端 records 页 daterange 走 start_time 窗提交）。
     */
    private void requireExportTimeWindow(QcmRecord query)
    {
        boolean startWindow = query.getBeginStartTime() != null && query.getEndStartTime() != null;
        boolean endWindow = query.getBeginEndTime() != null && query.getEndEndTime() != null;
        if (!startWindow && !endWindow) {
            throw new ServiceException("导出必须指定数据时间范围（起止时间）");
        }
    }

    /**
     * 分页循环拉全量（500 行/页，count 仅首页执行）。VO 与记录 1:1，页大小判定不受影响。
     * 独立方法便于单测 mock service 验证分批查询次数。
     */
    List<QcmRecordExportVo> loadExportRows(QcmRecord query)
    {
        return PagedExportSupport.loadAll(MAX_EXPORT_ROWS, (pageNum, pageSize) -> {
            PageHelper.startPage(pageNum, pageSize, pageNum == 1);
            try {
                // 实体 Instant 列在 VO 预格式化为 String（ecat 平台时区），列集与旧导出一致
                return QcmRecordExportVo.fromList(qcmRecordService.selectQcmRecordList(query));
            } finally {
                PageHelper.clearPage();
            }
        });
    }

    /** Excel 写出独立钩子：单测覆写为空操作，绕开对真实 HttpServletResponse 的依赖。 */
    protected void writeExcel(HttpServletResponse response, List<QcmRecordExportVo> vos)
    {
        ExcelUtil<QcmRecordExportVo> util = new ExcelUtil<QcmRecordExportVo>(QcmRecordExportVo.class);
        util.exportExcel(response, vos, "质控记录数据");
    }

    /**
     * 获取质控记录详细信息。响应在既有 {code,msg,data:记录} 之外新增顶层 measurement 信封
     * （设计稿 §1.4：{type, data} 信封，api 类零 JSON 注解，由控制器装配）——type 为
     * measurement 分型类名、data 为该分型的结构化读出；失败/运行中/历史遗留行两键如实 null。
     * data 内记录字段集不变（前端/远端既有消费零影响）。measurement 用原值记录经
     * {@link MeasurementAssembler#assembleFromRecord} 轻量装配（detail 读出的 execution_log
     * 已按展示口径塑形，不能作为量装配源）。
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        // 详情弹窗族读出专走 detail 方法：execution_log 浓度指标读出修约（SDK/报告链的原值契约不受影响）
        AjaxResult result = success(qcmRecordService.selectQcmRecordDetailById(id));
        result.put("measurement", measurementEnvelope(qcmRecordService.selectQcmRecordById(id)));
        return result;
    }

    /** measurement 信封装配：与 SDK 同一 {@code assembleFromRecord} 装配路径（组装/词汇换算不在此二写），
     *  配对零点记录查询面同样传入（跨度行 pairedZeroPass 与 SDK 同源）。 */
    private Map<String, Object> measurementEnvelope(QcmRecord rawRecord)
    {
        SdkMeasurement measurement = MeasurementAssembler.assembleFromRecord(
                rawRecord, rawRecord == null ? null : pointMapper.selectByRecordId(rawRecord.getId()),
                qcmRecordService::selectQcmRecordById);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("type", measurement == null ? null : measurement.getClass().getSimpleName());
        envelope.put("data", measurement);
        return envelope;
    }

    /**
     * 单条成功质控记录的「质控结果」预览数据（与定时任务报表生成器同源 {@link ReportGenerator#buildSingleRecordPreviewPayload}）。
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:query')")
    @GetMapping(value = "/{id}/report_preview")
    public AjaxResult reportPreview(@PathVariable("id") Long id)
    {
        QcmRecord r = qcmRecordService.selectQcmRecordById(id);
        if (r == null) {
            return error("记录不存在");
        }
        if (r.getExecutionStatus() == null || r.getExecutionStatus().intValue() != ExecutionStatusEnum.SUCCESS.getCode().intValue()) {
            return error("仅成功结束的记录可查看质控结果");
        }
        try {
            return success(ReportGenerator.buildSingleRecordPreviewPayload(core, r, qcmRecordService::selectQcmRecordById));
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.trim().isEmpty()) {
                msg = e.getClass().getSimpleName();
            }
            return error("生成质控结果预览失败：" + msg);
        }
    }

    /**
     * 单条质控记录执行阶段视图：运行中合并编排器实时阶段；已结束则使用 execution_log 中持久化的 {@code qcPhaseTimelines}。
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:query')")
    @GetMapping(value = "/{id}/execution_phases")
    public AjaxResult executionPhases(@PathVariable("id") Long id)
    {
        QcmRecord r = qcmRecordService.selectQcmRecordById(id);
        if (r == null) {
            return error("记录不存在");
        }
        return success(QualityControlExecutionPhasePayload.build(core, r));
    }

    /**
     * 质控记录「过程展示」解析（详情弹窗 tabs 批 C）：record → 分析仪（uniqueId/name/sn）+
     * 全参数实时快照 + 秒级历史曲线（仅执行中）+ 目标浓度辅助线。数据源全量走 ADM 数据 SDK
     * （{@code QcLiveProcessPayload}，与 ADM 网页历史/实时同数同口径）。无状态纯读，
     * 执行中轮询与已完成回放共用。权限沿用详情族 records:query（与 getInfo/executionPhases 同层——弹窗内只读视图）。
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:query')")
    @GetMapping(value = "/{id}/live_process")
    public AjaxResult liveProcess(@PathVariable("id") Long id)
    {
        QcmRecord r = qcmRecordService.selectQcmRecordById(id);
        if (r == null) {
            return error("记录不存在");
        }
        // 目标浓度线回落链全程自足（standardValue→execution_log params→受理快照），不反查计划表：
        // 计划可删除而记录存续（快照自足设计），反查 live 计划既会因悬空 planId 抛错，
        // 也会在计划事后被编辑时画错线（快照才是受理时实际执行参数）
        return success(QcLiveProcessPayload.build(core, r));
    }

    /**
     * 下载与 {@link #reportPreview(Long)} 同源的质控结果 JSON（便于留档或二次处理）。
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:query')")
    @PostMapping(value = "/{id}/report_export")
    public void reportExport(@PathVariable("id") Long id, HttpServletResponse response) throws IOException
    {
        QcmRecord r = qcmRecordService.selectQcmRecordById(id);
        if (r == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("记录不存在");
            return;
        }
        if (r.getExecutionStatus() == null || r.getExecutionStatus().intValue() != ExecutionStatusEnum.SUCCESS.getCode().intValue()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("仅成功结束的记录可导出质控结果");
            return;
        }
        Map<String, Object> payload;
        try {
            payload = ReportGenerator.buildSingleRecordPreviewPayload(core, r, qcmRecordService::selectQcmRecordById);
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("导出失败：" + e.getMessage());
            return;
        }
        byte[] bytes = JsonUtils.toJsonString(payload).getBytes(StandardCharsets.UTF_8);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"qc_report_" + id + ".json\"");
        response.getOutputStream().write(bytes);
    }

    /**
     * 新增质控记录
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:add')")
    @Log(title = "质控记录", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody QcmRecord record)
    {
        record.setExecutionStatus(ExecutionStatusEnum.WAITING.getCode().intValue());
        record.setCreatedBy(getUsername());
        if (record.getUpdatedBy() == null) {
            record.setUpdatedBy(record.getCreatedBy());
        }
        return toAjax(qcmRecordService.insertQcmRecord(record));
    }

    /**
     * 修改质控记录
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:edit')")
    @Log(title = "质控记录", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody QcmRecord record)
    {
        record.setUpdatedBy(getUsername());
        return toAjax(qcmRecordService.updateQcmRecord(record));
    }

     /**
     * 中止质控记录
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:stop')")
    @Log(title = "质控记录", businessType = BusinessType.UPDATE)
    @PutMapping("/stop")
    public Map<String, Object> stop(@Validated @RequestBody RecordStopDto data)
    {
        return qcmRecordService.stopQcmRecord(data.getId());
    }

    /**
     * 删除质控记录
     */
    @PreAuthorize("@ss.hasPermi('quality_control:records:remove')")
    @Log(title = "质控记录", businessType = BusinessType.DELETE)
	@DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable Long[] ids)
    {
        return toAjax(qcmRecordService.deleteQcmRecordByIds(ids));
    }
}
