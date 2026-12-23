package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 计划 DTO 类型化闭集锁（与 {@link SdkMeasurementClosedSetGuardTest} 同手法）：JDK 8 无
 * sealed，闭集只能靠 classpath 扫描守卫——扫 api 包全部 {@code *Schedule.class} 与
 * {@code *Params.class} 资源，断言两个集合恰为各自基类 + final 子类（新增/删除/更名形态都
 * 会让集合不匹配而红），各子类 final 且构造器非 public（继承面与实例化面都封闭在包内，
 * 只能经工厂/builder 使用）。
 *
 * <p>资源枚举（getResources）而非源码目录路径：target/classes 目录与 jar 两种装载形态都覆盖，
 * 不按文件系统布局假设。</p>
 *
 * @author coffee
 */
class SdkPlanClosedSetGuardTest {

    private static final String API_PACKAGE_PATH =
            "com/ecat/integration/EnvQualityControlManagerIntegration/api";

    /** 调度族：基类 + 5 个调度形态（集合即契约，多一个少一个都红）。 */
    private static final Set<String> EXPECTED_SCHEDULES = new TreeSet<>(Arrays.asList(
            "SdkSchedule",
            "OnceSchedule",
            "DailySchedule",
            "WeeklySchedule",
            "MonthlySchedule",
            "IntervalSchedule"));

    /** 参数族：基类 + 8 个参数形态（与 PlanKind 全函数一一对应）。 */
    private static final Set<String> EXPECTED_PARAMS = new TreeSet<>(java.util.Arrays.asList(
            "SdkQcParams",
            "ZeroParams",
            "MultiZeroParams",
            "SpanParams",
            "AuditSpanParams",
            "MultiPointParams",
            "AccuracyParams",
            "PrecisionParams",
            "ConversionParams"));

    private static final String SCHEDULE_BASE = "SdkSchedule";
    private static final String PARAMS_BASE = "SdkQcParams";

    @Test
    void scheduleClassSet_isExactlyBasePlusFiveFinalSubclasses()
            throws IOException, ClassNotFoundException, URISyntaxException {
        assertClosedSet(scanClassNames("Schedule"), SCHEDULE_BASE, EXPECTED_SCHEDULES);
    }

    @Test
    void paramsClassSet_isExactlyBasePlusEightFinalSubclasses()
            throws IOException, ClassNotFoundException, URISyntaxException {
        assertClosedSet(scanClassNames("Params"), PARAMS_BASE, EXPECTED_PARAMS);
    }

    private static void assertClosedSet(Set<String> scanned, String baseClass, Set<String> expectedSubclasses)
            throws ClassNotFoundException {
        assertTrue(scanned.contains(baseClass),
                "扫描须能见到基类（否则扫描面失效）: " + scanned);

        // 期望集含基类本身（基类名同样以族后缀结尾，全名收集才能区分基类与子类）
        assertEquals(expectedSubclasses, scanned,
                "计划形态闭集被改动（新增/删除/更名都须同步本锁与 sdk.md 手册）");

        Class<?> base = Class.forName(API_PACKAGE_PATH.replace('/', '.') + "." + baseClass);
        assertTrue(Modifier.isAbstract(base.getModifiers()), "基类必须保持 abstract");
        // 基类构造器必须包私有：public 与 protected 都会向包外开放——protected 允许异包
        // 派生子类并经 super 构造，把「继承面封闭在本包」的类注释架空
        assertPackagePrivateConstructor(base);

        for (String name : expectedSubclasses) {
            if (name.equals(baseClass)) {
                continue;
            }
            Class<?> cls = Class.forName(API_PACKAGE_PATH.replace('/', '.') + "." + name);
            assertTrue(Modifier.isFinal(cls.getModifiers()), name + " 必须 final（形态闭集不许再派生）");
            // final 子类只锁「非 public」：@SuperBuilder 生成的 protected builder 构造器
            // 对 final 类不开放任何面（final 不可派生、跨包 protected 不可直接实例化）
            assertNoPublicConstructor(cls);
        }
    }

    /** 扫 api 包 *<suffix>.class 类资源：目录与 jar 两种 classpath 形态都支持。 */
    private static Set<String> scanClassNames(String suffix) throws IOException, URISyntaxException {
        Enumeration<URL> roots = SdkPlanClosedSetGuardTest.class.getClassLoader()
                .getResources(API_PACKAGE_PATH);
        Set<String> names = new TreeSet<>();
        while (roots.hasMoreElements()) {
            URL root = roots.nextElement();
            String protocol = root.getProtocol();
            if ("file".equals(protocol)) {
                File dir = new File(root.toURI());
                File[] files = dir.listFiles();
                assertNotNull(files, "api 类目录列举失败: " + dir);
                for (File f : files) {
                    collect(names, f.getName(), suffix);
                }
            } else if ("jar".equals(protocol)) {
                JarURLConnection connection = (JarURLConnection) root.openConnection();
                connection.setUseCaches(false);
                try (JarFile jar = connection.getJarFile()) {
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements()) {
                        JarEntry entry = entries.nextElement();
                        if (!entry.isDirectory() && entry.getName().startsWith(API_PACKAGE_PATH + "/")) {
                            collect(names, entry.getName().substring(entry.getName().lastIndexOf('/') + 1), suffix);
                        }
                    }
                } catch (IOException e) {
                    throw new IOException("扫描 api jar 形态失败: " + root, e);
                }
            } else {
                throw new IllegalStateException("未知的 classpath 资源形态: " + root);
            }
        }
        assertFalse(names.isEmpty(), "api 包扫描不到任何 *" + suffix + ".class——扫描面失效");
        return names;
    }

    private static void collect(Set<String> names, String fileName, String suffix) {
        // 只剥 ".class" 保留完整类名（基类名同样以该词结尾，全名才能区分基类与子类）
        if (fileName.endsWith(suffix + ".class") && !fileName.contains("$")) {
            names.add(fileName.substring(0, fileName.length() - ".class".length()));
        }
    }

    private static void assertNoPublicConstructor(Class<?> cls) {
        List<Constructor<?>> publicCtors = new ArrayList<>();
        for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
            if (Modifier.isPublic(ctor.getModifiers())) {
                publicCtors.add(ctor);
            }
        }
        assertTrue(publicCtors.isEmpty(), cls.getSimpleName()
                + " 构造器必须非 public（形态只能经工厂/builder 使用）: " + publicCtors);
    }

    /** 基类构造器必须包私有（public/protected 都会向包外开放继承面，见 assertClosedSet 注）。 */
    private static void assertPackagePrivateConstructor(Class<?> cls) {
        List<Constructor<?>> openCtors = new ArrayList<>();
        for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
            int mods = ctor.getModifiers();
            if (Modifier.isPublic(mods) || Modifier.isProtected(mods)) {
                openCtors.add(ctor);
            }
        }
        assertTrue(openCtors.isEmpty(), cls.getSimpleName()
                + " 基类构造器必须包私有（异包不许派生/实例化）: " + openCtors);
    }
}
