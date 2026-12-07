package com.ecat.integration.EnvQualityControlManagerIntegration;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 增量迁移静态契约：V4.1.0 增量文件只做加列、注释、存量数据迁移与质量类型字典维护；
 * 任何列删除/改型/改名/删表不得借增量通道进入。
 */
class QcmMigrationIncrementContractTest {

    private static final Path INC =
        Paths.get("src/main/resources/db/migration-qcm/V4.1.0__qcm_minute_reading_coeffs_span_drift.sql");
    private static final Path INIT =
        Paths.get("src/main/resources/db/migration-qcm/V4.0.0__init.sql");

    @Test
    void recordAndPlanGainOnlyAddColumnStatements() throws IOException {
        String sql = read(INC);
        String[] recordCols = {"device_coeffs jsonb", "zero_record_id bigint", "zero_response_ppb numeric",
                "zero_response_minute timestamptz", "zero_response_source varchar(16)", "drift_formula varchar(32)"};
        for (String c : recordCols) {
            assertTrue(Pattern.compile("ALTER TABLE qcm_record\\s+ADD COLUMN (IF NOT EXISTS )?" + Pattern.quote(c) + "\\s*;", Pattern.CASE_INSENSITIVE)
                    .matcher(sql).find(), "qcm_record 缺加列: " + c);
        }
        assertTrue(sql.contains("ALTER TABLE qcm_plan ADD COLUMN zero_response_manual_ppb numeric;"));
        // 增量文件只许「加列」：出现任何列删除/改型/改名即红
        assertFalse(Pattern.compile("DROP\\s+COLUMN", Pattern.CASE_INSENSITIVE).matcher(sql).find());
        assertFalse(Pattern.compile("ALTER\\s+COLUMN\\s+\\w+\\s+(TYPE|SET NOT NULL|DROP NOT NULL|RENAME)", Pattern.CASE_INSENSITIVE).matcher(sql).find());
        assertFalse(Pattern.compile("\\bDROP\\s+TABLE\\b", Pattern.CASE_INSENSITIVE).matcher(sql).find());
    }

    @Test
    void twoColumnCommentsAreCorrected_notByRewritingInit() throws IOException {
        String inc = read(INC);
        assertTrue(inc.contains("COMMENT ON COLUMN qcm_plan.qc_type IS"));
        assertTrue(inc.contains("COMMENT ON COLUMN qcm_record.quality_control_type IS"));
        String init = read(INIT);
        // init 已随 v4.0.x 发布，不得改写（存量库校验和必须不变）
        assertTrue(init.contains("COMMENT ON COLUMN qcm_record.quality_control_type IS '质控类型（统一存 QualityControlTypeEnum.name 如 span_check"));
    }

    /** 取值分钟/稳定结论两列与 duration_overrides 存量迁移同文件追加：列、注释、计数日志与对账次序逐项钉住。 */
    @Test
    void minuteReadingAppended_sameFile_dataMigrationWithPreCount() throws IOException {
        String sql = read(INC);                                         // 同一增量文件
        assertTrue(sql.contains("ALTER TABLE qcm_record ADD COLUMN device_value_minute timestamptz;"));
        assertTrue(sql.contains("COMMENT ON COLUMN qcm_record.device_value_minute IS"));
        assertTrue(sql.contains("ALTER TABLE qcm_record ADD COLUMN stability_outcome varchar(16);"));
        assertTrue(sql.contains("COMMENT ON COLUMN qcm_record.stability_outcome IS"));
        assertTrue(sql.contains("to_jsonb(430)"), "低于合规下限的 stableMaxWaitSeconds 抬到 430");
        assertTrue(sql.contains("RAISE NOTICE 'sys_job 旧参数任务数"), "quartz 存量任务盘点计数进日志（0 条也写）");
        assertTrue(sql.contains("RAISE NOTICE 'sys_job 人工核查任务通气时长不足新算法下限 430 秒"), "人工核查旧任务通气时长不足者逐条点名（只读，不改写）");
        assertTrue(sql.contains("RAISE NOTICE 'sys_job 人工核查通气时长不足 430 秒的任务数"), "不足 430 秒的人工核查任务计数进日志");
        // 盘点正则字面量逐字钉死（第三轮真库演练实证：手改引号少一个即 42601 语法错、整条迁移回滚）
        assertTrue(sql.contains("regexp_match(invoke_target, 'run\\(''[^'']+'',\\s*''([0-9]+(?:\\.[0-9]+)?)'''))[1]::numeric"));
        // 通用守卫：去掉注释行后，SQL 文件里的单引号必须成对（任一不成对即语法错）
        String withoutComments = sql.replaceAll("(?m)^\\s*--.*$", "");
        long quotes = withoutComments.chars().filter(c -> c == '\'').count();
        assertEquals(0L, quotes % 2, "增量迁移文件单引号须成对，实际个数: " + quotes);
        for (String key : new String[]{"stableTimeSeconds", "stableMaxWaitSeconds", "sampleCount", "sampleIntervalSeconds", "verificationStableTimeSeconds", "verificationSampleCount"}) {
            assertTrue(sql.contains("'" + key + "'"), "迁移须点名键: " + key);
        }
        assertTrue(sql.contains("RAISE NOTICE"), "迁移前计数须进迁移日志");
        assertTrue(sql.toLowerCase(Locale.ROOT).contains("update qcm_plan"), "存量迁移只动 qcm_plan.duration_overrides");
        // 对账口径：改名语句在删键语句之前（先读旧值再删），且不改写任何其它键
        assertTrue(sql.contains("jsonb_build_object('stableMaxWaitSeconds'"), "改名语句须在场（否则下面的 indexOf 得 -1 会空过）");
        assertTrue(sql.indexOf("jsonb_build_object('stableMaxWaitSeconds'") < sql.indexOf("- 'sampleCount'"));
        assertTrue(sql.contains("RAISE NOTICE 'qcm_plan 等待时长为非数值，保留原值待触发时校验拒绝"), "非数值等待时长保留原值并逐条写日志，不得让迁移整体失败");
        assertTrue(sql.contains("!~ '^[0-9]+(\\.[0-9]+)?$'"), "抬值与保留原值的分界按数值正则判定");
        // 前导空格形态排除 !~ 否定形态（其在场由上一条断言独立钉住）：两处真抬值条件（抬值 FOR + 抬值 UPDATE）缺一即红
        int raiseCondCount = sql.split(Pattern.quote(" ~ '^[0-9]+(\\.[0-9]+)?$'"), -1).length - 1;
        assertTrue(raiseCondCount >= 2, "抬值 FOR 与抬值 UPDATE 都须带数值正则前置，缺一处即漂移（上轮根因=UPDATE 丢正则单删无断言报红），实际: " + raiseCondCount);
    }

