/**
 * 浓度十进制串修约（纯 ESM、零依赖、无 Vue）：逐位镜像后端 BigDecimal 语义——
 * `new BigDecimal(十进制串).setScale(n, mode).stripTrailingZeros().toPlainString()`。
 *
 * 应用场景：质控记录详情「过程展示」回放态。回放数据源是 ADM 历史接口，cell.value 是 ADM
 * 格式化的字符串（固定 3 位口径，如 "15.123"）；质控 5.1.0 起浓度小数位由统一配置源决定
 * （CO=ppm 3 位、SO₂/NO₂/NO/NOx/O₃=ppb 2 位、舍入 HALF_EVEN），位数与舍入模式经
 * live_process 载荷（concentrationDecimals/roundingMode）带出——位数真相源不下放前端，
 * 本模块只在展示边界（回放表格/曲线）做算术。
 *
 * 实现纪律：全程十进制串 + BigInt 商余，不经浮点——parseFloat/Math.round 有二进制误差
 * （0.145 在浮点域是 0.14499…），HALF_EVEN 平局必须落在十进制串上判断，与后端 QcMath
 * 「BigDecimal 域平局」同一口径。合法输入=无指数十进制串（可选符号，"15." 与 ".5" 合法，
 * 与 Java BigDecimal 非指数形态一致）；其余输入抛 Error 点名原文。
 */

/** Java RoundingMode 全部 8 种枚举名（live_process 载荷传 RoundingMode.name() 原文，大小写敏感） */
export const ROUNDING_MODES = Object.freeze([
  'UP', 'DOWN', 'CEILING', 'FLOOR', 'HALF_UP', 'HALF_DOWN', 'HALF_EVEN', 'UNNECESSARY'
]);

/** 合法十进制串：可选正负号 + 整数/小数位（无指数、无空白） */
const DECIMAL_STRING_RE = /^[-+]?(?:\d+(?:\.\d*)?|\.\d+)$/;

/** 小数位须为非负整数（对应 BigDecimal.setScale 的 scale ≥ 0 形态） */
function assertDecimals(decimals) {
  if (!Number.isInteger(decimals) || decimals < 0) {
    throw new Error('浓度修约小数位非法（须为非负整数）：' + String(decimals));
  }
}

/** 舍入模式须为 Java RoundingMode 枚举名（载荷即按 name() 传输） */
function assertMode(mode) {
  if (!ROUNDING_MODES.includes(mode)) {
    throw new Error('浓度修约舍入模式非法（须为 Java RoundingMode 枚举名）：' + String(mode));
  }
}

/** 十进制串 → { negative, unscaled(绝对值数字 BigInt), scale(小数位数) }；非法输入抛 Error 点名原文 */
function parseDecimal(text) {
  if (typeof text !== 'string' || !DECIMAL_STRING_RE.test(text)) {
    throw new Error('浓度修约输入不是合法十进制串：'
      + (typeof text === 'string' ? JSON.stringify(text) : String(text)));
  }
  const negative = text.startsWith('-');
  const body = (negative || text.startsWith('+')) ? text.slice(1) : text;
  const dot = body.indexOf('.');
  const scale = dot === -1 ? 0 : body.length - dot - 1;
  const digits = dot === -1 ? body : body.slice(0, dot) + body.slice(dot + 1);
  return { negative, unscaled: BigInt(digits), scale };
}

/**
 * 绝对值按 mode 舍入到 decimals 位（仅 scale > decimals 且被舍弃尾段非零才走到这里）：
 * 商 q = 截断后的高位、余 r = 被舍弃尾段，按 Java RoundingMode 判进位。
 */
function roundMagnitude(unscaled, scale, decimals, mode, negative, text) {
  // 除数 10^(scale-decimals) 用循环乘构造、不用 ** 指数：打包链会把 ** 降级为 Math.pow
  // （对实参 ToNumber），BigInt 实参当场抛 "Cannot convert a BigInt value to a number"，
  // 整张回放表崩（构建产物实证 Math.pow(10n,BigInt(t-A))）；*= 乘法不被改写，
  // BigInt 乘法语义与指数结果一致，循环次数=位数差（≤个位数量级）无性能顾虑
  let drop = 1n;
  for (let i = scale - decimals; i > 0; i--) {
    drop *= 10n;
  }
  const q = unscaled / drop;
  const r = unscaled % drop;
  if (r === 0n) {
    return q;
  }
  if (mode === 'UNNECESSARY') {
    throw new Error('UNNECESSARY 模式遇需要舍入的值（镜像 java.math.ArithmeticException: '
      + 'Rounding necessary）：' + JSON.stringify(text) + ' → ' + decimals + ' 位');
  }
  const twice = r * 2n;
  switch (mode) {
    case 'UP': return q + 1n;                            // 远离零（绝对值增大）
    case 'DOWN': return q;                               // 趋向零
    case 'CEILING': return negative ? q : q + 1n;        // 向 +∞：正数进位、负数截断
    case 'FLOOR': return negative ? q + 1n : q;          // 向 −∞：负数进位、正数截断
    case 'HALF_UP': return twice >= drop ? q + 1n : q;   // 平局远离零
    case 'HALF_DOWN': return twice > drop ? q + 1n : q;  // 平局趋向零
    case 'HALF_EVEN':                                    // 平局取偶数邻位
      if (twice > drop) {
        return q + 1n;
      }
      if (twice < drop) {
        return q;
      }
      return q % 2n === 0n ? q : q + 1n;
    default:
      // 入口已校验 mode ∈ ROUNDING_MODES，此分支不可达；命中=内部不变量破裂，显式炸出不静默
      throw new Error('浓度修约内部不变量破裂：未处理的舍入模式 ' + String(mode));
  }
}

/** 绝对值 BigInt + 小数位 → 展示串：小数位不足补零后去尾零（整数则连小数点一起去，0 无符号） */
function formatUnscaled(unscaled, scale, negative) {
  let s = unscaled.toString();
  if (scale > 0) {
    if (s.length <= scale) {
      s = '0'.repeat(scale + 1 - s.length) + s;
    }
    s = s.slice(0, s.length - scale) + '.' + s.slice(s.length - scale);
    s = s.replace(/0+$/, '').replace(/\.$/, '');
  }
  return negative && unscaled !== 0n ? '-' + s : s;
}

/**
 * 十进制串按给定小数位与 Java RoundingMode 修约，返回去尾零的十进制串。
 * 与后端 ReportFormatSupport.formatConcDisplayNumber 的 stripTrailingZeros().toPlainString()
 * 同口径（"15.5"@2 → "15.5"、"40.100"@3 → "40.1"、"-0.00" → "0"）。
 */
export function roundDecimalString(text, decimals, mode) {
  assertDecimals(decimals);
  assertMode(mode);
  const { negative, unscaled, scale } = parseDecimal(text);
  const rounded = scale <= decimals
    ? unscaled
    : roundMagnitude(unscaled, scale, decimals, mode, negative, text);
  return formatUnscaled(rounded, Math.min(scale, decimals), negative);
}

/** 同 roundDecimalString，返回 number（回放曲线数据用）：先在十进制串域修约再转数值，避免浮点先入误差 */
export function roundDecimalToNumber(text, decimals, mode) {
  return Number(roundDecimalString(text, decimals, mode));
}
