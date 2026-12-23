package com.ecat.integration.EnvQualityControlManagerIntegration.service;

import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * QcmPlanMapper 仪器筛选算子的真库执行契约（手动门控，同 {@link QcmSdkCloudDbConformanceE2ETest} 章法）：
 * {@code instruments} 是 jsonb 列，PG 无 {@code jsonb ~~ text} 算子——文本 like 过滤在真库即
 * {@code ERROR: operator does not exist: jsonb ~~ text}（42883），REST plan/list 与 SDK
 * queryPlansByFilter(instrument=…) 都会炸。mock 单测 mock 了 mapper、契约测试只做 XML 字符串
 * 比对，两类测试都证明不了算子在真库可执行——只有真库执行能锁。修复=@> 数组成员包含
 * （{@code instruments @> cast(? as jsonb)}，与 XML {@code cast(concat('["', #{instrument}, '"]') as jsonb)}
 * 同形态），不依赖 jsonb 文本格式。
 *
 * <p>范围说明：本测试锁「算子 + 绑定形态」的真库可执行性（评审坐实修复用的同一形态）；不走
 * {@code selectList} 全列路径——本机回归库 schema 落后于 5.3.0 迁移（缺 zero_response_manual_ppb
 * 等新列，全列 SELECT 炸列缺失，属环境 schema 漂移非本修复面），回归库迁到最新后可在
 * {@link QcmSdkCloudDbConformanceE2ETest} 增补 selectList 全链真库用例。XML 侧由
 * QcmPlanMapperXmlContractTest 的静态断言锁「含 @>、instruments 条件不含 like」。</p>
 *
 * <p>opt-in 门控与凭据三层解析同 {@link QcmSdkCloudDbConformanceE2ETest}：
 * {@code mvnd test -Decat.e2e=true -Dtest=QcmPlanMapperJsonbRealDbTest}；
 * -Dqcm.it.clouddb.{url,user,password} 覆盖 &gt; 环境变量 POSTGRES_{HOST,PORT,DB,USER,PASSWORD}
 * &gt; workspace 根 .env 的 POSTGRES_* 键。门控开着但连不上库 = 环境问题，显式失败不静默跳过。
 * 只读零写：全部 SELECT。</p>
 *
 * @author coffee
 */
@EnabledIfSystemProperty(named = "ecat.e2e", matches = "true")
class QcmPlanMapperJsonbRealDbTest {

    private static PooledDataSource dataSource;

    @BeforeAll
    static void bootDataSource() {
        DbCreds creds = DbCreds.resolve();
        dataSource = new PooledDataSource("org.postgresql.Driver", creds.url, creds.user, creds.password);
        dataSource.setDefaultAutoCommit(true);
        try (Connection ignored = dataSource.getConnection()) {
            // 只探连通性；取出的连接归还池，后续语句复用
        } catch (Exception e) {
            throw new IllegalStateException("真库不可达（ecat.e2e=true 已开，属环境问题非代码缺陷）: "
                    + creds.url + " → " + e.getMessage(), e);
        }
    }

    @AfterAll
    static void closePool() {
        if (dataSource != null) {
            dataSource.forceCloseAll();
        }
    }

    /** 修复形态真库执行：jsonb 成员包含算子 + 绑定参数（修复前 42883 即在此红）。 */
    @Test
    void jsonbContainsOperator_executesOnRealColumn() throws Exception {
        try (Connection conn = dataSource.getConnection();
             java.sql.PreparedStatement ps = conn.prepareStatement(
                     "select id from qcm_plan where instruments @> cast(? as jsonb)")) {
            ps.setString(1, "[\"SO2\"]");
            try (java.sql.ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next() || true, "零命中也是合法终态——本断言只锁算子可执行不炸");
            }
        }
    }

    /** 无匹配成员 → 零行（不炸不兜底）：算子在零命中路径同样可执行。 */
    @Test
    void jsonbContainsOperator_noMatchReturnsZeroRowsWithoutError() throws Exception {
        try (Connection conn = dataSource.getConnection();
             java.sql.PreparedStatement ps = conn.prepareStatement(
                     "select id from qcm_plan where instruments @> cast(? as jsonb)")) {
            ps.setString(1, "[\"NO_SUCH_INSTRUMENT_MEMBER\"]");
            try (java.sql.ResultSet rs = ps.executeQuery()) {
                assertEquals(false, rs.next(), "不存在的仪器成员应零命中");
            }
        }
    }

    /** 凭据三层解析（源码不落敏感信息），与 QcmSdkCloudDbConformanceE2ETest 同款语义。 */
    private static final class DbCreds {
        final String url;
        final String user;
        final String password;

        private DbCreds(String url, String user, String password) {
            this.url = url;
            this.user = user;
            this.password = password;
        }

        static DbCreds resolve() {
            String url = System.getProperty("qcm.it.clouddb.url");
            String user = System.getProperty("qcm.it.clouddb.user");
            String password = System.getProperty("qcm.it.clouddb.password");
            Map<String, String> env = parseWorkspaceEnvFile();
            String host = firstNonBlank(System.getenv("POSTGRES_HOST"), env.get("POSTGRES_HOST"));
            String port = firstNonBlank(System.getenv("POSTGRES_PORT"), env.get("POSTGRES_PORT"));
            String db = firstNonBlank(System.getenv("POSTGRES_DB"), env.get("POSTGRES_DB"));
            user = firstNonBlank(user, System.getenv("POSTGRES_USER"), env.get("POSTGRES_USER"));
            password = firstNonBlank(password, System.getenv("POSTGRES_PASSWORD"), env.get("POSTGRES_PASSWORD"));
            if (url == null || url.trim().isEmpty()) {
                if (host != null && !host.trim().isEmpty()) {
                    url = "jdbc:postgresql://" + host.trim() + ":" + (port == null ? "5432" : port.trim())
                            + "/" + (db == null ? "ecat" : db.trim());
                }
            }
            if (url == null || url.trim().isEmpty() || user == null || user.trim().isEmpty()
                    || password == null || password.trim().isEmpty()) {
                throw new IllegalStateException("真库契约测试缺数据库凭据（源码不落敏感信息）。提供方式任选其一："
                        + "① -Dqcm.it.clouddb.url/-Dqcm.it.clouddb.user/-Dqcm.it.clouddb.password；"
                        + "② 环境变量 POSTGRES_HOST/PORT/DB/USER/PASSWORD；"
                        + "③ workspace 根 .env 的 POSTGRES_* 键。");
            }
            return new DbCreds(url.trim(), user.trim(), password.trim());
        }

        private static Map<String, String> parseWorkspaceEnvFile() {
            Map<String, String> parsed = new HashMap<>();
            Path envFile = Paths.get("..", "..", ".env");
            if (!Files.isReadable(envFile)) {
                return parsed;
            }
            try {
                for (String line : Files.readAllLines(envFile)) {
                    int eq = line.indexOf('=');
                    if (eq <= 0 || line.startsWith("#")) {
                        continue;
                    }
                    parsed.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                }
            } catch (IOException e) {
                throw new IllegalStateException("读取 workspace .env 失败：" + envFile.toAbsolutePath(), e);
            }
            return parsed;
        }

        private static String firstNonBlank(String... candidates) {
            for (String c : candidates) {
                if (c != null && !c.trim().isEmpty()) {
                    return c;
                }
            }
            return null;
        }
    }
}
