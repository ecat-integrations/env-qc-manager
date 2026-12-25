# QCM SDK 5.3.0 设计清单（供审核）

> 范围：`com.ecat.integration.EnvQualityControlManagerIntegration.api` 包（`QualityControlSdk` 接口 + DTO/枚举）在 5.3.0 的全部新增与变更；依赖 composer 5.2.0 的量契约。手册正文见 `docs/sdk.md`（§3.7 计划管理、§3.8 分型分页、§3.9 结构化结果与展示口径）。

## 1. 设计目标与原则
| # | 原则 | 落地 |
|---|---|---|
| 1 | 一个有效数据项 = 值 + 时间 + 单位 + 位数 | `SdkQuantity`/`SdkTimedQuantity`；报告、REST、SDK 三面同源 |
| 2 | 报告与 SDK 的数据来源与结构是**一个** | `MeasurementAssembler` 为唯一取数入口（执行日志优先、列兜底、点表按位兜底），报告七类只渲染 measurement |
| 3 | 闭集词表用枚举，不用 String/boolean | 11 个 api 枚举；未知值 `IllegalArgumentException` |
| 4 | 不需要 public 的不 public | 工厂/装配器包内；api 包零第三方依赖（guard 测试锁） |
| 5 | 既有消费方零改动 | 旧扁平字段原值不动、`@Deprecated` 指向新结构（A 方案，下个 major 删）；新方法不与旧方法构成重载 |
| 6 | 失败语义明确 | 不存在/非法参数 → IAE 带原值；执行拒绝 → `SdkReason` 闭域回执 |

## 2. 公开面总览（67 个类）
- **入口**：`QualityControlSdk`（18 方法）。
- **计划**：`SdkPlanRequest`、`SdkPlanSetting`、`SdkPlanFilter`、`SdkPlanStatus`；调度 `SdkSchedule` + `OnceSchedule/DailySchedule/WeeklySchedule/MonthlySchedule/IntervalSchedule`；参数 `SdkQcParams` + `ZeroParams/MultiZeroParams/SpanParams/AuditSpanParams/MultiPointParams/AccuracyParams/PrecisionParams/ConversionParams`；`SdkCalibrationPolicy`、`SdkSameDayPriority`、`SdkScheduleType`、`SdkDurationKey`。
- **结果**：`SdkExecutionResult<M>`、`SdkMeasurement` + 7 个分型（Zero/Span/MultiPoint/Precision/Accuracy/Conversion/AuditSpan）、`SdkResultQuery<M>`、`ResultFilter`（旧）、`SdkRecordDetail`、`SdkBatchState`、`SdkRunningExecution`。
- **量积木**：`SdkQuantity`、`SdkTimedQuantity`、`SdkStability`、`SdkCoefficient`、`SdkCurveCoefficient`、`SdkLimit`、`SdkStandardGas`、`SdkFailureDetail`、`SdkDeviceCoefficient`（旧）。
- **执行回执**：`SdkTriggerRequest/Reply`、`SdkStopRequest/Reply`、`SdkReason`、`SdkExecutionStatus`、`SdkFailureReason`、`SdkTriggerSource`、`SdkOperator`、`SdkOperatorSource`、`SdkInstrument`、`SdkQcType`。
- **枚举**：`SdkQcType`(11)、`SdkPlanStatus`(ACTIVE/PAUSED/FINISHED)、`SdkCalibrationPolicy`、`SdkSameDayPriority`、`SdkScheduleType`、`SdkStabilityOutcome`(STABLE/UNSTABLE/NOT_EVALUABLE/TIMEOUT)、`SdkLimitKind`(SYMMETRIC/UPPER_ONLY)、`SdkPhaseStatus`(COMPLETED/SKIPPED/ACTIVE/PENDING/FAILED)、`SdkGasKind`(STANDARD_GAS)、`SdkZeroDriftSource`(PAIRED/MANUAL)、`SdkDriftFormula`(SPAN_MINUS_ZERO/SPAN_ONLY)、`SdkGasChannel`(SO2/CO/NO/NOX/O3)、`SdkUnreadableReason`(MISSING/UNSUPPORTED/UNREADABLE)、`SdkReason`(8)。

