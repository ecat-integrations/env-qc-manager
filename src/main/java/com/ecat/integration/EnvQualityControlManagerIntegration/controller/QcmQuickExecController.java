package com.ecat.integration.EnvQualityControlManagerIntegration.controller;

import com.ruoyi.common.core.controller.BaseController;
import com.ecat.integration.EnvQualityControlManagerIntegration.domain.QcmQuickPreset;
import com.ecat.integration.EnvQualityControlManagerIntegration.service.IQcmQuickPresetService;
import com.ruoyi.common.core.domain.AjaxResult;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.List;

/**
 * 快捷一次性质控 REST：预设列表/维护 + 按预设一键发起。
 *
 * <p>发起受理回执与 {@code /quality_control/plan/run/{id}} 同形（status/batchId/recordIds/failureReason）；
 * 执行器忙时编排器已落 FAILED 留痕并回 EXECUTOR_BUSY_CONFLICT，前端据此提示。
 *
 * @author coffee
 */
@RestController
@RequestMapping("/quality_control/quick")
@RequiredArgsConstructor
public class QcmQuickExecController extends BaseController {

    private final IQcmQuickPresetService presetService;

    @PreAuthorize("@ss.hasPermi('quality_control:quick:list')")
    @GetMapping("/presets")
    public AjaxResult list(@RequestParam(value = "enabledOnly", required = false, defaultValue = "false") boolean enabledOnly) {
        return success(presetService.selectAll(enabledOnly));
    }

    @PreAuthorize("@ss.hasPermi('quality_control:quick:list')")
    @GetMapping("/presets/{id}")
    public AjaxResult get(@PathVariable Long id) {
        return success(presetService.selectById(id));
    }

    @PreAuthorize("@ss.hasPermi('quality_control:quick:edit')")
    @PostMapping("/presets")
    public AjaxResult create(@RequestBody QcmQuickPreset preset) {
        try {
            return success(Collections.singletonMap("id", presetService.create(preset, getUsername())));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return error(e.getMessage());
        }
    }

    @PreAuthorize("@ss.hasPermi('quality_control:quick:edit')")
    @PutMapping("/presets")
    public AjaxResult update(@RequestBody QcmQuickPreset preset) {
        try {
            presetService.update(preset, getUsername());
            return success();
        } catch (IllegalArgumentException | IllegalStateException e) {
            return error(e.getMessage());
        }
    }

    @PreAuthorize("@ss.hasPermi('quality_control:quick:edit')")
    @DeleteMapping("/presets/{id}")
    public AjaxResult delete(@PathVariable Long id) {
        presetService.deleteById(id);
        return success();
    }

    /** 一键发起：{presetId, instruments?}（多仪器类型必选 1~4 台；单参数类型忽略 instruments） */
    @PreAuthorize("@ss.hasPermi('quality_control:quick:run')")
    @PostMapping("/execute")
    public AjaxResult execute(@RequestBody Map<String, Object> body) {
        Object presetIdObj = body.get("presetId");
        if (!(presetIdObj instanceof Number)) {
            return error("presetId 必填");
        }
        List<String> instruments = new ArrayList<>();
        if (body.get("instruments") instanceof List) {
            for (Object o : (List<?>) body.get("instruments")) {
                instruments.add(String.valueOf(o));
            }
        }
        try {
            return success(presetService.execute(((Number) presetIdObj).longValue(), instruments, getUsername()));
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
    }
}
