-- 质控管理 4.1.0：判定读数取 ADM 分钟均值（设计 3）、设备校准系数快照（设计 4）、跨度漂移减零点（设计 5）。
-- 内容自上而下：设备系数与零点溯源加列 → 人工录入列 → 列注释订正 → 分钟/稳定结论列 →
-- 存量计划时长键迁移（计数日志、同值改名、抬值、删废弃键）→ 质量类型字典维护；单文件不拆分。

-- 设计 4：设备校准系数快照（按通道分组的数组，元素字段同 composer DeviceCoefficient）
ALTER TABLE qcm_record ADD COLUMN device_coeffs jsonb;
COMMENT ON COLUMN qcm_record.device_coeffs IS '设备校准系数快照（分析仪自身的斜率/截距，非拟合结果）';

-- 设计 5：跨度记录的零点漂移溯源（均可空；仅跨度族记录且产生了判定事实时成组填写）
ALTER TABLE qcm_record ADD COLUMN zero_record_id bigint;
ALTER TABLE qcm_record ADD COLUMN zero_response_ppb numeric;
ALTER TABLE qcm_record ADD COLUMN zero_response_minute timestamptz;
ALTER TABLE qcm_record ADD COLUMN zero_response_source varchar(16);
ALTER TABLE qcm_record ADD COLUMN drift_formula varchar(32);
COMMENT ON COLUMN qcm_record.zero_record_id IS '跨度漂移所减零点漂移的来源零点记录 id（系统配对）；人工录入时为空';
COMMENT ON COLUMN qcm_record.zero_response_ppb IS '所用零点漂移（ppb，快照；零点记录被删也不丢）';
COMMENT ON COLUMN qcm_record.zero_response_minute IS '零点漂移的取值分钟（窗口起点）；人工录入时为空';
COMMENT ON COLUMN qcm_record.zero_response_source IS '零点漂移来源：PAIRED（系统配对）/ MANUAL（人工录入）';
COMMENT ON COLUMN qcm_record.drift_formula IS '跨度漂移公式：SPAN_MINUS_ZERO（减零点漂移）/ SPAN_ONLY（不减）；空=历史口径';

-- 设计 5 人工录入：计划级可选字段
ALTER TABLE qcm_plan ADD COLUMN zero_response_manual_ppb numeric;
COMMENT ON COLUMN qcm_plan.zero_response_manual_ppb IS '人工录入的设备零点漂移（ppb；仅跨度族计划可设；空=按系统配对规则）';

-- 列注释订正（init 已发布不改写，在此覆盖）：qcm_plan.qc_type 的类型清单补三个只检查类型；
-- qcm_record.quality_control_type 实存数字码（旧注释写「统一存类型名」与事实不符）
COMMENT ON COLUMN qcm_plan.qc_type IS '质控类型 code（QualityControlTypeEnum.name：zero_check/span_check/multi_check/precision_check/accuracy_check/conversion_check/audit_span_check + multi_zero_check + zero_check_only/span_check_only/multi_zero_check_only）';
COMMENT ON COLUMN qcm_record.quality_control_type IS '质控类型（存 QualityControlTypeEnum 的数字码，如 0=zero_check、1=span_check、8=zero_check_only、9=span_check_only）；多仪器零点两类记录落对应形态的单气零点码 0/8，multi 身份由 flow_type 溯源';

-- 设计 3：判定读数的取值分钟（完成时同事务冻结；按「参数 + 分钟」可在 ADM 历史原样复查，存量记录为空不回填）
ALTER TABLE qcm_record ADD COLUMN device_value_minute timestamptz;
COMMENT ON COLUMN qcm_record.device_value_minute IS '判定读数的取值分钟（ADM 分钟桶窗口起点）；存量记录为空';

-- 稳定结论（SDK 契约字段与「SDK 零 JSON 解析」只能靠列满足）
ALTER TABLE qcm_record ADD COLUMN stability_outcome varchar(16);
COMMENT ON COLUMN qcm_record.stability_outcome IS '判定读数的稳定结论：STABLE（稳定即停）/ TIMEOUT（到最长等待仍未稳定，取最后一条）；完成时冻结';

-- 设计 3：存量计划的参数键词汇迁移。先计数并写迁移日志（可按计数对账），再同值改名、删瞬时采样键。
DO $$
DECLARE
    n_stable  bigint; n_count bigint; n_interval bigint; n_vstable bigint; n_vcount bigint;
