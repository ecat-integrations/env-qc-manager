# QCM 对外 SDK 手册（QualityControlSdk）

状态：2026-09-11 ｜ 与 `integration-env-qc-manager` 3.1.0 api 包**强类型词汇域重打型**同步（9 枚举）｜ 契约真相源=api 包 javadoc，本文是人读整合手册，两者不一致以代码为准并回改本文

QCM（环境质控管理集成）对外触发/停止/查询能力的**进程内 SDK**：同一 JVM 内的其他集成经 `QualityControlSdk` 触发质控执行、按句柄停止、轮询批次终态并读取报告级明细，不经 REST、不带 ruoyi 鉴权语义。执行体由内部校准编排（composer）驱动真实设备，SDK 消费方不接触任何设备细节。

---

## 1. 能力总览

| 方法 | 一句话 | 落点 |
|---|---|---|
| `trigger` | 异步触发一次质控（毫秒级受理回执） | `qcm_record` 批次 + composer flow |
| `stop` | 按句柄/全停停止执行中批次（幂等） | flow 协作停止 + 恢复链 + 终态落库 |
| `queryRunning` | 当前运行中的执行（单飞语义下至多 1 项） | executorMap + `qcm_record` |
| `queryExecution` | 按批次轮询状态（终态判定） | `qcm_record` |
| `getRecordDetail` | 单记录全量明细（阶段时间线+快照，报告级） | `qcm_record` + 三子表 |
| `queryResults` | 按过滤条件批量读强类型结果快照（≤500 行） | 结果快照层 |
| `getExecutionResult` | 单记录强类型结果快照 | 结果快照层 |
| `createPlan`/`updatePlan`/`enablePlan`/`pausePlan`/`deletePlan`/`getPlan`/`queryPlans(filter)`/`runPlan` | 计划管理族：建/改/启停/删/单查/目录/立即执行（§3.7） | `qcm_plan` + 执行编排 |
| `queryResultsByFilter(SdkResultQuery)` | 按质控分型的分页结果查询（页切片，§3.8） | 结果快照层 |
| `queryPlans` | 质控计划当前设置目录（上报用） | `qcm_plan` |

## 2. 快速开始

**依赖**：消费方 pom 以 `provided` 引本集成 jar（SDK 与消费方同 JVM，由 core 类加载器体系装配，不打包传递）；跨集成类可见性须在消费方 `ecat-config.yml` 声明 `dependencies`（QCM artifactId=`integration-env-qc-manager`）。

**获取实例**（进程内 registry，不经 Spring bean）：

```java
QualityControlSdk sdk = ((EnvQualityControlManagerIntegration) core.getIntegrationRegistry()
    .getIntegration("integration-env-qc-manager"))
    .getQualityControlSdk();
```

**import 约束**：只允许 import `api` 包（接口+不可变 DTO+闭域词汇枚举）；护栏测试 `SdkApiZeroDependencyGuardTest` 强制 api 包零第三方依赖（仅 java.*/lombok），内部实现类不得反向泄漏——9 个词汇域枚举同受 guard 覆盖，装配期 CNFE 红线照旧。

**闭域词汇一律 api 枚举（编译期穷尽）**：值集封闭的词汇域在契约里全部是 api 包枚举——编译期穷尽、IDE 补全，调用方不看文档也不猜字符串；开放文本/标识（batchId/triggerRequestId/planName/instrumentName/triggerUser/resultEvaluation/message/单位串等）保持 String。**未知值行为**：入口枚举天然拒绝（编译期根本写不出未知值）；出口 DB 值译不出枚举 → 抛 `IllegalArgumentException` 带原值（不伪造不兜底）。操作来源 `SdkOperatorSource`（SCHEDULE/REST_USER/SDK_LOCAL/PLATFORM，见 §4.1）是本原则的既有先例。

**9 枚举值集速查**：

| 枚举（api 包） | 值集 | 出现位置 |
|---|---|---|
| `SdkInstrument` | `SO2` `NO2` `O3` `CO` `PM10` `PM2_5` | TriggerRequest/StopReply/RunningExecution/PlanSetting/ResultFilter 的 instruments·instrument、BatchState 摘要/ExecutionResult/RecordDetail 的 instrument |
| `SdkQcType` | `ZERO_CHECK` `SPAN_CHECK` `MULTI_CHECK` `PRECISION_CHECK` `ACCURACY_CHECK` `CONVERSION_CHECK` `AUDIT_SPAN_CHECK` `MULTI_ZERO_CHECK` `ZERO_CHECK_ONLY` `SPAN_CHECK_ONLY` `MULTI_ZERO_CHECK_ONLY` | TriggerRequest/PlanSetting/ResultFilter 的 qcType、ExecutionResult/RecordDetail 的 qcType |
| `SdkTriggerSource` | `SCHEDULED` `MANUAL` `REMOTE` | RunningExecution/ExecutionResult/RecordDetail/ResultFilter 的 triggerSource |
| `SdkExecutionStatus` | `WAITING` `RUNNING` `SUCCESS` `FAILED` `STOPPING` | BatchState 摘要 statusName、ExecutionResult/RecordDetail 的 executionStatusName |
| `SdkReason` | `ACCEPTED` `BUSY_CONFLICT` `QUEUE_NOT_SUPPORTED` `INVALID_PARAM` `EXECUTOR_TYPE_NOT_READY` `STOP_INITIATED` `ALREADY_TERMINAL` `NOTHING_RUNNING` `RECORD_NOT_FOUND` | TriggerReply/StopReply 的 reason |
| `SdkPlanStatus` | `ACTIVE` `PAUSED` `FINISHED` | queryPlans 入参（null=默认 ACTIVE+PAUSED）、PlanSetting.status、SdkPlanRequest.initialStatus（仅创建，FINISHED 拒） |
| `SdkCalibrationPolicy` | `STANDARD` `CALIBRATE_LOW_DRIFT`（null=STANDARD 列缺省） | Zero/MultiZero/SpanParams.calibrationPolicy（值域与保存校验器常量集锁测试同源） |
| `SdkSameDayPriority` | `NONE` `LOW` `HIGH`（null=NONE 列缺省） | SdkQcParams.sameDayPriority（计划通用字段，值域与保存校验器常量集锁测试同源） |
| `SdkScheduleType` | `DAILY` `WEEKLY` `MONTHLY` `ONCE` `INTERVAL` | SdkSchedule 子类的 type()（子类↔类型一一对应，锁测试）；PlanSetting.scheduleType（@Deprecated 扁平派生） |
| `SdkFailureReason` | 值集=api 枚举，以代码为准（与内部 failure_reason 落库值逐一对应） | RecordDetail/ExecutionResult 的 failureReason（null=无结构化原因） |
| `SdkDurationKey` | 值集=api 枚举，以代码为准（与计划参数时长键白名单同源；含 5 个 @Deprecated 废弃键 `STABLE_TIME_SECONDS`/`SAMPLE_COUNT`/`SAMPLE_INTERVAL_SECONDS`/`VERIFICATION_STABLE_TIME_SECONDS`/`VERIFICATION_SAMPLE_COUNT`——常量保留但传入即被校验拒收） | TriggerRequest.durationOverrides 的键 |

**典型时序**（触发→轮询→结果 / 先看再停）：

```java
// ① 触发（受理即返，不等待执行）；闭域词汇全部枚举入参
Map<SdkDurationKey, Number> overrides = new EnumMap<>(SdkDurationKey.class);  // 键值集以 api 包为准
SdkTriggerReply reply = sdk.trigger(SdkTriggerRequest.builder()
    .qcType(SdkQcType.ZERO_CHECK)
    .instruments(List.of(SdkInstrument.SO2))
    .durationOverrides(overrides)                             // 稀疏覆盖：Map<SdkDurationKey,Number>，可省
    .operator(SdkOperator.builder().sourceType(SdkOperatorSource.PLATFORM)
        .name("scada").ip("10.0.0.1").port(5025).build())     // 必填
    .allowQueue(false)                                        // 排队不支持，必须 false
    .build());
if (!reply.isAccepted()) { /* reply.getReason() 是 SdkReason 枚举，见 §3.1 拒绝矩阵 */ }

// ② 轮询到终态（建议间隔 ≥5s；终态=全部记录 SUCCESS/FAILED）
while (!sdk.queryExecution(reply.getBatchId()).isTerminal()) { Thread.sleep(5000); }

// ③ 读结果（报告级明细）：instrument/qcType/triggerSource 已是枚举
SdkExecutionResult r = sdk.getExecutionResult(reply.getRecordIds().get(0));

// 停止侧：先看在跑什么，再全停（或按句柄停）
List<SdkRunningExecution> running = sdk.queryRunning();       // qcType/instruments/triggerSource 已枚举
if (!running.isEmpty()) {
    SdkStopReply stopped = sdk.stop(SdkStopRequest.builder().allRunning(true)
        .operator(myOperator).build());
    // stopped.getReason()：STOP_INITIATED=已发起 / NOTHING_RUNNING（非故障）/ ALREADY_TERMINAL / INVALID_PARAM
}
```

