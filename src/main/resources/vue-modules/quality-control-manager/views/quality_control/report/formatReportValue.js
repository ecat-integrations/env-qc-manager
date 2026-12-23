/**
 * 报告机器值渲染：数值与单位一律读后端下发的机器值兄弟键（<键>_num / <键>_unit），
 * 位数统一由后端 3 位 HALF_EVEN 修约保证，前端只展示、不写死位数。
 * 展示串键（<键>）仅作存量报告（尚无机器键）的回退，保证旧报告页面不变。
 */

/** 数字去尾零：与后端 stripTrailingZeros 对不超过 3 位小数的结果一致（400.0 → 400；23.785 → 23.785）。 */
function numberText(num) {
  return String(Number(num));
}

/** 拼数值 + 单位：单位缺失（如钢瓶档案缺失）时只出数字，不留尾随空格。 */
function withUnit(num, unit) {
  return unit ? numberText(num) + ' ' + unit : numberText(num);
}

/**
 * 标量单元格：obj[key_num] 为数字 → 去尾零 + 空格 + obj[key_unit]；
 * 为 null → 返回后端展示串 obj[key]：量缺失占位后端已写「-」（展示口径 D 表），列表结构性补空格仍为空串；
 * obj 无 key_num 属性 → 回退展示串 obj[key]（存量报告）。
 */
export function formatReportValue(obj, key) {
  const num = obj ? obj[key + '_num'] : undefined;
  if (num === undefined) {
    return obj ? obj[key] : undefined;
  }
  if (num === null) {
    return obj[key];
  }
  return withUnit(num, obj[key + '_unit']);
}

/**
 * 列表单元格：按下标取 <键>_num / <键>_unit 等长数组的同位元素；
 * 无机器键数组 → 回退展示串数组同下标（存量报告）。
 * 空位（null / undefined / 空串）统一 '-' 占位，各报告组件口径一致。
 */
export function formatReportListValue(obj, key, index) {
  const numArr = obj ? obj[key + '_num'] : undefined;
  if (!Array.isArray(numArr)) {
    const legacy = obj ? obj[key] : undefined;
    if (!Array.isArray(legacy)) {
      return '-';
    }
    const v = legacy[index];
    return v === null || v === undefined || v === '' ? '-' : String(v);
  }
  const num = numArr[index];
  if (num === null || num === undefined) {
    return '-';
  }
  return withUnit(num, (obj[key + '_unit'] || [])[index]);
}

/**
 * 「成对名目 + 编号」组合格通用修法（标气来源及编号、仪器名称及编号两格同用）：
 * 名目/编号两段各自 trim、滤掉空段与字面 null/undefined 段后以空格连接；
 * 两段皆无效（含后端来源写占位「未设置」而编号缺席的形态）只出「未设置」，不再拼出「未设置 null」残缺串。
 */
export function formatGasSourceInfo(source, no) {
  const parts = [source, no]
    .map(v => (v === null || v === undefined ? '' : String(v).trim()))
    .filter(v => v && v !== 'null' && v !== 'undefined');
  return parts.length ? parts.join(' ') : '未设置';
}

/**
 * 取值分钟小字（HH:mm）：直接取后端 ISO 串自带的本地时间部分——偏移量随串自带（站点业务时区），
 * 不做任何浏览器时区换算、不引日期库；串为空或无偏移量（如 UTC Z 形态）返回空串，调用处不渲染小字。
 */
export function minuteClock(iso) {
  if (typeof iso !== 'string') {
    return '';
  }
  const m = /T(\d{2}:\d{2}):\d{2}[+-]\d{2}:\d{2}$/.exec(iso);
  return m ? m[1] : '';
}