BEGIN
    SELECT count(*) FILTER (WHERE duration_overrides ? 'stableTimeSeconds'),
           count(*) FILTER (WHERE duration_overrides ? 'sampleCount'),
           count(*) FILTER (WHERE duration_overrides ? 'sampleIntervalSeconds'),
           count(*) FILTER (WHERE duration_overrides ? 'verificationStableTimeSeconds'),
           count(*) FILTER (WHERE duration_overrides ? 'verificationSampleCount')
      INTO n_stable, n_count, n_interval, n_vstable, n_vcount
      FROM qcm_plan
     WHERE duration_overrides IS NOT NULL;
    RAISE NOTICE 'qcm_plan.duration_overrides 迁移前计数: stableTimeSeconds=% sampleCount=% sampleIntervalSeconds=% verificationStableTimeSeconds=% verificationSampleCount=%',
      n_stable, n_count, n_interval, n_vstable, n_vcount;
END $$;

-- quartz 存量任务参数盘点（人工核查旧参数与五个废弃键）；参数载体唯一=invoke_target（纯位置值，
-- 参数名称从未入列，正常形态恒 0 条——本块只为「人工手改 invoke_target 填入名称」的极端情形留迁移日志线索）
DO $$
DECLARE n bigint;
BEGIN
    SELECT count(*) INTO n FROM sys_job
     WHERE invoke_target ~ '(readDataCount|readDataSpan|stableTimeSeconds|sampleCount|sampleIntervalSeconds|verificationStableTimeSeconds|verificationSampleCount)';
    RAISE NOTICE 'sys_job 旧参数任务数: %', n;
END $$;

-- 旧定时任务里的人工核查以位置参数调起（第 2 个 = 通气时长），新算法要求 t ≥ x×60 + 70 + 宽限（默认窗口 5 → 430 秒）；
-- 通气时长不足的任务升级后每次触发都会被稳定度规则拒绝。这里只读盘点并逐条点名，不改写位置参数：
-- 整改由操作员在定时任务管理里完成，发版说明同步提示。
DO $$
DECLARE r record; n bigint := 0;
BEGIN
    FOR r IN SELECT job_id, job_name, invoke_target,
                    (regexp_match(invoke_target, 'run\(''[^'']+'',\s*''([0-9]+(?:\.[0-9]+)?)'''))[1]::numeric AS gen_gas_time
               FROM sys_job
              WHERE invoke_target LIKE 'qualityControlCustomTask.run(%' LOOP
        IF r.gen_gas_time IS NOT NULL AND r.gen_gas_time < 430 THEN
            n := n + 1;
            RAISE NOTICE 'sys_job 人工核查任务通气时长不足新算法下限 430 秒，升级后触发会被拒绝，请改为 >=430（建议 600）: job_id=% job_name=% 通气时长=%', r.job_id, r.job_name, r.gen_gas_time;
        END IF;
    END LOOP;
    RAISE NOTICE 'sys_job 人工核查通气时长不足 430 秒的任务数: %', n;
END $$;

-- 同值改名：固定等待时长 → 取数最长等待（升级前新键不在白名单内，存量行不可能已有 stableMaxWaitSeconds）
UPDATE qcm_plan
   SET duration_overrides = (duration_overrides - 'stableTimeSeconds')
                            || jsonb_build_object('stableMaxWaitSeconds', duration_overrides -> 'stableTimeSeconds')
 WHERE duration_overrides ? 'stableTimeSeconds';