## 3. 方法参考

### 3.1 trigger — 异步触发

```java
SdkTriggerReply trigger(SdkTriggerRequest request)
```

- **受理即返**：accepted=true 时回执带 `batchId`/`recordIds`/`triggerRequestId` 三句柄（关系见 §5.3）且 `reason=ACCEPTED`；执行异步，结果靠 `queryExecution` 轮询。
- **参数域**：`qcType`（`SdkQcType` 11 值，见 §2 速查表）+ `instruments`（`List<SdkInstrument>`）——未知词汇编译期即写不出，不再有「字符串拼错运行期才炸」；跨度/人工核查需 `concentrationPpb`，多点/准确度需 `pointPercents`——合法性由 qcm 内部**与计划参数同一套校验器**判定（非法逐字段报错，不静默修正）。`*_CHECK_ONLY` 三个只检查类型不接受 `calibrationPolicy` 与校准段时长键（`calibrationTimeSeconds`、`verificationMaxWaitSeconds`、`verificationWindowSize`）。
- **单飞互斥**：任一时刻至多 1 个运行批次。并发触发被 BUSY 拒绝（见下表），SDK 不支持排队（`allowQueue=true` 直接拒）——排队/重试策略由消费方自持。
- **拒绝矩阵**（`accepted=false`，`reason` 为 `SdkReason` 枚举值；接口 `REASON_*` String 常量已删除，枚举取代）：

| reason（SdkReason） | 建行留痕 | 说明 |
|---|---|---|
| `BUSY_CONFLICT` | ✅ 批次 FAILED 行 | 有执行中任务；回执 recordIds 非空可查拒绝详情 |
| `EXECUTOR_TYPE_NOT_READY` | ✅ 批次 FAILED 行 | 执行器类型未接线（MULTI_ZERO_CHECK 未就绪） |
| `INVALID_PARAM` | 参数完整时 ✅ / 残缺时 ❌ | 逐字段错误在 message；残缺（qcType/仪器缺）或 operator 缺失时仅 reply+log |
| `QUEUE_NOT_SUPPORTED` | 参数完整时 ✅ / 残缺时 ❌ | allowQueue=true |

### 3.2 stop — 按句柄/全停（批次粒度，幂等）

```java
SdkStopReply stop(SdkStopRequest request)
```

- **寻址四选一**：`recordId` / `batchId` / `triggerRequestId`（标识键保持 String，给恰好一个，多键或全空=`INVALID_PARAM`）或 `allRunning=true`（「不管在跑什么都停」；无运行批次 → `NOTHING_RUNNING`，**非故障**）。
- **批次粒度**：一个批次一个执行流，按批内任一 recordId 停 = 停整批；回执带 batchId/recordIds/qcType/`List<SdkInstrument>`/startTime，停了什么一目了然。
- **幂等**：批次已终态或已在终止中 → `SdkReason.ALREADY_TERMINAL`，不改库（终态行的 end_time/结果是执行事实，重复 stop 零副作用）。
- **设备安全内置**：停止是协作式（不打断线程），composer 恢复链无条件执行（停气→关阀→ZERO_END/SPAN_END→气体消散→恢复采样），消费方无需也不能自行做设备收尾。
- **operator 必填**（见 §4.1）：缺失/空白 → `INVALID_PARAM`，不落痕。
- 终态仍经 `queryExecution` 轮询收敛；被停记录最终为 FAILED + resultEvaluation「流程被 {操作者} 手动终止」。

### 3.3 queryRunning — 运行中执行

```java
List<SdkRunningExecution> queryRunning()
```

单飞语义下至多 1 项（列表形态防未来并发策略变化）；空列表=无运行（非故障）。返回项的三个句柄即 `SdkStopRequest` 寻址键——「先看在跑什么再停」的入口。词汇域已枚举：`qcType`=`SdkQcType`、`instruments`=`List<SdkInstrument>`、`triggerSource`=`SdkTriggerSource`；batchId/triggerRequestId/triggerUser 保持 String。

### 3.4 queryExecution — 批次轮询

```java
SdkBatchState queryExecution(String batchId)
```

批次终态 = 批次内全部记录到达 `SUCCESS`/`FAILED`；`WAITING`/`RUNNING`/`STOPPING` 均为进行态。`records[]` 摘要含 `statusName`（类型 `SdkExecutionStatus`，**原中文名串已废，出英文枚举名**——消费方要中文展示自行 switch）与 resultEvaluation。batchId 为空或批次不存在抛 `IllegalArgumentException`。

### 3.5 getRecordDetail / queryResults / getExecutionResult — 结果读面

```java
SdkRecordDetail getRecordDetail(long recordId)          // 全量明细（阶段时间线+触发时快照）
List<SdkExecutionResult> queryResults(ResultFilter f)    // 批量过滤查询
SdkExecutionResult getExecutionResult(long recordId)     // 单记录强类型快照
```

- `queryResults`：`ResultFilter` 支持 begin/end/`qcType`（SdkQcType）/`instrument`（SdkInstrument）/`triggerSource`（SdkTriggerSource）/batchId/triggerRequestId 组合，**不能全空**（防全表扫）；命中超 500 行抛 IAE（消息带命中数，收窄时间窗）；结果按 start_time 降序；**不依赖报告任务跑过**（查询即补数）。
- **本版修复**：`ResultFilter.instrument` 同样枚举化——qcm 内部把 `SdkInstrument` 翻成存储码再下 SQL，修掉「消费方传字母名查空结果」的陷阱。
- `getExecutionResult` 是 `getRecordDetail` 的强类型升级（判定标量/关键参数快照/采样窗口/阶段时间线同构），外部仅凭 SDK 即可生成报告。
- **读路径成本口径（5.3.0 起）**：`measurement` 读路径含 `execution_log` JSON 解析（此前「零 JSON 解析」承诺只覆盖判定列/分钟列）；预算单行 ≤2ms、满页 500 行 ≤1s（JSON 解析主导），真栈页查询实测归 e2e 校核。

### 3.6 queryPlans — 计划设置目录（5.2.0 旧方法，已废弃）

```java
@Deprecated
List<SdkPlanSetting> queryPlans(SdkPlanStatus statusFilter)
```

**由 §3.7 的 `queryPlansByFilter(SdkPlanFilter)` 的 `statuses` 替代**：`queryPlans(null)` ≡ `statuses(EnumSet.of(ACTIVE, PAUSED))`；`queryPlans(X)` ≡ `statuses(EnumSet.of(X))`（实现已委托新方法，行为逐项等价并有锁测试）。5.2.0 已发版，为既有消费方保留，下个 major 删除。

旧语义（保留）：返回中性调度/检测项字段，协议字段名映射由调用方负责。`statusFilter` 精确匹配；**null=默认 ACTIVE+PAUSED**（已终结一次性计划不属于「当前设置」）。个别计划解析失败被跳过不整批失败。

### 3.7 计划管理 — createPlan / updatePlan / enablePlan / pausePlan / deletePlan / getPlan / queryPlansByFilter / runPlan