    /**
     * 质量类型字典维护四条语句在场（记录列表类型列与筛选的数据源）：ruoyi-sys 基线的
     * quality_control_type 只有 0–6 且标签为旧名，只检查记录落码 8/9 后 dict-tag 空白、
     * 筛选下拉无新类型——0/1 标签改名与枚举显示名同口径，8/9 幂等补行（dict_code 从主键
     * 序列取号：显式占码不推进序列，升级后字典 UI 新增走 nextval 即撞主键）。
     */
    @Test
    void qualityControlTypeDict_renamedAndCheckOnlyValuesInserted_idempotent() throws IOException {
        String sql = read(INC);
        assertTrue(sql.contains("UPDATE sys_dict_data SET dict_label = '零点检查及校准' "
                + "WHERE dict_type = 'quality_control_type' AND dict_value = '0'"), "码 0 标签改名");
        assertTrue(sql.contains("UPDATE sys_dict_data SET dict_label = '跨度检查及校准' "
                + "WHERE dict_type = 'quality_control_type' AND dict_value = '1'"), "码 1 标签改名");
        for (String[] row : new String[][]{{"零点检查", "8"}, {"跨度检查", "9"}}) {
            assertTrue(sql.contains("'" + row[0] + "', '" + row[1] + "', 'quality_control_type'"),
                    "字典值 " + row[1] + "（" + row[0] + "）补行在场");
            assertTrue(sql.contains("WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data "
                    + "WHERE dict_type = 'quality_control_type' AND dict_value = '" + row[1] + "')"),
                    "字典值 " + row[1] + " 补行幂等（WHERE NOT EXISTS）");
        }
        assertTrue(sql.contains("nextval(pg_get_serial_sequence('sys_dict_data', 'dict_code'))"),
                "dict_code 从主键序列取号（显式占码不推进序列，升级后字典 UI 新增撞主键）");
        assertFalse(sql.contains("MAX(dict_code)"), "旧显式占码形态必须移除（序列不推进，字典 UI 新增撞主键）");
    }

    /**
     * 守卫补强（防漂移空档）：增量文件不得改列名（RENAME COLUMN）、不得对 qcm_record 做
     * UPDATE/DELETE/TRUNCATE——记录是判定证据，存量面只许加列与注释。对 qcm_plan 的数据迁移与
     * sys_job/sys_dict_data 维护是允许面，正则逐词锚定表名不误伤（列注释 COMMENT ON 也不是行写）。
     * 正则先在样本上自检有牙、再对真文件断言，防止守卫本身静默失效。
     */
    @Test
    void guards_noRenameColumn_noRecordRowWrites() throws IOException {
        Pattern rename = Pattern.compile("RENAME\\s+COLUMN", Pattern.CASE_INSENSITIVE);
        assertTrue(rename.matcher("ALTER TABLE qcm_record RENAME COLUMN a TO b").find(), "自检：RENAME 正则有牙");
        Pattern recordWrite = Pattern.compile(
                "\\b(UPDATE|DELETE\\s+FROM|TRUNCATE(\\s+TABLE)?)\\s+(ONLY\\s+)?qcm_record\\b", Pattern.CASE_INSENSITIVE);
        assertTrue(recordWrite.matcher("UPDATE qcm_record SET x = 1").find(), "自检：行写禁正则有牙（UPDATE）");
        assertTrue(recordWrite.matcher("DELETE FROM qcm_record").find(), "自检：行写禁正则有牙（DELETE）");
        assertTrue(recordWrite.matcher("TRUNCATE TABLE qcm_record").find(), "自检：行写禁正则有牙（TRUNCATE）");
        assertFalse(recordWrite.matcher("UPDATE qcm_plan SET duration_overrides = duration_overrides - 'sampleCount'").find(),
                "自检：允许面（qcm_plan 数据迁移）不得被误伤");
        assertFalse(recordWrite.matcher("UPDATE sys_dict_data SET dict_label = 'x'").find(),
                "自检：允许面（字典维护）不得被误伤");
        assertFalse(recordWrite.matcher("COMMENT ON COLUMN qcm_record.zero_record_id IS 'x'").find(),
                "自检：列注释不是行写，不得被误伤");

        String sql = read(INC);
        assertFalse(rename.matcher(sql).find(), "增量文件不得出现 RENAME COLUMN（列改名走新文件，存量库校验和不变）");
        assertFalse(recordWrite.matcher(sql).find(), "增量文件不得对 qcm_record 做行写（记录列只许加列与注释）");
    }

    private String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), "UTF-8");
    }
}
