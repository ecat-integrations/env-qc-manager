package com.ecat.integration.EnvQualityControlManagerIntegration.api;

import java.util.List;

/**
 * 质控对外 Java SDK（需求 03）：外部集成仅凭本包三类调用即可触发质控、轮询批次、生成报告级明细，
 * 不接触 qcm 内部 service / mapper / composer 类型。
 *
 * <p>本包契约铁律：零第三方依赖（仅 java.* / lombok 编译期注解，SdkApiZeroDependencyGuardTest 守卫），
 * 不 import qcm 内部类型——外部类加载器无需可见 qcm 其余类。词汇契约：闭域词汇（仪器/质控类型/
 * 触发源/执行状态/受理原因/计划状态/失败原因/时长键/调度类型）一律用本包枚举，编译期穷尽、
 * 存储形态互译由实现收口；开放文本与标识（batchId/triggerRequestId/triggerUser/评定与消息文案/
 * 单位串等）保持 String。</p>
 *
 * <p>获取方式：{@code core.getIntegrationRegistry().getIntegration("integration-env-qc-manager")
 * .getQualityControlSdk()}。</p>
 *
 * @author coffee
 */
public interface QualityControlSdk {

    /**
     * 异步触发：立即返回受理/拒绝（毫秒级），不等待执行（FR-03-10）。
     * 执行结果异步落 qcm_record，经 {@link #queryExecution(String)} 轮询获取。
     */
    SdkTriggerReply trigger(SdkTriggerRequest request);

    /**
     * 按句柄停止质控执行（§5）：受理即返回（毫秒级），设备恢复与终态落库异步完成，终态经
     * {@link #queryExecution(String)} 轮询。
     *
     * <p>语义：</p>
     * <ul>
     *   <li>批次粒度——一个批次一个 flow，寻址到批内任一行即停整批（accepted=true 的
     *       batchId/recordIds 回执说明实际停的是什么）；</li>
     *   <li>幂等——批次已终态或已在终止中 → accepted=false + {@link SdkReason#ALREADY_TERMINAL}，
     *       不改库（终态行的执行事实不可覆盖）；</li>
     *   <li>全停——{@code allRunning=true} 解析为「当前唯一运行批次」（单飞语义），无运行批次 →
     *       accepted=false + {@link SdkReason#NOTHING_RUNNING}（非故障）；</li>
     *   <li>操作者必填——{@link SdkStopRequest#getOperator()} 缺失/空白 →
     *       {@link SdkReason#INVALID_PARAM}（无来源的停止不可归属，不落痕）。</li>
     * </ul>
     */
    SdkStopReply stop(SdkStopRequest request);

    /**
     * 当前运行中的执行（§5，queryRunning）：单飞语义下至多 1 项，列表形态防未来并发策略变化。
     * 返回项的 batchId/recordIds/triggerRequestId 即 {@link SdkStopRequest} 的三个寻址句柄——
     * 外部「先看在跑什么再停」的入口。无运行执行时返回空列表（非故障）。
     */
    List<SdkRunningExecution> queryRunning();

    /**
     * 批次状态与各记录摘要（轮询，FR-03-11/12）；批次终态 = 批次内全部记录到达终态
     * （成功/失败；等待中/执行中/手动中止中均为非终态）。
     *
     * @throws IllegalArgumentException batchId 为空或批次不存在
     */
    SdkBatchState queryExecution(String batchId);

    /**
     * 单条记录全量明细：外部仅凭 SDK 可生成报告（D15 / FR-03-14/15），
     * 含 execution_log 解析出的阶段时间线与触发时快照。
     *
     * @throws IllegalArgumentException 记录不存在
     */
    SdkRecordDetail getRecordDetail(long recordId);

    /**
     * 按过滤条件查询执行结果快照（§4.0/§4.1）：读强类型列+三子表，零 JSON 解析、零 live 查询，
     * 不依赖报告生成任务跑过（queryResults 即补数）。
     * <p><b>时间窗按 {@code qcm_record.start_time}、闭区间 {@code [begin, end]}、结果按 start_time 降序</b>。
     *
     * @throws IllegalArgumentException filter 为 null 或全空（防全表扫）；或窗口命中超过上限
     *         （500 行，消息带命中行数，提示收窄时间窗）
     */
    List<SdkExecutionResult> queryResults(ResultFilter filter);