```java
SdkPlanSetting createPlan(SdkPlanRequest request, SdkOperator operator)   // request.planId 须为 null
SdkPlanSetting updatePlan(SdkPlanRequest request, SdkOperator operator)   // planId 必填；initialStatus 须为 null
SdkPlanSetting enablePlan(long planId, SdkOperator operator)              // PAUSED → ACTIVE
SdkPlanSetting pausePlan(long planId, SdkOperator operator)               // ACTIVE → PAUSED
void deletePlan(long planId, SdkOperator operator)
SdkPlanSetting getPlan(long planId)
List<SdkPlanSetting> queryPlansByFilter(SdkPlanFilter filter)             // 空条件=全部（含 FINISHED），不分页
SdkTriggerReply runPlan(long planId, SdkOperator operator)                // 忙即拒绝
```

**三段拼装请求**（`SdkPlanRequest` = 固定段 + 调度段 `schedule` + 执行参数段 `params`）：

- **固定段**：planId（null=创建）/ planName / qcType / instruments / planStartTime / planEndTime / durationOverrides（`Map<SdkDurationKey,Number>` 稀疏；值用 `Number` 而非整数——稳定度阈值类键可非整数，多点/准确度的序列键结构性不在本段、梯度点走 params 的 pointPercents）/ `initialStatus`（**仅创建语义**：null=ACTIVE、PAUSED=创建后即暂停、FINISHED 入口拒绝；**编辑必须为 null**——编辑不改状态，启停走 enablePlan/pausePlan）。
- **schedule（五选一，子类即形态，构造期拦截非法值）**：`OnceSchedule.immediate()`（创建即触发一次，页面「立刻执行」同语义；**与 initialStatus=PAUSED 互斥**，同传即拒）/ `OnceSchedule.at(instant)`（须晚于当前，保存校验器判）/ `DailySchedule.of(time)` / `WeeklySchedule.of(time, weekdays[, intervalWeeks 1-52])`（隔周相位锚=planStartTime 派生）/ `MonthlySchedule.of(time, monthDays 1-31)` / `IntervalSchedule.of(intervalDays 1-1000, time)`（锚点日由服务端从 planStartTime 墙钟日派生写入，**请求携带锚点即拒**）。各时刻字段 `LocalTime` 精确到分钟（秒/纳秒分量拒绝）。
- **params（按质控类型分型，`qcType` ↔ 子类全函数）**：形态把关在 SDK 保存入口（子类与 qcType 不匹配即 `IllegalArgumentException`，在保存校验器之前）；**字段不出现在子类上 = 该类型不可设**（如零点族无浓度字段、人工核查无校准策略字段），比运行期拒绝更早挡住。闭集（基类+8 final 子类、qcType→子类全函数、枚举值域↔校验器常量集）由锁测试守卫。

| params 子类 | 覆盖 SdkQcType | 类型专属字段（另有公共字段 flowRate / sameDayPriority 在基类） |
|---|---|---|
| ZeroParams | ZERO_CHECK / ZERO_CHECK_ONLY | calibrationPolicy（null=STANDARD；仅 ZERO_CHECK 可设，只检查形态提供即被保存校验拒） |
| MultiZeroParams | MULTI_ZERO_CHECK / MULTI_ZERO_CHECK_ONLY | calibrationPolicy（同上，仅 MULTI_ZERO_CHECK 可设）；浓度不可设（零点固定零气，无字段） |
| SpanParams | SPAN_CHECK / SPAN_CHECK_ONLY | concentration（**必填 >0**）/ manualZeroDrift（可空；有值=跨度漂移按「跨度−此值」判定且不再自动配对零点记录）/ calibrationPolicy（仅 SPAN_CHECK 可设） |
| AuditSpanParams | AUDIT_SPAN_CHECK | concentration（**必填 >0**）；无零点漂移与校准策略字段（结构上不可设） |
| MultiPointParams | MULTI_CHECK | pointPercents（可空=系统默认序列；% 量 0~100 严格升序 ≥2 项） |
| AccuracyParams | ACCURACY_CHECK | pointPercents（同上） |
| PrecisionParams | PRECISION_CHECK | —（轮次在 durationOverrides：precisionRounds） |
| ConversionParams | CONVERSION_CHECK | —（受检仪器锁 NOx；conversionRounds/gptTimeSeconds 在 durationOverrides） |

- **量字段口径**（计划参数与结果同守 D7「不让使用者猜单位」）：浓度=受检气种原生单位量（**CO→ppm、其余→ppb**；请求单位串须等于该气种原生单位 full string，错配即 IAE；保存入口换算成内部 ppb 落列——换算走单位体系比例，修约面在量工厂）；流量=`LiterFlowUnit.L_PER_MINUTE` 量（可空，提供则 ∈(0,50]）；梯度点=`RatioUnit.PERCENT` 量（0~100）。**回读的量为按规则修约后的规范形态**（ppb 2 位 / ppm 3 位 / 流量按落库原值标度），请求值与回读值 equals 须按规范位数给值。
- **读回 = 同一组对象 + 扁平双轨保留**：`getPlan`/`queryPlans*` 返回的 `schedule`/`params` 与保存请求**同形态对等**——其余 schedule/params 字段 equals（结构一致性由锁测试钉住），两处系统性例外：① INTERVAL 的读回多服务端锚 `IntervalSchedule.anchorDate`（请求侧恒 null，锚由 planStartTime 派生写入）；② 量字段以规范修约形态为准（ppb 2 位 / ppm 3 位 / 流量按落库原值标度），请求按规范位数给值即 equals。一次性立刻执行回读 `OnceSchedule.immediate()` 形态（at=null）。5.2.0 既有扁平字段**全部保留并标 `@Deprecated`** 指向 schedule/params 的对应读取点（A 方案：已发版契约不删；值与结构化对象同一次解析/同一批列值派生，扁平↔结构化一致性由锁测试保证，下个 major 统一删除）；`enabled`（是否启用）保留，= `status==ACTIVE`。注意两面的数值口径差异：扁平参数字段是落库原值（内部 ppb / L/min / 0~1 小数），结构化 params 是换算修约后的量（原生单位 / %）。
- **读→改→写**：`SdkPlanSetting.toRequest()` 把读回设置转成编辑请求（planId 非空），只携可编辑字段（固定段 + 同一组 `schedule`/`params` 对象；INTERVAL 锚点按请求形态置 null），运行时字段（status/enabled/nextFireTime/审计）与 `initialStatus` 不带入——改名等小改不必手工重拼三段；计划启停不经此，走 `enablePlan`/`pausePlan`：

```java
sdk.updatePlan(sdk.getPlan(id).toRequest().toBuilder().planName("新名").build(), operator);
```
- **enablePlan/pausePlan**：与页面「启用/暂停」同一 REST 状态机（单一事实源在 service，消息逐字一致）——不存在 → IAE；FINISHED → IAE；已处于目标状态 → IAE；启用=从当前时刻重算 next（不追补），暂停=nextFireTime 清空。
- **单一事实源**：createPlan/updatePlan 与 REST 保存同一套参数校验器，非法字段逐条以 `IllegalArgumentException` 报回（消息与 REST 逐字一致）；词汇全部 api 枚举，时刻字段 Instant。
- **失败语义**（异常通道 vs 回执通道按拒绝性质分）：

| 方法 | 情形 | 行为 |
|---|---|---|
| getPlan / updatePlan / deletePlan / runPlan / enablePlan / pausePlan | 计划不存在 | `IllegalArgumentException` |
| createPlan / updatePlan | 参数校验失败（含 durationOverrides 白名单/稳定度组合） | `IllegalArgumentException` 带逐字段校验消息 |
| createPlan 带 planId；updatePlan 缺 planId | 形态把关在 SDK 入口 | `IllegalArgumentException` |
| createPlan `initialStatus=FINISHED`；updatePlan 带 initialStatus | 初始状态形态把关 | `IllegalArgumentException` |
| createPlan `initialStatus=PAUSED` × `OnceSchedule.immediate()` | 立刻执行与初始暂停互斥（立刻模式创建即触发，无法建完即停；入口拦截、不触保存） | `IllegalArgumentException` |
| createPlan/updatePlan | params 子类与 qcType 不匹配 / params 缺失 / schedule 缺失 | `IllegalArgumentException`（入口形态把关） |
| createPlan/updatePlan | schedule 子类字段越界（monthDays 0/32、intervalDays 0/1001、intervalWeeks 0/53、带秒时刻等） | `IllegalArgumentException`（工厂构造期） |
| createPlan/updatePlan | 量单位错配（浓度非该气种原生单位/流量非 L/min/梯度点非 %）或量值缺失 | `IllegalArgumentException` |
| updatePlan / deletePlan | 计划正在运行 | **不拦**（计划是配置，在跑记录不受影响） |
| enablePlan / pausePlan | FINISHED 计划 / 已处于目标状态 | `IllegalArgumentException`（消息与 REST 逐字一致） |
| runPlan | FINISHED 计划 | `IllegalArgumentException`（沿 REST `run/{id}` 同一拒绝出口） |
| runPlan | 执行器忙 | 回执 accepted=false + `BUSY_CONFLICT`（批次已写 FAILED 终态留痕，三句柄可查） |
| runPlan | 执行器类型未接线 | 回执 `EXECUTOR_TYPE_NOT_READY` |

