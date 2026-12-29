package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 人工核查页提交反馈守卫：vue-modules 无 JS 单测框架，按源码断言锁住两处行为承载点——
 * ①业务拒绝与网络错误分开提示（ruoyi 响应拦截器对两者都已弹窗：拒绝=后端原因、
 * 网络异常=连接异常文案，页面固定补弹「网络请求失败」会让操作员把后端拒绝误判成断网）；
 * ②提交失败保留已填内容，只有受理成功才复位表单（此前 finally 无条件清空，
 * 改一个参数须全部重填）。
 *
 * @author coffee
 */
class FrontendAuditFormGuardTest {

    private static final String AUDIT_PAGE =
            "src/main/resources/vue-modules/quality-control-manager/views/quality_control/custom/audit_span_check.vue";

    private static String readAuditPage() throws IOException {
        Path path = Paths.get(AUDIT_PAGE);
        assertTrue(Files.isRegularFile(path), "源文件应存在（测试须在模块根目录运行）: " + path.toAbsolutePath());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    /** startCheck 函数体窗口（从声明到顶层闭合）。 */
    private static String startCheckBody(String vue) {
        int start = vue.indexOf("const startCheck");
        assertTrue(start >= 0, "startCheck 函数应存在");
        int end = vue.indexOf("\n};", start);
        assertTrue(end > start, "startCheck 函数体应有闭合");
        return vue.substring(start, end);
    }

    @Test
    void startCheck_neverShowsFixedNetworkFailureToast() throws Exception {
        String vue = readAuditPage();
        assertFalse(vue.contains("网络请求失败"),
                "页面不得固定补弹「网络请求失败」——业务拒绝与网络错误的提示都由响应拦截器给出，"
                        + "页面再弹固定文案会把后端拒绝误报成断网");
    }

    @Test
    void startCheck_resetsFormOnlyAfterAccepted() throws Exception {
        String body = startCheckBody(readAuditPage());
        // 受理成功分支（response.code===200 且 data 为真）内调用统一的受理后复位函数
        int successBranch = body.indexOf("if (response.data)");
        assertTrue(successBranch >= 0, "受理成功分支应存在");
        int successBranchEnd = body.indexOf("} else", successBranch);
        assertTrue(successBranchEnd > successBranch, "受理成功分支应有闭合");
        assertTrue(body.substring(successBranch, successBranchEnd).contains("resetAfterAccepted()"),
                "受理成功才调用复位（resetAfterAccepted）");
        assertEquals(1, countOccurrences(body, "resetAfterAccepted()"),
                "复位调用只出现在受理成功分支一处");
        // finally 只负责关加载遮罩，不得动表单
        int finallyIdx = body.indexOf("} finally {");
        assertTrue(finallyIdx >= 0, "finally 块应存在");
        int finallyEnd = body.indexOf("\n  }", finallyIdx);
        assertTrue(finallyEnd > finallyIdx, "finally 块应有闭合");
        String finallyBody = body.substring(finallyIdx, finallyEnd);
        assertFalse(finallyBody.contains("resetFields"), "失败路径不得清空表单（此前 finally 无条件 resetFields）");
        assertFalse(finallyBody.contains("showPreview.value = false"), "失败路径不得收起预览（已填内容保留）");
    }

    @Test
    void startCheck_catchDoesNotToastAgain() throws Exception {
        String body = startCheckBody(readAuditPage());
        int catchIdx = body.indexOf("} catch (error) {");
        assertTrue(catchIdx >= 0, "catch 块应存在");
        int catchEnd = body.indexOf("} finally {", catchIdx);
        assertTrue(catchEnd > catchIdx, "catch 块应有闭合");
        assertFalse(body.substring(catchIdx, catchEnd).contains("ElMessage"),
                "catch 不再叠加弹窗（拦截器已按业务拒绝/网络异常分别给出准确文案）");
    }

    /** 复位函数承载成功路径的收尾：清表单并收起预览（与手动重置同语义）。 */
    @Test
    void resetAfterAccepted_definedAndClearsFormAndPreview() throws Exception {
        String vue = readAuditPage();
        int defIdx = vue.indexOf("const resetAfterAccepted = () => {");
        assertTrue(defIdx >= 0, "受理后复位函数应定义");
        int defEnd = vue.indexOf("\n};", defIdx);
        assertTrue(defEnd > defIdx, "复位函数体应有闭合");
        String fn = vue.substring(defIdx, defEnd);
        assertTrue(fn.contains("resetFields()"), "复位须清空表单字段");
        assertTrue(fn.contains("showPreview.value = false"), "复位须收起预览");
        assertTrue(Pattern.compile("resetAfterAccepted\\(\\);").matcher(vue).find(), "复位函数须被调用");
    }

    /**
     * 标气入口选项整面删除（5.x 编排器固定走跨度口，选项自 2026-05-14 起无任何效果）：
     * 页面只留一行提示「标气请接到分析仪跨度口」；表单数据/规则/选项/预览项不得残留死键。
     */
    @Test
    void auditPage_stdGasInPortOptionRemoved_hintLinePresent() throws Exception {
        String vue = readAuditPage();
        assertFalse(vue.contains("stdGasInPortName"), "标气入口键已删，页面不得残留（含表单数据/规则/选项/预览）");
        assertFalse(vue.contains("采样口"), "采样口选项已删（「跨度口/采样口」选择语义整体退场，只留接线提示）");
        assertFalse(vue.contains("el-radio-group"), "单选组件已删");
        assertTrue(vue.contains("标气请接到分析仪跨度口"), "须保留一行跨度口接线提示");
    }

    /** 记录详情弹窗的标气入口登记项与翻译表一并清（键从未落库，纯死代码）。 */
    @Test
    void detailDialog_stdGasInPortEntriesRemoved() throws Exception {
        Path dialog = Paths.get(
                "src/main/resources/vue-modules/quality-control-manager/views/quality_control/records/components/ExecutionLogDetailDialog.vue");
        assertTrue(Files.isRegularFile(dialog), "详情弹窗源文件应存在");
        String detail = new String(Files.readAllBytes(dialog), StandardCharsets.UTF_8);
        assertFalse(detail.contains("stdGasInPortName"), "详情弹窗不得再登记标气入口键");
        assertFalse(detail.contains("STD_GAS_PORT_TEXTS"), "标气入口翻译表已删（无消费方）");
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }
}