    /**
     * 按「执行结束时间」查询执行结果快照（§4.0/§4.1 的时间窗变体，与
     * {@link #queryResults(ResultFilter)} 同构：同一组装器、同一行数上限、同一过滤维度）。
     *
     * <p><b>口径（与 start_time 版刻意区分，不可互换）</b>：</p>
     * <ul>
     *   <li>时间窗按 {@code qcm_record.end_time}，<b>半开区间 {@code [begin, end)}</b>——
     *       begin 含、end 不含，一条记录的 end_time 唯一落窗，不会跨窗口重复命中；</li>
     *   <li>{@code end_time is null} 的行（等待中/执行中/中止中）一律不返回；</li>
     *   <li>结果按 {@code end_time} 升序（同一时刻再按 recordId 升序），便于按完成顺序推送；</li>
     *   <li>时间窗缺省（只给批次/类型等）时不加时间条件，但 {@code end_time is null} 恒剔除。</li>
     * </ul>
     *
     * <p><b>典型用途</b>：按「完成时刻」归窗的业务（如内蒙古方法23 质控日报每小时推送上一小时
     * <b>完成</b>的质控记录），跨整点结束的长耗时质控天然落到完成所在窗口，不会因开始时在上一窗口而永久漏推。</p>
     *
     * @throws IllegalArgumentException filter 为 null 或全空（防全表扫）；或窗口命中超过上限
     *         （500 行，消息带命中行数，提示收窄时间窗）
     */
    List<SdkExecutionResult> queryResultsByEndTime(ResultFilter filter);

    /**
     * 单条执行结果快照（getRecordDetail 的强类型升级，五层结构同构）。
     *
     * @throws IllegalArgumentException 记录不存在
     */
    SdkExecutionResult getExecutionResult(long recordId);

    /**
     * 查询质控计划的当前设置（「质控任务当前配置」类上报用）：返回中性调度/检测项字段，
     * 协议字段名映射（Time/Days/Pollutant/TaskType 等）由调用方负责，SDK 不掺协议语义。
     *
     * <p>调度配置解析失败的个别计划会被跳过（不整批失败）；无匹配时返回空列表。</p>
     *
     * @param statusFilter 计划状态过滤（精确）；为 null 时返回全部非 FINISHED 计划
     *                     （ACTIVE+PAUSED——已终结的一次性计划不属「当前设置」）
     * @deprecated 由 {@link #queryPlansByFilter(SdkPlanFilter)} 的 {@code statuses} 替代：
     *             {@code queryPlans(null)} → {@code SdkPlanFilter.builder().statuses(EnumSet.of(ACTIVE, PAUSED))}；
     *             {@code queryPlans(X)} → {@code statuses(EnumSet.of(X))}。本方法 5.2.0 已发版，
     *             为既有消费方保留（实现已委托新方法），下个 major 删除。
     */
    @Deprecated
    List<SdkPlanSetting> queryPlans(SdkPlanStatus statusFilter);

    /**
     * 创建质控计划（计划管理 §1.3）：三段拼装请求（固定段 + schedule + params），经计划参数
     * 校验器（与 REST 保存同一套规则）落 ACTIVE 并计算下次触发时刻；一次性立刻执行调度
     * （{@link OnceSchedule#immediate()}）创建即触发一次。
     *
     * @param request  计划内容（{@code planId} 必须为 null——编辑走 {@link #updatePlan}；
     *                 {@code params} 须为 {@code qcType} 对应的参数子类）
     * @param operator 操作者（来源留痕必填）
     * @return 创建后的计划设置（schedule/params 与请求同一形态，量字段为按规则修约的规范形态）
     * @throws IllegalArgumentException 请求带 planId、{@code initialStatus} 为 FINISHED、
     *                                  operator 缺失、params 子类与 qcType 不匹配、
     *                                  schedule 字段越界或参数校验失败（消息带逐字段错误）
     */
    SdkPlanSetting createPlan(SdkPlanRequest request, SdkOperator operator);

    /**
     * 编辑质控计划（整行覆盖，限 ACTIVE/PAUSED，编辑后重算下次触发时刻；状态保持不变——
     * 启停走 {@link #enablePlan}/{@link #pausePlan}）。
     *
     * @param request  计划内容（{@code planId} 必填；{@code initialStatus} 必须为 null）
     * @param operator 操作者（来源留痕必填）
     * @return 编辑后的计划设置
     * @throws IllegalArgumentException planId 缺失、计划不存在、已完成（FINISHED）不可编辑、
     *                                  operator 缺失、params 子类与 qcType 不匹配、
     *                                  schedule 字段越界或参数校验失败
     */
    SdkPlanSetting updatePlan(SdkPlanRequest request, SdkOperator operator);