- **runPlan 忙即拒绝**：与页面立即执行同语义。当前无排队能力，排队属另案——不设排队参数，将来引入排队以新增重载的纯增量方式提供。
- runPlan 受理回执与 `trigger` 同构（batchId/recordIds/triggerRequestId，终态经 `queryExecution` 轮询）；操作者必填（缺失即 `IllegalArgumentException`，不落痕）。
- queryPlansByFilter(filter) 是唯一的计划目录查询：**目录语义**（空条件=全部含 FINISHED），planId/qcType/instrument/enabled/**statuses** 组合过滤。`statuses`（`Set<SdkPlanStatus>`，命中任一即返回）覆盖旧 `queryPlans(SdkPlanStatus)` 的两种用法——「当前有效计划」=`{ACTIVE, PAUSED}`；单元素集合同时下推 SQL 并由 SDK 内存复核，多元素只在内存筛（列是单值字符串）。`enabled` 是便捷谓词（true≡`{ACTIVE}`、false≡`{PAUSED, FINISHED}`），与 `statuses` 同给取交集。两者刻意不构成重载：既有契约允许 `queryPlans(null)`，重载会让既有消费方源码级二义。

**旧 → 新 JSON 形态变化表**（计划写载荷与读回的键名变化；e2e N1 期望重定以此为准）：

写载荷 `SdkPlanSave`（扁平，已删除）→ `SdkPlanRequest`（三段嵌套）：

| 旧扁平键（SdkPlanSave） | 新位置（SdkPlanRequest） | 形态变化 |
|---|---|---|
| planId / planName / qcType / instruments / planStartTime / planEndTime / durationOverrides | 固定段同名字段 | 不变 |
| — | initialStatus: SdkPlanStatus | **新增**（仅创建：null=ACTIVE、PAUSED=建完即停、FINISHED 拒） |
| scheduleType: "DAILY"/… | schedule.type()（派生） | 删除字段——调度形态由 5 个 schedule 子类承载（子类↔类型一一对应） |
| hour / minute（Integer 0-23/0-59） | Daily/Weekly/Monthly/Interval `Schedule.time: LocalTime` | 两整数 → LocalTime（精确到分钟，秒分量拒绝） |
| weekdays: Set\<Integer\>（1=周一..7=周日） | WeeklySchedule.weekdays: Set\<DayOfWeek\> | int 1-7 → DayOfWeek 枚举（类型即值域） |
| intervalWeeks（Integer 可空） | WeeklySchedule.intervalWeeks: int（1-52） | 可空 → int（缺省归一 1，与存量无键语义等价）；&gt;1 须 planStartTime |
| monthDays: Set\<Integer\>（1-31） | MonthlySchedule.monthDays: Set\<Integer\> | 值域不变，域校验收进子类工厂 |
| onceMode: "IMMEDIATE"/"SCHEDULED" | OnceSchedule.at 为 null ⇔ IMMEDIATE | String 模式词表删除（`immediate()` 工厂；at 空/非空即模式） |
| onceAt: Instant | OnceSchedule.at: Instant | 更名并挂到子类 |
| intervalDays（Integer 1-1000） | IntervalSchedule.intervalDays: int | Integer → int；**锚点日请求不收**（服务端从 planStartTime 派生，携带即拒） |
| concentrationPpb: BigDecimal（内部 ppb） | SpanParams / AuditSpanParams.concentration: SdkQuantity | 裸数 → 原生单位量（CO→ppm、其余→ppb，单位串错配即 IAE）；跨度/人工核查**必填**，其余类型无字段 |
| flowRateLpm: BigDecimal | SdkQcParams.flowRate: SdkQuantity（基类公共字段） | L/min 裸数 → 量（unit=`LiterFlowUnit.L_PER_MINUTE`） |
| pointPercents: List\<BigDecimal\>（0~1 小数） | MultiPointParams / AccuracyParams.pointPercents: List\<SdkQuantity\> | 0~1 小数 → 0~100 百分比量（unit=`RatioUnit.PERCENT`） |
| zeroResponseManualPpb: BigDecimal | SpanParams.manualZeroDrift: SdkQuantity | 更名+量（仅跨度族；其余类型无字段） |
| calibrationPolicy: String | Zero/MultiZero/Span `Params.calibrationPolicy: SdkCalibrationPolicy` | String → 枚举（STANDARD/CALIBRATE_LOW_DRIFT，null=STANDARD）；适用类型外无字段 |
| sameDayPriority: String | SdkQcParams.sameDayPriority: SdkSameDayPriority | String → 枚举（NONE/LOW/HIGH，null=NONE） |

读回 `SdkPlanSetting`（5.2.0 已发类型，A 方案双轨）——新增 schedule/params 结构化对象，既有扁平键全部保留（@Deprecated 指向结构化读取点）：

| 旧扁平键（5.2.0 既有，保留） | @Deprecated 指向 | 说明 |
|---|---|---|
| scheduleType / hour / minute / weekdays / monthDays / onceAt / intervalDays / anchorDate | `schedule`（各调度子类对应读取点：type()/getTime()/getWeekdays()/getMonthDays()/getAt()/getIntervalDays()/getAnchorDate） | 同一次解析派生，一致性锁测试；INTERVAL 锚点在 `IntervalSchedule.anchorDate`；立刻执行回读 at=null（onceAt 同为 null） |
| enabled | —（不废弃） | 保留原语义 = `status==ACTIVE` |
| calibrationPolicy / sameDayPriority（String） | `params` 的 `getCalibrationPolicy()` / `getSameDayPriority()`（api 枚举） | String 原值 ↔ 枚举名一致；null 缺省语义一致 |
| concentrationPpb（内部 ppb）/ flowRateLpm / pointPercents（0~1 小数）/ zeroResponseManualPpb | `params` 对应量字段 | **数值口径不同**：扁平=落库原值，结构化=换算修约量（原生单位 CO→ppm、流量 L/min、梯度点 0~100 %） |
| planId / planName / qcType / instruments / durationOverrides / planStartTime / planEndTime / status / nextFireTime / lastFireTime / createBy / updateBy / createTime / updateTime | —（不废弃） | 固定段与运行时字段，双面同名同义 |
| —（新增） | `schedule` / `params` | 5.3.0 新增结构化对象：与 SdkPlanRequest 同一组形态，其余字段 equals；两处系统性例外——INTERVAL 读回多服务端锚 anchorDate（请求恒 null）、量字段以规范修约形态为准 |

### 3.8 queryResultsByFilter(SdkResultQuery) — 按分型分页查询

```java
<M extends SdkMeasurement> List<SdkExecutionResult<M>> queryResultsByFilter(SdkResultQuery<M> query)
// SdkResultQuery.builder(Class<M>) —— M 是 7 个 measurement 形态之一
```

- **分型闭集**：`SdkMeasurement` 七形态（ZeroCheck/SpanCheck/MultiPoint/Precision/Accuracy/Conversion/AuditSpan）与 `SdkQcType` 一一对应（零点分型覆盖零点族四类型、跨度分型覆盖两跨度类型）；classpath 扫描锁测试守卫「集合恰为 7、子类 final、构造器非 public」，`SdkQcType` 与内部产品枚举常量集同样有锁。
- **分页契约**：页大小**必填**、上限 500（与既有 `queryResults(ResultFilter)` 同一常数，**超 500 在调用时抛 `IllegalArgumentException`**）、index **0 基**；返回页切片、**无总数**（短页即末页）；排序 `start_time desc, id desc`（时间键+id 全序，翻页不漏行/重行）。
- **条件**：timeRange（start_time 闭区间）/executionStatus/instrument/batchId/triggerRequestId/planId/qcType（子过滤，限分型对应子集，越界构造期即拒）；**无任何条件构造期即拒**（防全表扫）。
- 刻意不与 `queryResults(ResultFilter)` 构成重载（沿 `queryResultsByEndTime` 的 By 维度命名惯例）：消费方测试的 Mockito `any()` 裸匹配在重载下二义，两查询面互不构成重载才各自可裸匹配。
- `SdkExecutionResult<M>` 为既有结果快照的泛型视图（既有裸类型读方法不变）；行质控类型与分型不符的记录在 SQL 边界被类型码集圈掉，装配形态逐一校验（不符即 `IllegalArgumentException`）。

### 3.9 结构化结果（measurement）— 按质控类型分型的强类型读出

`SdkExecutionResult.getMeasurement()` 返回 7 个 final 分型之一；`measurementIfPresent()` 是 Optional 便利面。**失败/运行中的执行、历史遗留行（质控类型不在词汇域）、气种词汇外的存量行（如历史 PM 质控）→ measurement 为 null**（头字段照常），其余坏数据（非法分钟串/坏 JSON/词汇外值）照常抛 `IllegalArgumentException`。

**单位口径**（单一真相源=composer 量工厂 `QcQuantity.of`，5.2.0）：落库浓度一律 ppb（CO 亦然），measurement 浓度族输入恒 ppb、工厂按气种规则换算修约（**CO → ppm 3 位；SO₂/NO₂/NO/NOx/O₃ → ppb 2 位**）；百分比指标（跨度漂移/RSD/相对误差/转换效率）→ %；斜率/相关系数 → `unitless`；曲线拟合截距为浓度类只修约（ppb 示值拟合的落库口径，恒 ppb 3 位）。**设备系数截距按通道气种原生单位**：CO 通道 ppm 3 位、其余 ppb 3 位——composer 系数快照直读分析仪属性原值（`AbstractCalibrationFlow.readDeviceCoefficients`），CO 分析仪原生口径为 ppm，与曲线拟合截距不是一回事。每个 `SdkQuantity` 携带值+单位完整串+单位符号+位数四合一，`display()` 产出报告单元格文本（已修约值去尾零+空格+单位符号，无值空串）——与报告域展示串同一口径（逐字对锁测试），SDK 调用者复现报告文本不再自带拼串。**报告与 SDK 同源（D43 形态 A 已落地）**：质控报告的机器值与展示串均由 measurement 派生——`*_num`=`SdkQuantity.value`、格文本=`display()`（系数类格除外，见下「展示口径」），报告渲染层只剩排版（占位/时间格式/备注拼行），SDK 调用者凭 measurement + 头字段可完整复现报告。

**展示口径（上屏文本规则，2026-12-24 用户定稿）**：SDK 结构里的量永远带单位/位数，本节只管上屏文本。三条规则：① **系数不带单位**——斜率/相关系数/截距的显示位（报告关键参数表校准系数行、多点/准确度曲线 a/b/r 行、详情弹窗系数小表）一律**裸值**：已修约值去尾零、不拼单位符号，截距 CO 亦按分析仪原值裸显（不换算）；`display()` 本身不改（SDK 文本出口保留单位），报告/弹窗的系数类格走裸值出口（值文本去尾零、无单位），即「报告内系数类格按分析仪口径裸显」，与 `display()` 的口径差异在此写明；校准后系数 `modified=false` 时文本追加「（未修改）」。② **空值占位统一半角 `-`**——报告七类与详情弹窗的空值显示统一半角 `-`（量缺失格、系数不可读侧、占位形态格；原先混用 em dash/空串/「无」）；不可读原因只在 `unreadableReason` 字段承载、不上屏。占位规则在生成/读出侧生效，**存量已落库报告 JSON 不迁移**，页面按存量数据原样渲染。③ **详情弹窗系数小表与报告系数行同源**——REST 详情信封 `measurement.data.coefficients` 是系数展示的唯一入口（通道/校准前后斜率截距/modified/unreadableReason；存量行无 measurement 信封时整表落占位 `-`）。数值格位数与舍入不变（随量自带，斜率 2 位/相关系数 3 位/截距 3 位）。

**取数规则（读侧唯一入口定案）**：报告/SDK/REST 只经 `MeasurementAssembler` 一处装配。**执行日志优先**（flow 的权威产物，带时间与明细）；无日志（REST 人工录入 `add/edit` 直写列、legacy 存量）才回落记录列；子表（点表）按位排在日志之后（点表是列的派生序列面）。例外边界：跨度「配对零点」组（漂移值/记录 id/来源/公式）取**冻结列**为唯一真相——五列由编排器完成时成组快照，语义就是零点记录被改/被删也不丢。旧扁平字段面（`Judgement` 与头字段）继续取列原值不变（旧扁平字段原值冻结），与本装配互不影响。转换效率遗留键兜底（`efficiency`→`conversionEfficiency`）集中在装配一处，两面同源。

**各分型字段与数据源**（v2）：

| 分型（覆盖 SdkQcType） | 字段 | 数据源 |
|---|---|---|
| ZeroCheckMeasurement（ZERO_CHECK / ZERO_CHECK_ONLY / MULTI_ZERO_CHECK / MULTI_ZERO_CHECK_ONLY） | standardConcentration、reading（SdkTimedQuantity，带取值分钟）、zeroDrift、passLimit/calibLimit（SdkLimit，形状 SYMMETRIC）、verification（复测，适用门见下）、verificationStability（复测读数稳定度轨迹，与复测同门）、stability、coefficients | 判定键 stdValue/deviceValue/resultValue、判定限（log 优先列兜底）；取值分钟 log `deviceValueMinute` → 列；复测与稳定度轨迹取 execution_log；系数取 device_coeffs |
| SpanCheckMeasurement（SPAN_CHECK / SPAN_CHECK_ONLY） | 上列 + **配对零点组**：pairedZeroDrift/pairedZeroRecordId/pairedZeroPass/pairedZeroSource（SdkZeroDriftSource）；spanDrift（%）、driftFormula（SdkDriftFormula）、passLimit/calibLimit（形状 UPPER_ONLY）、verificationStability（与复测同门） | 配对零点组取冻结列（zero_response_ppb/zero_record_id/zero_response_source/drift_formula，成组快照唯一真相）；pairedZeroPass=配对零点记录行的 pass 列（经查询面装载，记录已删/未配对/人工录入 null）；漂移/判定限 log 优先 |
| MultiPointMeasurement（MULTI_CHECK） | points[]{percent（SdkQuantity，计划梯度点 0~1×100 成 %）、standardConcentration、reading(带分钟)、phaseStatus（SdkPhaseStatus，派生自 phaseTimelines 锁测试保证）、stability}、slope/intercept/correlation | log stdValues/deviceValues 优先、qcm_record_point 点表按位兜底；子表空（存量无行）时由日志序列按位构造 points；分钟/轨迹/相位时间线取 log（phaseCode=point_N）；percent 取受理快照 pointPercents（存量计划路径缺键为 null，不经指标修约——参数回显） |
| PrecisionMeasurement（PRECISION_CHECK） | rounds[]{gasKind（SdkGasKind）、standardConcentration（deviceStdGas）、readings[]（SdkTimedQuantity，composer 每轮落逐次读数与其分钟）、mean、stability}、readings（与 rounds 互斥：轮数不可定时全量逐次读数平铺，rounds 非空时为 null）、mean/standardDeviation/rsd、passLimit（UPPER_ONLY） | 轮分组（快照 durationOverrides.precisionRounds 优先，缺失回退轨迹长度；每轮恰一条读数）；**统计量/通过限/逐轮标气无列**（composer 判定键不产 resultValue/checkPassLimit，落列恒 null），execution_log 判定键（mean/standardDeviation/precision/checkRsd20Max/deviceStdGas）是唯一事实源；读数分钟取判定键 deviceValueMinutes（composer 已落） |
| AccuracyMeasurement（ACCURACY_CHECK） | points[]{percent、standardConcentration、reading、error、phaseStatus、stability}、relativeError、slope/intercept/correlation、zeroPointIncluded | 同多点；逐点误差=读数−标气（工厂修约）；zeroPointIncluded=首点为 0 浓度点（log 序列优先、点表兜底） |
| ConversionMeasurement（CONVERSION_CHECK） | standardConcentration、orig/rem{noReadings/noxReadings/noAverage/noxAverage/stability}、efficiency（%） | execution_log origNo*/remNo* 四组键（数据/分钟/轨迹/均值）；标气浓度取钢瓶档案冻结列按原单位换算；**效率位数 2 位**；**无 NO₂ 遗留字段**（composer 零产该键，D46 删除） |
| AuditSpanMeasurement（AUDIT_SPAN_CHECK） | checks[]{reading}（逐次核查全条目，reading.minute=核查时刻；人工录入行=单条目、时刻 null；无任何读数 null）、zeroDrift、settingConcentration（genGasConc ppm 设定值）与 standardConcentration（标气浓度）分列、spanDrift、passLimit（UPPER_ONLY） | composer 核查链=execution_log（result 列表全条目 checkData/checkTime、任务参数 genGasConc/concentrationPpb）；REST 人工录入行走列兜底（monitoringData/standardValue/zeroResponsePpb/calculatedValue/checkPassLimit）；checkTime 为 composer UTC 墙钟串（`yyyy-MM-dd HH:mm:ss`） |

