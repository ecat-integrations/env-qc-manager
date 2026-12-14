-- 质控管理 4.2.0：阶段状态显式落库、快捷一次性质控预设表、快捷执行菜单与权限。
-- 内容自上而下：阶段状态列 → 快捷预设表 → 菜单与按钮权限；单文件不拆分。已发布的 V4.0.0/V4.1.0 不改写。

-- 阶段执行状态（composer PhaseExecutionStatus 枚举名）：COMPLETED/SKIPPED/ACTIVE/PENDING/FAILED。
-- 存量行为 NULL：读侧回退按 start_time/end_time 推导（唯一合法历史边界），新行一律显式落库。
ALTER TABLE qcm_record_phase ADD COLUMN IF NOT EXISTS phase_status varchar(20);
COMMENT ON COLUMN qcm_record_phase.phase_status IS '阶段执行状态（composer PhaseExecutionStatus 枚举名）；存量 NULL=按起止时间推导';

-- 快捷一次性质控预设：按（监测参数, 质控类型）唯一一行，维护默认执行参数；单参数类型 instruments 为空，
-- 多仪器类型 parameter 固定 'MULTI'（PG 唯一约束对 NULL 不生效）且 instruments 存仪器代码数组。
CREATE TABLE IF NOT EXISTS qcm_quick_preset (
    id                   bigserial      PRIMARY KEY,
    parameter            varchar(20)    NOT NULL,
    qc_type              varchar(40)    NOT NULL,
    preset_name          varchar(100)   NOT NULL,
    enabled              smallint       NOT NULL DEFAULT 1,
    concentration_ppb    numeric(18,6),
    flow_rate_lpm        numeric(8,2),
    point_percents       jsonb,
    duration_overrides   jsonb,
    calibration_policy   varchar(30),
    zero_response_manual_ppb numeric(18,6),
    instruments          jsonb,
    sort_order           int            NOT NULL DEFAULT 0,
    remark               varchar(500),
    create_by            varchar(64),
    create_time          timestamptz    NOT NULL DEFAULT now(),
    update_by            varchar(64),
    update_time          timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT uk_qcm_quick_preset UNIQUE (parameter, qc_type),
    CONSTRAINT ck_qcm_quick_preset_enabled CHECK (enabled IN (0, 1))
);
COMMENT ON TABLE qcm_quick_preset IS '快捷一次性质控预设：按监测参数×质控类型维护默认执行参数，发起时冻结进记录快照';
COMMENT ON COLUMN qcm_quick_preset.parameter IS '监测参数代码（ParameterEnum.code）；多仪器类型固定 MULTI';
COMMENT ON COLUMN qcm_quick_preset.qc_type IS '质控类型：枚举小写 name（QualityControlTypeEnum.name，与 qcm_plan.qc_type 同词表；校验/执行链按 name 比对，大写常量名不是合法值）';
COMMENT ON COLUMN qcm_quick_preset.instruments IS '多仪器类型的仪器代码数组（单参数类型为空）';

-- 内置默认预设：单参数四气各覆盖适用类型（浓度/流量/时长/策略按各类型默认），多仪器零点两类各一条，共 31 条。
-- qc_type 一律落小写 name（与 qcm_plan.qc_type 同词表）：执行校验链 validateQcType 按 name 等值比对，
-- 前端类型标签/零气族判定也以小写 name 为键——落大写常量名会让一键发起必被拒且面板退化。
INSERT INTO qcm_quick_preset (parameter, qc_type, preset_name, enabled, concentration_ppb, flow_rate_lpm, sort_order, remark)
VALUES
    ('1', 'zero_check',          'SO₂ 零点检查及校准', 1, NULL,     4.0, 10, '内置默认'),
    ('1', 'zero_check_only',     'SO₂ 零点只检查',     1, NULL,     4.0, 11, '内置默认'),
    ('1', 'span_check',          'SO₂ 跨度检查及校准', 1, 400,      4.0, 12, '内置默认'),
    ('1', 'span_check_only',     'SO₂ 跨度只检查',     1, 400,      4.0, 13, '内置默认'),
    ('1', 'multi_check',         'SO₂ 多点校准',       1, NULL,     4.0, 14, '内置默认'),
    ('1', 'precision_check',     'SO₂ 精密度检查',     1, NULL,     4.0, 15, '内置默认'),
    ('1', 'accuracy_check',      'SO₂ 准确度检查',     1, NULL,     4.0, 16, '内置默认'),
    ('2', 'zero_check',          'NO₂ 零点检查及校准', 1, NULL,     4.0, 20, '内置默认'),
    ('2', 'zero_check_only',     'NO₂ 零点只检查',     1, NULL,     4.0, 21, '内置默认'),
    ('2', 'span_check',          'NO₂ 跨度检查及校准', 1, 400,      4.0, 22, '内置默认'),
    ('2', 'span_check_only',     'NO₂ 跨度只检查',     1, 400,      4.0, 23, '内置默认'),
    ('2', 'conversion_check',    'NO₂ 转换效率检查',   1, NULL,     4.0, 24, '内置默认'),
    ('2', 'multi_check',         'NO₂ 多点校准',       1, NULL,     4.0, 25, '内置默认'),
    ('2', 'precision_check',     'NO₂ 精密度检查',     1, NULL,     4.0, 26, '内置默认'),
    ('2', 'accuracy_check',      'NO₂ 准确度检查',     1, NULL,     4.0, 27, '内置默认'),
    ('3', 'zero_check',          'O₃ 零点检查及校准',  1, NULL,     4.0, 30, '内置默认'),
    ('3', 'zero_check_only',     'O₃ 零点只检查',     1, NULL,     4.0, 31, '内置默认'),
    ('3', 'span_check',          'O₃ 跨度检查及校准', 1, 400,      4.0, 32, '内置默认'),
    ('3', 'span_check_only',     'O₃ 跨度只检查',     1, 400,      4.0, 33, '内置默认'),
    ('3', 'multi_check',         'O₃ 多点校准',       1, NULL,     4.0, 34, '内置默认'),
    ('3', 'accuracy_check',      'O₃ 准确度检查',     1, NULL,     4.0, 35, '内置默认'),
    ('3', 'precision_check',     'O₃ 精密度检查',     1, NULL,     4.0, 36, '内置默认'),
    ('4', 'zero_check',          'CO 零点检查及校准',  1, NULL,     4.0, 40, '内置默认'),
    ('4', 'zero_check_only',     'CO 零点只检查',     1, NULL,     4.0, 41, '内置默认'),
    ('4', 'span_check',          'CO 跨度检查及校准',  1, 40000,    4.0, 42, '内置默认'),
    ('4', 'span_check_only',     'CO 跨度只检查',     1, 40000,    4.0, 43, '内置默认'),
    ('4', 'multi_check',         'CO 多点校准',       1, NULL,     4.0, 44, '内置默认'),
    ('4', 'precision_check',     'CO 精密度检查',     1, NULL,     4.0, 45, '内置默认'),
    ('4', 'accuracy_check',      'CO 准确度检查',     1, NULL,     4.0, 46, '内置默认'),
    ('MULTI', 'multi_zero_check',     '多仪器零点检查及校准', 1, NULL, 5.0, 50, '内置默认；仪器在发起时选'),
    ('MULTI', 'multi_zero_check_only','多仪器零点只检查',    1, NULL, 5.0, 51, '内置默认；仪器在发起时选')
