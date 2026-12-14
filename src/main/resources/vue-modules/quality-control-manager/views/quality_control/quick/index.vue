<template>
  <!-- 快捷一次性质控主面板：每个参数分组一条横向带（组头固定 + 组内预设紧凑卡片一行排开，放不下横向滚动不折行），整卡点击一键发起（与「执行一次」同链） -->
  <div class="app-container qc-quick">
    <el-row :gutter="12" class="qc-quick-head" align="middle">
      <el-col :span="12">
        <h4 class="qc-quick-title">快捷质控执行</h4>
        <span class="qc-quick-sub">按监测参数选择质控类型，使用预设默认参数一键发起；流程、日志、记录与任务管理「执行」一致</span>
      </el-col>
      <el-col :span="12" style="text-align: right">
        <el-tag v-if="executorFree === true" type="success" effect="plain">执行器空闲</el-tag>
        <el-tag v-else-if="executorFree === false" type="warning" effect="plain">执行器忙（有任务运行中）</el-tag>
        <el-button v-hasPermi="['quality_control:quick:edit']" icon="Refresh" @click="loadAll" :loading="loading">刷新</el-button>
        <el-button v-hasPermi="['quality_control:quick:edit']" type="primary" icon="Plus" @click="openCreate(null, null)">新增预设</el-button>
      </el-col>
    </el-row>

    <el-empty v-if="!loading && groups.length === 0" description="暂无预设，请先新增" />

    <div v-for="g in groups" :key="g.parameter" v-loading="loading" class="qc-quick-group">
      <div class="qc-quick-group-head">
        <span class="qc-quick-group-title">{{ g.label }}</span>
        <span class="qc-quick-group-count">{{ g.presets.length }} 个预设</span>
        <span v-if="g.hint" class="qc-quick-hint">{{ g.hint }}</span>
      </div>
      <div class="qc-quick-row">
        <div v-for="p in g.presets" :key="p.id" class="qc-quick-card" :title="qcTypeLabel(p.qcType)"
          :class="{ 'is-disabled': p.enabled !== 1, 'is-executing': executingId === p.id }"
          @click="onCardClick(p)">
          <div class="qc-quick-card-title">
            <!-- 卡名=预设名（用户可改名，自建预设按自己的名字辨认）；类型名作悬停提示 -->
            <span class="qc-quick-card-name">{{ p.presetName }}</span>
            <span v-if="p.enabled !== 1" class="qc-quick-off">已停用</span>
            <span class="qc-quick-card-ops">
              <el-button v-hasPermi="['quality_control:quick:edit']" class="qc-quick-card-edit" link size="small" icon="Edit"
                title="编辑预设" @click.stop="openCreate(p, null)" />
              <el-button v-hasPermi="['quality_control:quick:edit']" class="qc-quick-card-del" link size="small" icon="Delete"
                title="删除预设" @click.stop="onDelete(p)" />
            </span>
          </div>
          <div class="qc-quick-card-params">{{ cardSummary(p) }}</div>
        </div>
        <div class="qc-quick-card qc-quick-card-add" @click="openCreate(null, g)">
          <el-icon><Plus /></el-icon>
          <span>新增预设</span>
        </div>
      </div>
    </div>

    <PresetEditDialog ref="presetEditRef" @saved="loadAll" />

    <!-- 多仪器类型发起：选 1~4 台仪器 -->
    <el-dialog title="选择仪器并发起" v-model="multiVisible" width="480px" append-to-body>
      <el-alert type="info" :closable="false" show-icon :title="multiPreset ? multiPreset.presetName + '（多仪器零点检查，1~4 台）' : ''" />
      <el-checkbox-group v-model="multiInstruments" class="qc-quick-multi">
        <el-checkbox v-for="i in INSTRUMENT_OPTIONS" :key="i.value" :value="i.value">{{ i.label }}</el-checkbox>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="multiVisible = false">取消</el-button>
        <el-button type="primary" :disabled="multiInstruments.length === 0" :loading="executing" @click="confirmMulti">发起</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="QualityControlQuick">
import { computed, getCurrentInstance, onMounted, onUnmounted, ref } from 'vue';
import request from '@/utils/request';
import { listQuickPresets, executeQuick, delQuickPreset } from '@/api/quality_control/quick';
import PresetEditDialog from './PresetEditDialog.vue';

const { proxy } = getCurrentInstance();
const loading = ref(false);
const presets = ref([]);
const executorFree = ref(null);
const executing = ref(false);
const executingId = ref(null);
const presetEditRef = ref();
const multiVisible = ref(false);
const multiPreset = ref(null);
const multiInstruments = ref([]);
let freeTimer = null;