**闭集词表（api 枚举，未知值 IAE 带原值）**：

| 枚举 | 值域（真实值取证） | 出现位置 |
|---|---|---|
| SdkPhaseStatus | COMPLETED / SKIPPED / ACTIVE / PENDING / FAILED（=composer PhaseExecutionStatus，常量集锁测试） | 多点/准确度 Point.phaseStatus（派生自头 phaseTimelines，跨源锁测试） |
| SdkGasKind | STANDARD_GAS（轮内读数对着哪种气；现流程每轮均为标气——零气轮形态真实出现时再扩词表） | Precision Round.gasKind |
| SdkGasChannel | SO2 / CO / NO / NOX / O3（=composer 系数通道词表：单通道 SO2/CO/O3，NOx 分析仪 NO/NOX 双通道；NOX 量化归 NO 气种——与质控气种 QcGas 是两回事，锁测试钉住关系） | SdkCoefficient.channel |
| SdkUnreadableReason | MISSING / UNSUPPORTED / UNREADABLE（=composer 系数 reason 词汇；null=可读无原因，互斥） | SdkCoefficient.unreadableReason |
| SdkStabilityOutcome | STABLE / UNSTABLE（有逐次评估时=原词 TIMEOUT 的等价表达）/ TIMEOUT（原词 TIMEOUT 但无逐次评估=超时收尾无评估）/ NOT_EVALUABLE（原词 STABLE 但无逐次评估=无可评估窗口）；覆盖 composer StabilityTrace.Outcome 原词（锁测试） | SdkStability.outcome |
| SdkZeroDriftSource | PAIRED / MANUAL（=记录列 zero_response_source 落库串；未减零点=字段 null，不设 NONE 死词） | SpanCheck.pairedZeroSource |
| SdkDriftFormula | SPAN_MINUS_ZERO / SPAN_ONLY（=composer CheckResult 常量与记录列 drift_formula；存量历史口径=null） | SpanCheck.driftFormula |
| SdkLimitKind | SYMMETRIC（零点族：\|x\| ≤ value）/ UPPER_ONLY（百分比族：x ≤ value） | SdkLimit.kind |