ON CONFLICT (parameter, qc_type) DO NOTHING;

-- 快捷执行菜单与按钮权限：沿用本域 V4.0.0 DO 块形态（C 行落库即停用作 F 按钮 parent，F 行启用；
-- parent_id 与本域其余质控菜单同源）。页面实体在 qcm vue-modules module-config.json。
DO $$
DECLARE
    p text;
    menu bigint;
BEGIN
    IF EXISTS (SELECT 1 FROM sys_menu WHERE menu_name = '快捷质控执行' AND menu_type = 'C') THEN
        SELECT menu_id INTO menu FROM sys_menu WHERE menu_name = '快捷质控执行' AND menu_type = 'C';
    ELSE
        INSERT INTO sys_menu(menu_name, parent_id, order_num, path, component, query, is_frame, is_cache,
                             menu_type, visible, status, perms, icon, create_time, update_time, remark)
        VALUES ('快捷质控执行', 2000, 60, 'quality_control_quick', 'quality_control/quality_control_quick/index', '', 1, 0,
                'C', '0', '1', 'quality_control:quick:list', 'date', now(), now(),
                'qcm 快捷一次性质控页（按参数×质控类型一键发起）；页面实体在 qcm vue-modules module-config.json')
        RETURNING menu_id INTO menu;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM sys_role_menu rm JOIN sys_menu m ON rm.menu_id = m.menu_id
                   WHERE rm.role_id = 1 AND m.menu_name = '快捷质控执行' AND m.menu_type = 'C') THEN
        INSERT INTO sys_role_menu(role_id, menu_id)
        SELECT 1, menu_id FROM sys_menu WHERE menu_name = '快捷质控执行' AND menu_type = 'C';
    END IF;

    -- 按钮权限（F）：list=预设列表/查询  run=一键发起  edit=维护预设（新增/修改/删除/启停）
    FOREACH p IN ARRAY ARRAY[
        'quality_control:quick:list',
        'quality_control:quick:run',
        'quality_control:quick:edit'
    ] LOOP
        IF NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = p AND menu_type = 'F') THEN
            INSERT INTO sys_menu(menu_name, parent_id, order_num, path, component, query, is_frame, is_cache,
                                 menu_type, visible, status, perms, icon, create_time, update_time, remark)
            VALUES (p, menu, 0, '', NULL, '', 1, 0,
                    'F', '0', '0', p, '#', now(), now(),
                    'qcm 快捷质控执行按钮权限(controller @PreAuthorize 对应)');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM sys_role_menu rm JOIN sys_menu m ON rm.menu_id = m.menu_id
                       WHERE rm.role_id = 1 AND m.perms = p AND m.menu_type = 'F') THEN
            INSERT INTO sys_role_menu(role_id, menu_id)
            VALUES (1, (SELECT menu_id FROM sys_menu WHERE perms = p AND menu_type = 'F'));
        END IF;
    END LOOP;
END $$;

-- 触发方式字典补「快捷触发」（TaskTypeEnum.QUICK=4）；dict_code 由序列背书（V4.1.0 同惯例）
INSERT INTO sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time)
SELECT nextval(pg_get_serial_sequence('sys_dict_data', 'dict_code')), 5, '快捷触发', '4', 'quality_control_task_type', NULL, 'default', NULL, '0', 'admin', now()
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'quality_control_task_type' AND dict_value = '4');