const GROUP_ORDER = ['1', '2', '3', '4', 'MULTI'];
const GROUP_LABELS = { '1': 'SO₂', '2': 'NO₂', '3': 'O₃', '4': 'CO', 'MULTI': '多仪器批量' };
const GROUP_HINTS = { MULTI: '多仪器零点检查：发起时选择 1~4 台仪器，共用一次零点流程、逐气判定' };
const QC_TYPE_LABELS = {
  zero_check: '零点检查及校准', zero_check_only: '零点只检查', span_check: '跨度检查及校准', span_check_only: '跨度只检查',
  multi_check: '多点校准', precision_check: '精密度检查', accuracy_check: '准确度检查', conversion_check: '转换效率检查',
  multi_zero_check: '多仪器零点检查及校准', multi_zero_check_only: '多仪器零点只检查'
};
const INSTRUMENT_OPTIONS = [
  { value: 'SO2', label: 'SO2' }, { value: 'NO2', label: 'NOx' }, { value: 'CO', label: 'CO' }, { value: 'O3', label: 'O3' }
];

const groups = computed(() => GROUP_ORDER
  .map(parameter => ({ parameter, label: GROUP_LABELS[parameter], hint: GROUP_HINTS[parameter] || '',
    presets: presets.value.filter(p => p.parameter === parameter) }))
  .filter(g => g.presets.length > 0 || true));

function qcTypeLabel(t) { return QC_TYPE_LABELS[t] || t; }
function isMultiType(t) { return t === 'multi_zero_check' || t === 'multi_zero_check_only'; }
function isZeroFamilyType(t) { return ['zero_check', 'zero_check_only', 'multi_zero_check', 'multi_zero_check_only'].includes(t); }
function isGradientType(t) { return t === 'multi_check' || t === 'accuracy_check'; }
function concDisplay(p) {
  // 预设浓度列恒 ppb；CO 展示 ppm（与计划页同口径）
  const v = Number(p.concentrationPpb);
  return p.parameter === '4' ? (v / 1000).toFixed(3) + ' ppm' : v.toFixed(3).replace(/\.?0+$/, '') + ' ppb';
}

/** 量程百分比段数：预设存了自定义梯度则返回点数，未存（走 composer 默认序列）返回 0。 */
function gradientPointCount(p) {
  try { const a = JSON.parse(p.pointPercents); return Array.isArray(a) ? a.length : 0; } catch (e) { return 0; }
}

/** 精密度/转换效率的轮数：只在预设 durationOverrides 显式带轮数时返回（UI 不填=后端默认轮数，卡片不出该段）。 */
function presetRounds(p) {
  const key = p.qcType === 'precision_check' ? 'precisionRounds' : 'conversionRounds';
  try {
    const o = JSON.parse(p.durationOverrides);
    return o && Number.isFinite(o[key]) ? o[key] : null;
  } catch (e) { return null; }
}

/** 卡片第二行参数摘要：段按预设字段有值才显示，「流量」一律称「供气」（与编辑弹窗同词汇）。 */
function cardSummary(p) {
  const parts = [];
  if (isZeroFamilyType(p.qcType)) {
    parts.push('零气');
  } else if (p.concentrationPpb != null) {
    parts.push('标气 ' + concDisplay(p));
  } else if (isGradientType(p.qcType)) {
    const n = gradientPointCount(p);
    parts.push(n ? '梯度 ' + n + ' 点' : '默认梯度');
  } else if (presetRounds(p)) {
    parts.push(presetRounds(p) + ' 轮');
  }
  if (p.flowRateLpm != null) parts.push('供气 ' + Number(p.flowRateLpm).toFixed(2) + ' L/min');
  return parts.join(' · ');
}

async function loadAll() {
  loading.value = true;
  try {
    const r = await listQuickPresets(false);
    presets.value = r.data || [];
  } finally {
    loading.value = false;
  }
}

async function refreshFree() {
  try {
    const r = await request({ url: '/quality_control/custom/is_executor_free', method: 'get' });
    executorFree.value = r.code === 200;
  } catch (e) {
    executorFree.value = null;
  }
}

function openCreate(preset, group) {
  // 新增：默认参数/类型由分组带入（组内首类型）；编辑：带入预设
  if (preset) { presetEditRef.value.open(preset); return; }
  const defaultType = group.parameter === 'MULTI' ? 'multi_zero_check'
    : (group.presets.length ? group.presets[0].qcType : 'zero_check');
  presetEditRef.value.open({ parameter: group.parameter, qcType: defaultType });
}