**哨兵契约（NaN/null 读数）**：序列内该条 `SdkTimedQuantity.value == null`、`minute` 照给、条目不丢（序列等长是消费方对齐的前提）；哨兵槽位的单位三元直取 composer 规则访问器 `concentrationUnit(QcGas)`/`concentrationDecimals(QcGas)`，不造量。单读数槽位（零点/跨度判定读数）值与分钟皆缺（存量缺键）→ 整槽 null——单读数位无对齐需求，空槽不冒充「有一条无值读数」。

**存量缺键**：execution_log/快照缺失的对应字段如实 null，不抛不伪造（如旧记录无稳定度轨迹 → stability null；无复测/校准相位未完成 → verification null；精密度快照无轮数且无轨迹 → rounds null）。

**只检查记录的校准后系数推导**（码 8/9）：只检查任务契约不下发自动校准，校准后系数快照 null 属「未发生校准、系数未动」而非不可读——装配面推导 after 逐键取校准前值（`modified` 按原值判定：校准后未回填天然为 false，消费方渲染「数值（未修改）」；异常数据如实报已修改），与记录详情读出同一规则面（族判定谓词唯一）。校准类记录（码 0/1）校准后 null=快照缺失/不可读，如实 null 不推导。

**复测适用门**：`verification` 与 `verificationStability` 仅在本记录「自动校准」相位实际执行并完成（时间线 calibration 行带结束时间且非 SKIPPED）才出值——与报告复测列同一门（同一 `hasCompletedCalibrationPhase` 实现）；未校准/按需跳过/存量记录为 null（不适用，不是没有读数）。

**稳定度不变量**（锁测试保证）：`samplingMinute` == `window` 末条 `minute`（窗口非空时）——「均值的时刻」就是它取值窗口的最新一分钟；窗口为空（NOT_EVALUABLE）时 samplingMinute 如实 null。记录级采样窗（头 samplingStartTime/EndTime）与逐点/逐轮取值窗口（各 SdkStability.window）是两级时间上下文，不混用。

**头部结构化量（工况层）**：`standardGas{source, no, concentration: SdkQuantity}`（标气钢瓶快照三样齐）与 `fullScaleQuantity: SdkQuantity`（统一 ppb 落列成量）为带单位的结构化等价物——**原值原单位、不经工厂换算**（换算修约面在 measurement 各分型 standardConcentration）；浓度量成量条件=值与单位列齐（O₃ 无钢瓶/未录入各字段如实 null）；浓度量位数=不换算读出的统一展示位数（同报告域 ReportValue.concentration 先例，值本身为落库原值未修约）。

**旧 → 新 JSON 形态变化表**（REST measurement 信封 / SDK measurement 的键名变化；e2e 期望重定以此为准）：

