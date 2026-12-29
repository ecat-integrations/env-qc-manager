package com.ecat.integration.EnvQualityControlManagerIntegration.util;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 过程回放浓度修约的打包降级防线：打包链会把 <code>**</code> 指数降级为 Math.pow（对实参
 * ToNumber），BigInt 实参当场抛 "Cannot convert a BigInt value to a number"，整张回放表崩
 * （bug-record-20261228-131339；构建产物实证 Math.pow(10n,BigInt(t-A))）。
 *
 * <p>本测试按打包器的改写形态复现原报错：把源码中该表达式按产物同一形态改写后在 node 里
 * 真执行——修约须仍出正确结果。源码直跑 node 不经转译不会红（<code>**</code> 在 node 原生
 * 可用），故必须以产物同形态改写后执行才复现线上失败模式。</p>
 *
 * @author coffee
 */
class FrontendConcentrationRoundingNodeTest {

    private static final Path ROUNDING_SOURCE = Paths.get(
            "src/main/resources/vue-modules/quality-control-manager/views/quality_control/records/components/concentrationRounding.js");

    /** node 可执行：frontend-maven-plugin 解包目录优先，缺了退 PATH；都没有显式跳过（可见）。 */
    private static Path resolveNode() {
        Path pluginNode = Paths.get("target/node/node");
        if (Files.isRegularFile(pluginNode)) {
            return pluginNode;
        }
        Path onPath = Paths.get("node").toAbsolutePath();
        return Files.isRegularFile(onPath) ? onPath : null;
    }

    @Test
    void rounding_survivesExponentToMathPowBundleRewrite() throws Exception {
        Path node = resolveNode();
        Assumptions.assumeTrue(node != null, "无可用 node（target/node 与 PATH 均缺），跳过执行级验证");
        String source = new String(Files.readAllBytes(ROUNDING_SOURCE), StandardCharsets.UTF_8);

        // 按构建产物实证的改写形态模拟打包器：** → Math.pow(…)
        String transpiled = source.replace(
                "10n ** BigInt(scale - decimals)",
                "Math.pow(10n, BigInt(scale - decimals))");

        // ADM 3 位 > 面板 2 位 = 原报错场景（roundMagnitude 实际执行）：须出正确修约结果
        String result = runNode(node, transpiled, "15.123", 2);
        assertEquals("RESULT_OK 15.12", result,
                "打包降级形态（** → Math.pow）下修约必须仍正确；"
                        + "若源码用 ** 指数，此处报 Cannot convert a BigInt value to a number（线上原报错）");
    }

    @Test
    void rounding_sourceHasNoExponentOperator() throws Exception {
        // 静态防线：本模块禁止 ** 指数（打包会被降级为 Math.pow 破坏 BigInt）；注释行除外
        for (String line : Files.readAllLines(ROUNDING_SOURCE, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("*") || trimmed.startsWith("/*") || trimmed.startsWith("//")) {
                continue;
            }
            assertFalse(line.contains("**"), "模块源码禁用 ** 指数（打包降级破坏 BigInt）: " + line.trim());
        }
    }

    /** node 执行一次性驱动脚本：import 被测模块 → 按给定参数修约 → 结果经 stdout 回传。 */
    private static String runNode(Path node, String moduleSource, String value, int decimals)
            throws IOException, InterruptedException {
        Path dir = Files.createTempDirectory("qcm-rounding");
        Path moduleFile = dir.resolve("rounding-under-test.mjs");
        Files.write(moduleFile, moduleSource.getBytes(StandardCharsets.UTF_8));
        Path driver = dir.resolve("driver.mjs");
        String script = "import { roundDecimalString } from " + quote(moduleFile.toAbsolutePath().toString()) + ";\n"
                + "const out = roundDecimalString(" + quote(value) + ", " + decimals + ", 'HALF_EVEN');\n"
                + "console.log('RESULT_OK ' + out);\n";
        Files.write(driver, script.getBytes(StandardCharsets.UTF_8));
        try {
            Process p = new ProcessBuilder(node.toAbsolutePath().toString(), driver.toAbsolutePath().toString())
                    .redirectErrorStream(true)
                    .start();
            String output;
            java.io.InputStream in = p.getInputStream();
            try {
                output = new String(readAll(in), StandardCharsets.UTF_8).trim();
            } finally {
                in.close();
            }
            assertTrue(p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0,
                    "node 执行失败（旧实现此处抛 Cannot convert a BigInt value to a number）: " + output);
            return output;
        } finally {
            deleteRecursively(dir);
        }
    }

    private static String quote(String s) {
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    private static byte[] readAll(java.io.InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static void deleteRecursively(Path dir) {
        File[] children = dir.toFile().listFiles();
        if (children != null) {
            for (File c : children) {
                if (c.isDirectory()) {
                    deleteRecursively(c.toPath());
                } else {
                    assertTrue(c.delete(), "临时文件清理失败: " + c);
                }
            }
        }
        assertTrue(dir.toFile().delete(), "临时目录清理失败: " + dir);
    }
}
