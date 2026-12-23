package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.net.JarURLConnection;
import java.net.URL;
import java.util.ArrayList;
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
 * measurement 形态闭集锁（设计稿 §1.3 复审 B5）：JDK 8 无 sealed，闭集只能靠 classpath
 * 扫描守卫——扫 api 包全部 {@code *Measurement.class} 资源，断言集合恰为基类 + 7 个 final
 * 子类（新增/删除/更名形态都会让集合不匹配而红），各子类 final 且构造器非 public
 * （继承面与实例化面都封闭在包内，只能经 builder 使用）。
 *
 * <p>资源枚举（getResources）而非源码目录路径：target/classes 目录与 jar 两种装载形态都覆盖，
 * 不按文件系统布局假设。</p>
 *
 * @author coffee
 */
class SdkMeasurementClosedSetGuardTest {

    private static final String API_PACKAGE_PATH =
            "com/ecat/integration/EnvQualityControlManagerIntegration/api";

    /** 基类（抽象，包内构造器）+ 7 个形态子类：集合即契约，多一个少一个都红。 */
    private static final Set<String> EXPECTED_SUBCLASSES = new TreeSet<>(java.util.Arrays.asList(
            "ZeroCheckMeasurement",
            "SpanCheckMeasurement",
            "MultiPointMeasurement",
            "PrecisionMeasurement",
            "AccuracyMeasurement",
            "ConversionMeasurement",
            "AuditSpanMeasurement"));

    private static final String BASE_CLASS = "SdkMeasurement";

    @Test
    void measurementClassSet_isExactlyBasePlusSevenFinalSubclasses()
            throws IOException, ClassNotFoundException, java.net.URISyntaxException {
        Set<String> scanned = scanMeasurementClassNames();
        assertTrue(scanned.contains(BASE_CLASS),
                "扫描须能见到基类（否则扫描面失效）: " + scanned);

        Set<String> scannedSubclasses = new TreeSet<>(scanned);
        scannedSubclasses.remove(BASE_CLASS);
        assertEquals(EXPECTED_SUBCLASSES, scannedSubclasses,
                "measurement 形态闭集被改动（新增/删除/更名都须同步本锁与本手册）");

        Class<?> base = Class.forName(API_PACKAGE_PATH.replace('/', '.') + "." + BASE_CLASS);
        assertTrue(Modifier.isAbstract(base.getModifiers()), "基类必须保持 abstract");
        assertNoPublicConstructor(base);

        for (String name : EXPECTED_SUBCLASSES) {
            Class<?> cls = Class.forName(API_PACKAGE_PATH.replace('/', '.') + "." + name);
            assertTrue(Modifier.isFinal(cls.getModifiers()), name + " 必须 final（形态闭集不许再派生）");
            assertNoPublicConstructor(cls);
        }
    }

    /** 扫 api 包 *Measurement.class 类资源：目录与 jar 两种 classpath 形态都支持。 */
    private static Set<String> scanMeasurementClassNames() throws IOException, java.net.URISyntaxException {
        Enumeration<URL> roots = SdkMeasurementClosedSetGuardTest.class.getClassLoader()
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
                    collect(names, f.getName());
                }
            } else if ("jar".equals(protocol)) {
                JarURLConnection connection = (JarURLConnection) root.openConnection();
                connection.setUseCaches(false);
                try (JarFile jar = connection.getJarFile()) {
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements()) {
                        JarEntry entry = entries.nextElement();
                        if (!entry.isDirectory() && entry.getName().startsWith(API_PACKAGE_PATH + "/")) {
                            collect(names, entry.getName().substring(entry.getName().lastIndexOf('/') + 1));
                        }
                    }
                } catch (IOException e) {
                    throw new IOException("扫描 api jar 形态失败: " + root, e);
                }
            } else {
                throw new IllegalStateException("未知的 classpath 资源形态: " + root);
            }
        }
        assertFalse(names.isEmpty(), "api 包扫描不到任何 *Measurement.class——扫描面失效");
        return names;
    }

    private static void collect(Set<String> names, String fileName) {
        if (fileName.endsWith("Measurement.class") && !fileName.contains("$")) {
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
                + " 构造器必须非 public（形态只能经 builder 使用）: " + publicCtors);
    }
}