| 旧键（v1） | 新键（v2） | 形态变化 |
|---|---|---|
| reading: {value,unit,unitName,decimals} | reading: {minute, value: {…}} | 单点族判定读数包一层时标槽位；值与分钟皆缺（存量缺键）时整个 reading 为 null；有值无分钟得 `{minute:null, value:{…}}` |
| passLimit/calibLimit: {lower, upper} | passLimit/calibLimit: {value, kind} | 上下界双量 → 单量+形状（SYMMETRIC：对称展开语义；UPPER_ONLY：原 lower 本就 null） |
| zeroDrift（Span） | pairedZeroDrift | 更名（配对语义） |
| zeroDriftSource: "PAIRED"/"MANUAL"/null | pairedZeroSource: 同值枚举名 | String → 枚举名串 |
| —（Span 无） | pairedZeroRecordId / pairedZeroPass | 新增（原分别在 judgement.zeroRecordId 与配对零点记录行上） |
| driftFormula: "SPAN_MINUS_ZERO"/… | driftFormula: 同值枚举名 | String → 枚举名串 |
| phaseStatus: "COMPLETED"/… | phaseStatus: 同值枚举名 | String → 枚举名串（词汇域 COMPLETED/SKIPPED/ACTIVE/PENDING/FAILED；此前测试里出现过的 "DONE" 不在真实值域） |
| percent: 0.8（0~1 小数） | percent: {value: 80, …, unitName: "%"} | 0~1 小数 → 百分比量（×100，参数回显不经指标修约） |
| Round.gasKind: "SO2"（气种名） | gasKind: "STANDARD_GAS" | 词义改轮内气种角色（受检气种在头 instrument） |
| Round.readings: [{value,…}] | readings: [{minute, value: {…}}] | 逐次读数带分钟（composer deviceValueMinutes） |
| — | readings（分型顶层，与 rounds 互斥） | 新增：轮数不可定（快照与轨迹皆缺或与读数条数不符）时全量逐次读数平铺，内容不丢；rounds 非空时为 null |
| Round 无 | Round.standardConcentration | 新增（deviceStdGas） |
| AuditSpan reading: {…} | checks: [{reading: {minute, value}}] | 单值 → 逐次核查全条目列表（reading.minute=核查时刻）；人工录入行=单条目 |
| AuditSpan 无 | settingConcentration | 新增（genGasConc ppm 设定值，与 standardConcentration 分列） |
| stability.stable: true/false | stability.outcome: "STABLE"/"UNSTABLE"/"NOT_EVALUABLE"/"TIMEOUT" | 布尔 → 四值折叠：有评估按原词（TIMEOUT→UNSTABLE）；无评估 TIMEOUT→TIMEOUT、STABLE→NOT_EVALUABLE |
| — | verificationStability | 新增（复测读数稳定度轨迹，与复测同适用门；无复测/存量 null） |
| — | 头 failureDetail{errorMessage, resultMessage, missingDevices} | 新增（日志 statusMap 叙述细节；成功且无异常=null） |
| coefficient.channel: "NOX"/… | channel: 同值枚举名 | String → 枚举名串 |
| coefficient.slopeBefore/interceptBefore/slopeAfter/interceptAfter | before: {slope, intercept} / after: {slope, intercept} | 四平铺 → 前后两组 |
| coefficient.unreadableReason: "missing"/… | unreadableReason: 同值枚举名（大写） | String → 枚举名串 |
| coefficient.modified（按修约量判定） | modified（按原值判定） | 判定口径变化：修约假相等（如 1.00001→1.00002）由 false 变 true |
| 头 gasSource/gasNo/gasConcentration/fullScale | 头 standardGas{source,no,concentration} / fullScaleQuantity | 头字段保留（@Deprecated 指向新结构），新结构带单位成量 |
| — | SdkQuantity.display() | 方法非键：报告文本（去尾零+空格+单位）统一出口 |

**旧扁平字段 → measurement 映射（判定层 @Deprecated 清单）**：`Judgement` 是落库原值原单位面（浓度一律 ppb），值不变、仅标注废弃指向新结构；两个既有消费方零影响。

| Judgement 旧字段（@Deprecated） | measurement 对应项 |
|---|---|
| resultValue | 零点族 zeroDrift／跨度族 spanDrift／转换率 efficiency／精密度 rsd／准确度 relativeError／人工核查 spanDrift |
| stdValue | 各分型 standardConcentration |
| deviceValue | 单点族 reading |
| checkPassLimit / checkCalibLimit | passLimit / calibLimit（SdkLimit，kind 表达形状） |
| stdValues / deviceValues | points[].standardConcentration / points[].reading（Multi/Accuracy）、rounds[].readings（Precision） |
| slope / intercept / correlation | slope / intercept / correlation |
| deviceCoefficients | coefficients |
| zeroResponsePpb | SpanCheck pairedZeroDrift／AuditSpan zeroDrift |
| driftFormula | SpanCheck driftFormula（枚举化） |
| zeroRecordId | SpanCheck pairedZeroRecordId（本字段同步标 @Deprecated 指向） |
| deviceValueMinute | reading.minute、verification.minute、points[].reading.minute、window[].minute |
| stabilityOutcome | stability.outcome（TIMEOUT 等价表达为 UNSTABLE） |
| pass | **不标废弃**（判定事实——判定层过渡期唯一有效读点，measurement 无对应项） |

**REST 信封**（`GET /quality_control/records/{id}`）：响应在既有 `{code, msg, data:记录}` 之外新增顶层 `measurement: {type, data}`——`type` 为分型类名（如 `ZeroCheckMeasurement`）、`data` 为该分型结构化读出；无 measurement 两键 null。data 内记录字段集不变，api 类零 JSON 注解（信封由控制器装配）。枚举字段序列化为枚举名串。

## 4. DTO 参考（api 包，@Value/@Builder 不可变）

### 4.1 SdkOperator — 操作来源（trigger/stop 统一必填）

| 字段 | 约定 |
|---|---|
| `sourceType`（`SdkOperatorSource`） | `SCHEDULE`（计划调度）/ `REST_USER`（页面人工）/ `SDK_LOCAL`（本地集成）/ `PLATFORM`（远程平台）——闭域枚举化的既有先例 |
| `name` | **必填**：system / 登录账号 / 集成名 / 平台标识 |
| `ip`、`port` | 仅 PLATFORM 由网络边界填真实对端（SDK 进程内探测不到，靠调用方传入事实） |
| `remark` | 自由文本（平台任务号/工单号等，仅审计追溯） |

**displayOperator 拼平**（qcm 内部落 `trigger_user`/`updated_by`，varchar(100)）：PLATFORM 且 ip 非空 → `name@ip[:port]`；其余形态 → `name`。停止成功的 result_evaluation 即「流程被 {displayOperator} 手动终止」——操作留痕在记录行内，详情弹窗/列表可见。

### 4.2 触发族

- `SdkTriggerRequest`：`qcType`（**SdkQcType**）/ `instruments`（**List\<SdkInstrument\>**）/ concentrationPpb / pointPercents / flowRateLpm / `durationOverrides`（**Map\<SdkDurationKey,Number\>**，稀疏——只放要改的键；键值集=api 枚举，与计划参数时长键白名单同源，未知键枚举层即拒）/ `zeroResponseManualPpb`（内部 ppb，仅跨度族可设——空=按系统配对规则；非空=触发时不做系统配对、零点漂移来源记 MANUAL；零点类传入即 `INVALID_PARAM`，与计划保存同一校验器口径）/ **operator**（必填）/ allowQueue（必须 false）。
- `SdkTriggerReply`：accepted / `reason`（**SdkReason**，受理=`ACCEPTED`——受理也显式给 reason，消除 accepted/reason 双通道歧义）/ batchId / recordIds / triggerRequestId / message。

### 4.3 停止族

- `SdkStopRequest`：recordId / batchId / triggerRequestId / allRunning（寻址四选一，标识键保持 String）+ operator（必填）。
- `SdkStopReply`：accepted / `reason`（**SdkReason**：STOP_INITIATED / ALREADY_TERMINAL / NOTHING_RUNNING / RECORD_NOT_FOUND / INVALID_PARAM）/ message + 被停批次上下文（batchId / recordIds / `qcType`（**SdkQcType**）/ `instruments`（**List\<SdkInstrument\>**）/ startTime；NOTHING_RUNNING、RECORD_NOT_FOUND 时批次字段为 null）。
- `SdkRunningExecution`：batchId / recordIds / triggerRequestId / `qcType`（**SdkQcType**）/ `instruments`（**List\<SdkInstrument\>**）/ startTime / `triggerSource`（**SdkTriggerSource**）/ triggerUser（displayOperator 拼平串，String）。

### 4.4 其余

