package com.ecat.integration.EnvQualityControlManagerIntegration.api;

/**
 * 质控结果结构化读出的基类（设计稿 §1.3）：按质控类型闭集分型的强类型 measurement，
 * 每个数值都是四合一 {@link SdkQuantity}。JDK 8 无 sealed，以包内构造器限制继承面只能在
 * 本包内扩展，外部包无法派生新形态（闭集由 classpath 扫描锁测试守卫：7 个 final 子类
 * 与 SdkQcType 一一对应）。
 *
 * <p>失败/运行中的执行无 measurement（{@code SdkExecutionResult#getMeasurement()} 为 null，
 * 读路径在实现侧装配）；本基类只承载分型，不携带公共字段。</p>
 *
 * @author coffee
 */
public abstract class SdkMeasurement {

    /** 包内构造器：继承面封闭在本包（外部类加载器只见契约形态，不允许外部分型） */
    SdkMeasurement() {
    }
}