    /**
     * 启用计划（PAUSED → ACTIVE）：从当前时刻起算下次触发（不追补）。与页面「启用」同一
     * REST 状态机（校验/状态机单一事实源在 service，消息逐字一致）。
     *
     * @param planId   计划 ID
     * @param operator 操作者（来源留痕必填）
     * @return 启用后的计划设置
     * @throws IllegalArgumentException 计划不存在、已完成（FINISHED）不可变更状态、
     *                                  已处于 ACTIVE 或 operator 缺失
     */
    SdkPlanSetting enablePlan(long planId, SdkOperator operator);

    /**
     * 暂停计划（ACTIVE → PAUSED）：保留配置不触发，下次触发时刻清空。与页面「暂停」同一
     * REST 状态机（校验/状态机单一事实源在 service，消息逐字一致）。
     *
     * @param planId   计划 ID
     * @param operator 操作者（来源留痕必填）
     * @return 暂停后的计划设置
     * @throws IllegalArgumentException 计划不存在、已完成（FINISHED）不可变更状态、
     *                                  已处于 PAUSED 或 operator 缺失
     */
    SdkPlanSetting pausePlan(long planId, SdkOperator operator);

    /**
     * 删除质控计划（物理删除；关联执行记录靠触发时快照溯源，不受删除影响）。
     *
     * @throws IllegalArgumentException 计划不存在或 operator 缺失
     */
    void deletePlan(long planId, SdkOperator operator);

    /**
     * 单条计划设置（含调度语义、检测参数、有效期与触发时刻的全量只读出参）。
     *
     * @throws IllegalArgumentException 计划不存在
     */
    SdkPlanSetting getPlan(long planId);

    /**
     * 按条件查询计划设置目录：全部条件可选且<b>空条件=全部计划</b>（目录语义即全量拉取，
     * 不分页；{@code filter} 为 null 等价空条件）；调度配置解析失败的个别计划跳过（不整批失败）。
     * 与 {@link #queryPlans(SdkPlanStatus)} 的差别：本方法不做「默认剔除 FINISHED」，
     * 空条件返回含 FINISHED 的全部计划。
     *
     * <p>刻意不与 {@link #queryPlans(SdkPlanStatus)} 构成重载而取 ByFilter 后缀：既有契约允许
     * {@code queryPlans(null)}（=默认 ACTIVE+PAUSED），重载会让既有消费方源码级二义。</p>
     */
    List<SdkPlanSetting> queryPlansByFilter(SdkPlanFilter filter);

    /**
     * 立即执行一条计划（等价页面「立即执行」MANUAL 链路，与调度触发共用装配）：
     * 毫秒级受理/拒绝回执，执行异步、终态经 {@link #queryExecution(String)} 轮询。
     *
     * <p>忙即拒绝：执行器被占用回执 {@link SdkReason#BUSY_CONFLICT}（批次已写 FAILED 终态留痕）。
     * 当前执行链无排队能力，不提供排队参数——将来引入排队以新增重载的纯增量方式提供，不改造本签名。</p>
     *
     * @param planId   计划 ID
     * @param operator 操作者（来源留痕必填）
     * @return 受理回执（batchId/recordIds/triggerRequestId）或拒绝（reason 闭域见 {@link SdkReason}）
     * @throws IllegalArgumentException 计划不存在、已完成（FINISHED）不可执行或 operator 缺失
     */
    SdkTriggerReply runPlan(long planId, SdkOperator operator);

    /**
     * 按分型分页查询执行结果（结果结构化读出 §1.3）：measurement 类型由 {@code builder(Class)}
     * 指定，返回强类型页切片；排序 {@code start_time desc, id desc}；index 0 基、无总数
     * （短页即末页）。条件构造期强校验（越界子过滤/无条件/页缺省在 build 时抛
     * {@link IllegalArgumentException}），页大小上限与 {@link #queryResults(ResultFilter)} 同一常数。
     *
     * <p>刻意不与 {@link #queryResults(ResultFilter)} 构成重载而取 ByFilter 后缀：消费方测试的
     * Mockito {@code any()} 裸匹配在重载下二义，By 维度命名（沿 queryResultsByEndTime 惯例）
     * 让两查询面互不构成重载。</p>
     */
    <M extends SdkMeasurement> List<SdkExecutionResult<M>> queryResultsByFilter(SdkResultQuery<M> query);
}