| DTO | 枚举型字段 | String/其余 |
|---|---|---|
| `SdkBatchState` | records[] 摘要：`instrument`（SdkInstrument）、`qcType`（SdkQcType）、`statusName`（**SdkExecutionStatus**，英文枚举名替代原中文名串） | batchId、terminal、resultEvaluation |
| `SdkExecutionResult` | `instrument`、`qcType`、`triggerSource`、`executionStatusName`（SdkExecutionStatus）、`failureReason`（**SdkFailureReason**，null=无结构化原因，普通文案在 resultEvaluation） | 判定标量+三子表快照+跨度漂移溯源（见下） |
| `SdkRecordDetail` | `instrument`、`qcType`、`triggerSource`、`executionStatusName`（SdkExecutionStatus）、`failureReason`（SdkFailureReason） | 阶段时间线+触发时快照 |
| `SdkPlanSetting` | `status`（**SdkPlanStatus**）、`qcType`（SdkQcType）、`instruments`（List\<SdkInstrument\>）、`schedule`（**SdkSchedule 五形态之一**，5.3.0 新增）、`params`（**SdkQcParams 八形态之一**，5.3.0 新增） | planName、有效期/触发时刻（planStartTime/planEndTime/nextFireTime/lastFireTime）、审计（createBy/updateBy/createTime/updateTime）、durationOverrides；**5.2.0 扁平字段保留 @Deprecated**（scheduleType/hour/minute/weekdays/monthDays/onceAt/intervalDays/anchorDate → schedule 对应读取点；calibrationPolicy/sameDayPriority/concentrationPpb/flowRateLpm/pointPercents/zeroResponseManualPpb → params；enabled 不废弃=status==ACTIVE），一致性锁测试、下个 major 删 |
| `SdkPlanRequest` | `qcType`（SdkQcType）、`instruments`（List\<SdkInstrument\>）、`initialStatus`（**SdkPlanStatus**，仅创建：null=ACTIVE、PAUSED=建完即停、FINISHED 拒）、`schedule`（**SdkSchedule 五选一**）、`params`（**SdkQcParams 八选一**，须为 qcType 对应子类） | planId（null=创建/非空=编辑）、planName、planStartTime/planEndTime（Instant）、durationOverrides（Map\<SdkDurationKey,Number\>）；量字段口径与分型表见 §3.7 |
| `SdkPlanFilter` | `qcType`（SdkQcType）、`instrument`（SdkInstrument）、`statuses`（**Set<SdkPlanStatus>**，命中任一；空=不过滤） | planId、enabled（Boolean：true=ACTIVE / false=非 ACTIVE / null=不过滤）；空条件=全部（含 FINISHED） |
| `SdkResultQuery` | `executionStatus`（SdkExecutionStatus）、`instrument`（SdkInstrument）、`qcType`（SdkQcType 子过滤，限分型子集） | begin/end（Instant）、batchId/triggerRequestId、planId（Long）、page(size, index)（0 基） |
| `SdkMeasurement` 族 | 7 个 final 形态（ZeroCheck/SpanCheck/MultiPoint/Precision/Accuracy/Conversion/AuditSpan）+ 嵌套 Point/Round/Phase/Check；量积木 `SdkQuantity`（值+单位串+单位符号+位数，`display()` 报告文本）/`SdkTimedQuantity`/`SdkLimit`（值+形状）/`SdkCurveCoefficient`/`SdkStandardGas`/`SdkStability`（三值结局）/`SdkCoefficient` | 哨兵读数 value=null、minute 照给、序列不丢条（§3.9） |
| `ResultFilter` | `qcType`、`instrument`、`triggerSource` | begin/end/batchId/triggerRequestId |

`SdkExecutionResult.Judgement`（判定层）的跨度漂移溯源四字段与记录列同语义：`deviceCoefficients`（`List<SdkDeviceCoefficient>`，设备校准系数快照——channel/slopeBefore/interceptBefore/slopeAfter/interceptAfter/reason，原值不修约，未做校准就没有校准后值）、`zeroResponsePpb`（所用零点漂移 ppb）、`driftFormula`（`SPAN_MINUS_ZERO`=已减零点漂移 / `SPAN_ONLY`=未减）、`zeroRecordId`（配对的零点记录 id，人工录入时为 null）；零点漂移来源对应记录列 `PAIRED`（系统配对，带 zeroRecordId）/ `MANUAL`（人工录入，无零点记录）。无快照的存量记录四字段如实为 null（不给空列表冒充「有」）。

`Judgement` 的取值分钟两字段同样直接取记录列、读路径零 JSON 解析：`deviceValueMinute`（`Instant`，判定读数所在的 ADM 分钟均值时标，完成时同事务冻结）、`stabilityOutcome`（`STABLE`=稳定取值 / `TIMEOUT`=超时取值，同稳定度评估轨迹 outcome 词汇）；旧记录两列为 null。`driftFormula` 与 `stabilityOutcome` 取值集虽封闭，仍按 `String` 承载：SDK 面只增不改（换枚举=新增 API 面且破坏既有消费方），词汇与 composer 侧字符串常量同源。**5.3.0 起判定层换算修约后的同源读出走 measurement（§3.9）**，判定层有对应项的字段已逐项标 `@Deprecated`（值=落库原值不变，映射见 §3.9 表）。

未列字段语义见 api 包 javadoc（真相源）。

**稳定度参数键说明**（§4.2 durationOverrides 七个稳定度键 `stableMaxWaitSeconds`/`stableWindowSize`/`stableThresholdPpb`/`verificationMaxWaitSeconds`/`verificationWindowSize`/`minuteDataPollSeconds`/`minuteDataGraceSeconds`）：取数为 ADM 分钟数据「稳定即停」，qcm 按与执行侧同款规则前置校验（等待下限随条数与宽限算出、条数 ≥2、阈值 >0、宽限 ≥ 查询间隔），违例整单拒绝并逐条给错。

**本版修复注记（仪器词汇域统一）**：历史版本仪器「入参=字母名、出参=存储数字码泄漏」，首个消费方实踩。本版 SDK 面仪器词汇全程 `SdkInstrument`，「枚举↔存储码」互译收在 qcm 装配边界（内部域/DB 列零改动），触发→回执→摘要→结果→明细往返一致；`ResultFilter.instrument` 过滤同步枚举化（转存储码后下 SQL）。

## 5. 横切语义

1. **单飞**：任一时刻至多 1 个运行批次（互斥闸+忙闸）。触发撞忙 → BUSY 拒绝留痕；消费方需要「必然执行」语义就在自己侧排队重试。
2. **受理-轮询模式**：trigger/stop 都是毫秒级受理回执，执行与设备恢复异步完成；终态判定统一走 `queryExecution`（轮询间隔建议 ≥5s，qcm 不推送事件）。
3. **三句柄关系**：一次触发受理 = 1 个 `batchId`（执行批次，数据分组）；本次每台受检仪器各一行 record（`recordIds`，单仪器 1:1、多仪器 1:N）；`triggerRequestId` = 这次触发动作的请求标识（受理→轮询→结果全程同一，偏请求追踪）。三者在 trigger 回执中一次给全，均为 String（开放标识不枚举化）。
4. **被停的判定**：终态 FAILED + `resultEvaluation` 含「手动终止」文案——需要区分「被停」与「失败」的消费方以此字段判别（无独立 STOPPED 终态；`STOPPING` 是进行态）。
5. **无数据 ≠ 正常**：queryResults 查不到行=无匹配执行，不是「通过」；BUSY/非法参数的拒绝批次也有 FAILED 行（可查拒绝原因），别把拒绝行当执行结果统计。
6. **词汇域翻译收口**：9 域闭域词汇的「api 枚举 ↔ qcm 内部存储」互译全部收在装配边界，mapper/编排器/DB 列/REST 前端零改动。入口枚举拒绝未知值；出口 DB 值译不出枚举 → `IllegalArgumentException` 带原值（不伪造不兜底）。

## 6. 消费方先例

当前外部 SDK 消费方 1 家——首个接入方实踩「入参仪器字母名、出参存储数字码」缺陷，本版词汇域重打型即该缺陷的根治，随本版拿新契约（签名级破坏，无存量负担）。接入时随任务补验「PLATFORM 形态 `来源：name@ip:port` 列表显示」回归项（qcm-requirements §10 待补验项）。

## 7. 兼容与演进原则

- api 包零第三方依赖由 guard 测试锁死（9 个词汇域枚举同受覆盖）；契约原则已修订为「**闭域词汇一律 api 枚举（编译期穷尽），开放文本/标识用 String**」——原「状态与枚举一律 String 常量」原则废止。外部类加载器仍无需可见 qcm 其余类。
- **本版为契约破坏性重打型**（签名级）：9 域 String→枚举、`queryPlans(String)`→`queryPlans(SdkPlanStatus)`、接口 8 个 `REASON_*` String 常量删除；`SdkReason` 增 `ACCEPTED`（受理显式）。升级消费方须一次性跟随。
- **未知值契约**：入口枚举天然拒绝未知值；出口 DB 值译不出枚举 → `IllegalArgumentException` 带原值，不伪造不兜底。
- DTO 为 `@Value/@Builder` 不可变：加字段=非破坏演进；消费方禁反射内部实现类（`QualityControlSdkImpl` 及以下非 api 类型随时可变）。
- 停止语义（批次粒度/幂等/NOTHING_RUNNING 非故障）与词汇域互译规则是契约级承诺，变更须升版本并在此手册同步。