## 3. 计划 API（新增）
| 方法 | 作用 | 失败语义 |
|---|---|---|
| `createPlan(SdkPlanRequest, SdkOperator)` | 建计划 | 校验失败/`initialStatus=FINISHED`/「立刻执行 × 初始暂停」→ IAE |
| `updatePlan(SdkPlanRequest, SdkOperator)` | 改计划（`planId` 必填；只影响下次触发） | 不存在/缺 id/带 `initialStatus` → IAE |
| `enablePlan(long, SdkOperator)` / `pausePlan(long, SdkOperator)` | 启用/暂停（与 REST `PUT /plan/status/{id}/{enable\|pause}` 同状态机） | 不存在 → IAE；FINISHED 不可启用；同状态 → IAE |
| `deletePlan(long, SdkOperator)` | 删计划（单条） | 不存在 → IAE |
| `getPlan(long)` | 详情 | 不存在 → IAE |
| `queryPlansByFilter(SdkPlanFilter)` | planId/qcType/instrument/enabled/**statuses**(Set<SdkPlanStatus>) 任意组合，空=全部（含 FINISHED）；「当前有效计划」=`statuses={ACTIVE,PAUSED}` | — |
| `runPlan(long, SdkOperator)` | 立即执行（忙即拒绝，不排队） | 回执 `accepted=false` + `BUSY_CONFLICT` / `EXECUTOR_TYPE_NOT_READY`；FINISHED/不存在 → IAE |
| `queryPlans(SdkPlanStatus)` | 5.2.0 旧方法，**`@Deprecated`**：由 `queryPlansByFilter` 的 `statuses` 替代（null≡{ACTIVE,PAUSED}、X≡{X}，实现已委托） | — |

**`SdkPlanRequest`**（写载荷，三段拼装）：固定段 `planId/planName/qcType/instruments/planStartTime/planEndTime/durationOverrides(Map<SdkDurationKey,Number>)/initialStatus` + `schedule`（五选一，各子类只含自己的字段，构造期拦截值域）+ `params`（按质控类型八分型；量字段 `SdkQuantity`，浓度原生单位 CO→ppm 其余 ppb、流量 L/min）。`qcType` 与 `params` 子类不匹配 → IAE（`PlanKind` 闭集锁）。

**`SdkPlanSetting`**（读回）：5.2.0 已发版的 14 个扁平字段**全部保留**（废弃指路）+ 新增 `schedule`/`params` 同组对象 + 状态/触发时刻/审计；`enabled` 保留。读回差异：INTERVAL 的 `anchorDate` 由服务端派生；量字段为规范修约形态。

## 4. 结果 API
| 方法 | 作用 |
|---|---|
| `queryResultsByFilter(SdkResultQuery<M>)`（新） | 按 `Class<M>` 推 qcType 集，可选子过滤 qcType/timeRange/executionStatus/instrument/batchId/triggerRequestId/planId/分页（size 必填、上限 500、index 0 基、无总数）；返回 `List<SdkExecutionResult<M>>` |
| `getExecutionResult(long)` / `queryResults(ResultFilter)` / `queryResultsByEndTime` / `getRecordDetail` / `queryExecution` / `queryRunning` | 旧方法不变；结果对象新增 `measurement` |

**`SdkExecutionResult<M extends SdkMeasurement>`**：头字段（批次/触发/计划/类型/仪器实例/时间/状态/失败原因/判定 `pass`）+ `measurement`（失败/运行中/legacy/词汇外参数 → null）+ 新增 `standardGas{source,no,concentration:SdkQuantity}`、`fullScaleQuantity:SdkQuantity`、`failureDetail{errorMessage,resultMessage,missingDevices}`；旧扁平字段原值不动仅废弃（CO 仍为 ppb）。

**measurement 分型（v2）**：一切量 `SdkQuantity{value, unit, unitName, decimals}`，带时刻量 `SdkTimedQuantity{minute, value}`（哨兵位 value=null 保条），窗口聚合量伴随 `SdkStability{outcome, fluctuation, elapsed, samplingMinute, window}`，限值 `SdkLimit{value, kind}`，系数 `SdkCoefficient{channel, before/after: SdkCurveCoefficient{slope,intercept}, modified(按原值), unreadableReason}`。
- ZeroCheck：reading(带分钟)/standardConcentration/zeroDrift/passLimit/calibLimit(对称)/verification(适用门)/verificationStability/stability/coefficients
- SpanCheck：reading/standardConcentration/spanDrift(%)/pairedZeroDrift/pairedZeroRecordId/pairedZeroPass/pairedZeroSource/driftFormula/passLimit/calibLimit(单边)/verification/verificationStability/stability/coefficients
- MultiPoint / Accuracy：points[{percent, standardConcentration, reading(带分钟), error(准确度), phaseStatus, stability}]/slope/intercept/correlation（+relativeError/zeroPointIncluded）
- Precision：rounds[{gasKind, standardConcentration, readings(带分钟), mean, stability}]（与平铺 `readings` 互斥）/mean/standardDeviation/rsd/passLimit
- Conversion：standardConcentration/orig·rem{noReadings, noxReadings, noAverage, noxAverage, stability}/efficiency（NO₂ 转换器遗留列已删）
- AuditSpan：checks[{reading(分钟=checkTime)}]/settingConcentration/standardConcentration/zeroDrift/spanDrift/passLimit

## 5. 量契约（composer 5.2.0，SDK 不直接暴露）
`QcQuantity.of(QcGas|QcMetric…)` 为全系统唯一换算修约入口（DECIMAL64 先乘后除、HALF_EVEN）；无值场景用 `QcNumericRules.concentrationUnit(QcGas)/concentrationDecimals(QcGas)`。

## 6. REST 增量
计划列表 `enabled`/`instrument`（jsonb `@>`）；记录列表 `planId/batchId/triggerRequestId`；记录详情顶层 `measurement{type,data}` 信封；`PlanSaveDto` 结构护栏（长度规则单点在校验器）。

## 7. 兼容策略与证据
- 5.2.0 → 5.3.0 japicmp：红项 0（接口新增方法 11 条、`SdkExecutionResult` 泛型化、报告内部类重构共 150 条按台账承接，均有工作区外部消费方普查证据）。
- 既有消费方 neimenggu/sichuan：源码对 5.3.0 jar `javac` 0 错误（零改动）。
- 新方法不构成重载：`queryPlansByFilter`/`queryResultsByFilter`（既有契约允许 `queryPlans(null)`，重载会源码二义）。

## 8. 验证
845 单测；兼容门 PASS；一致性机检 0；e2e 20 条 lite 终局全绿（含 NEG 篡改有牙）：计划管理链 18/0、信封 10/0、列表筛选、详情弹窗系数小表 36/0、只检查家组、过程面板 14/0、转换/多点报告 UI、同栈回归轮（pairing + 跨度报告 + 机器值）。

## 9. 已知限制 / 后续
- 列表页与计划页的空值占位未统一（本批只统一报告七类 + 详情弹窗 + 过程面板）。
- 存量已落库报告 JSON 不迁移（旧含 `b_unit`/「无」/「—」，页面按存量数据原样渲染）。
- 兼容门台账按 identification 键豁免会掩盖「今后真删已废弃方法」（harness 待办）。
- 转换效率真流在池栈帽内不可达（ENV-GAP，注液兜底盖映射面）；D6 报告不写 qc_stamp（观察项）。
- 发版后批门：composer 10 条 p4-chain；QCM pairing tail + 4 条低影响条目。