-- 低于合规下限的等待抬到下限：新算法要求 t ≥ x×60 + 70 + 宽限（默认 x=5、宽限 60 → 430 秒）。
-- 这类计划的原值在新算法下无法评估、留着只会在触发时被拒（升级兼容决策：抬到下限而不是留给触发时失败）；
-- 被抬值的计划逐条写日志，供发版说明列数。只处理数值与数值串：手改成的非数值不在这里猜值——保留原值并逐条写日志，
-- 该计划触发时由参数校验拒绝并报给用户；一行坏数据不得卡住整个域的升级（真库演练实证：直接 ::numeric 会让迁移整体回滚）。
DO $$
DECLARE r record; n bigint := 0; bad bigint := 0;
BEGIN
    FOR r IN SELECT id, plan_name, duration_overrides ->> 'stableMaxWaitSeconds' AS t
               FROM qcm_plan
              WHERE duration_overrides ? 'stableMaxWaitSeconds'
                AND (duration_overrides ->> 'stableMaxWaitSeconds') !~ '^[0-9]+(\.[0-9]+)?$' LOOP
        bad := bad + 1;
        RAISE NOTICE 'qcm_plan 等待时长为非数值，保留原值待触发时校验拒绝: id=% plan=% 原值=%', r.id, r.plan_name, r.t;
    END LOOP;
    RAISE NOTICE 'qcm_plan 等待时长非数值保留原值的计划数: %', bad;
    FOR r IN SELECT id, plan_name, duration_overrides ->> 'stableMaxWaitSeconds' AS t
               FROM qcm_plan
              WHERE duration_overrides ? 'stableMaxWaitSeconds'
                AND (duration_overrides ->> 'stableMaxWaitSeconds') ~ '^[0-9]+(\.[0-9]+)?$'
                AND (duration_overrides ->> 'stableMaxWaitSeconds')::numeric < 430 LOOP
        n := n + 1;
        RAISE NOTICE 'qcm_plan 等待时长抬到合规下限 430: id=% plan=% 原值=%', r.id, r.plan_name, r.t;
    END LOOP;
    RAISE NOTICE 'qcm_plan 被抬值计划数: %', n;
END $$;
UPDATE qcm_plan
   SET duration_overrides = jsonb_set(duration_overrides, '{stableMaxWaitSeconds}', to_jsonb(430))
 WHERE duration_overrides ? 'stableMaxWaitSeconds'
   AND (duration_overrides ->> 'stableMaxWaitSeconds') ~ '^[0-9]+(\.[0-9]+)?$'
   AND (duration_overrides ->> 'stableMaxWaitSeconds')::numeric < 430;

-- 删除四个瞬时采样键（稳定即停后无对应物）
UPDATE qcm_plan
   SET duration_overrides = duration_overrides - 'sampleCount' - 'sampleIntervalSeconds'
                            - 'verificationStableTimeSeconds' - 'verificationSampleCount'
 WHERE duration_overrides ?| ARRAY['sampleCount', 'sampleIntervalSeconds', 'verificationStableTimeSeconds', 'verificationSampleCount'];

-- 清空后的对象落 NULL（与保存链「空值落 null」同口径）
UPDATE qcm_plan
   SET duration_overrides = NULL
 WHERE duration_overrides = '{}'::jsonb;

-- 质量类型字典维护（跨域先例：qcm 基线写 sys_menu；时序由桥仓保证 ruoyi-sys 域先迁移）。
-- 记录列表类型列与筛选读字典 quality_control_type，而 ruoyi-sys 基线只有 0–6 且标签为旧名——
-- 只检查记录落码 8/9 后 dict-tag 空白、筛选下拉无新类型。0/1 标签改名与枚举显示名同口径
-- （2–6 旧标签不在本次需求内不动；码 7/10 不落记录列，不补）。
UPDATE sys_dict_data SET dict_label = '零点检查及校准' WHERE dict_type = 'quality_control_type' AND dict_value = '0';
UPDATE sys_dict_data SET dict_label = '跨度检查及校准' WHERE dict_type = 'quality_control_type' AND dict_value = '1';

-- 幂等补行（已手工补过的库重复执行不重复插）。dict_code 从主键自己的序列取号：
-- sys_dict_data.dict_code 由序列背书、字典管理 UI 的新增插入走 nextval——若迁移用「全表最大码+1」
-- 显式占码则序列不推进，升级后 UI 头两次新增即撞主键（真库演练实证）。从同一序列取号让序列随补行
-- 同步推进；WHERE NOT EXISTS 为假（值已存在）时不产生行、序列不被消耗，块保持幂等。
INSERT INTO sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time)
SELECT nextval(pg_get_serial_sequence('sys_dict_data', 'dict_code')), 8, '零点检查', '8', 'quality_control_type', NULL, 'default', NULL, '0', 'admin', now()
 WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'quality_control_type' AND dict_value = '8');

INSERT INTO sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time)
SELECT nextval(pg_get_serial_sequence('sys_dict_data', 'dict_code')), 9, '跨度检查', '9', 'quality_control_type', NULL, 'default', NULL, '0', 'admin', now()
 WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'quality_control_type' AND dict_value = '9');