/** 整卡点击=一键执行（与原一键执行按钮同链）：停用卡不响应；执行中不叠加；无 run 权限整卡不响应（原按钮由 v-hasPermi 移除，卡片不可移除须 JS 侧同闸）。 */
function onCardClick(p) {
  if (p.enabled !== 1 || executing.value) return;
  if (!proxy.$auth.hasPermi('quality_control:quick:run')) return;
  onExecute(p);
}

async function onExecute(p) {
  if (isMultiType(p.qcType)) {
    multiPreset.value = p; multiInstruments.value = []; multiVisible.value = true; return;
  }
  await doExecute(p, []);
}

async function confirmMulti() {
  await doExecute(multiPreset.value, multiInstruments.value);
  multiVisible.value = false;
}

async function doExecute(p, instruments) {
  executing.value = true; executingId.value = p.id;
  try {
    const r = await executeQuick(p.id, instruments);
    const d = r.data || {};
    if (d.status === 'ACCEPTED') {
      proxy.$modal.msgSuccess('已受理，批次 ' + (d.batchId || ''));
    } else if (d.failureReason === 'EXECUTOR_BUSY_CONFLICT') {
      proxy.$modal.msgError('执行器忙，已有任务运行中');
    } else {
      proxy.$modal.msgError('触发被拒绝：' + (d.failureReason || d.status || '未知'));
    }
    await refreshFree();
  } finally {
    executing.value = false; executingId.value = null;
  }
}

async function onDelete(p) {
  await proxy.$modal.confirm('确认删除预设「' + p.presetName + '」？已发起的记录不受影响。');
  await delQuickPreset(p.id);
  proxy.$modal.msgSuccess('已删除');
  await loadAll();
}

onMounted(() => { loadAll(); refreshFree(); freeTimer = setInterval(refreshFree, 15000); });
onUnmounted(() => { if (freeTimer) clearInterval(freeTimer); });
</script>

<style scoped>
.qc-quick-head { margin-bottom: 12px; }
.qc-quick-title { margin: 0 0 4px; font-size: 18px; }
.qc-quick-sub { font-size: 12px; color: #909399; }
.qc-quick-group { margin-bottom: 16px; }
.qc-quick-group-head { display: flex; align-items: baseline; gap: 12px; margin-bottom: 8px; }
.qc-quick-group-title { font-size: 15px; font-weight: 600; }
.qc-quick-group-count { font-size: 12px; color: #909399; }
.qc-quick-hint { font-size: 12px; color: #909399; }
/* 组内卡片行：一组恒一行，放不下横向滚动、不折行 */
.qc-quick-row { display: flex; flex-wrap: nowrap; align-items: stretch; gap: 10px; overflow-x: auto; padding-bottom: 4px; }
.qc-quick-card {
  flex: 0 0 auto; box-sizing: border-box; min-width: 180px; height: 64px; padding: 8px 10px;
  border: 1px solid #ebeef5; border-radius: 6px; background: #fff; cursor: pointer;
  display: flex; flex-direction: column; justify-content: space-between;
  transition: border-color 0.2s, box-shadow 0.2s, transform 0.2s;
}
.qc-quick-card:hover { border-color: #409eff; box-shadow: 0 2px 8px rgba(64, 158, 255, 0.15); transform: translateY(-2px); }
.qc-quick-card.is-disabled { background: #fafafa; color: #909399; cursor: default; }
.qc-quick-card.is-disabled:hover { border-color: #ebeef5; box-shadow: none; transform: none; }
.qc-quick-card.is-executing { border-color: #409eff; }
.qc-quick-card-title { display: flex; align-items: center; gap: 6px; font-weight: 600; font-size: 13px; min-width: 0; }
.qc-quick-card-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.qc-quick-card-ops { flex: 0 0 auto; display: flex; gap: 2px; margin-left: auto; }
.qc-quick-card-params { font-size: 12px; color: #606266; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.qc-quick-off { flex: 0 0 auto; color: #e6a23c; font-weight: 400; }
.qc-quick-card-add {
  border: 1px dashed #dcdfe6; align-items: center; justify-content: center; flex-direction: row; gap: 6px;
  min-width: 120px; height: 64px; color: #909399; cursor: pointer;
}
.qc-quick-card-add:hover { border-color: #409eff; color: #409eff; }
.qc-quick-multi { display: flex; flex-direction: column; gap: 8px; margin-top: 12px; }
</style>
