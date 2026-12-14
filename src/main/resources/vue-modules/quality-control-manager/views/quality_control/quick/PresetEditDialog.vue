<template>
  <!-- 快捷质控预设维护：名称 + 浓度/供气流量/策略/零点漂移/百分比（与计划同词汇）；参数与质控类型由所属卡片带入不可改 -->
  <el-dialog :title="form.id ? '编辑快捷预设' : '新增快捷预设'" v-model="visible" width="640px" append-to-body
    @closed="onClosed">
    <el-form ref="formRef" :model="form" :rules="rules" label-width="130px" v-loading="submitting">
      <el-form-item label="监测参数">
        <el-tag>{{ parameterLabel }}</el-tag>
        <el-tag type="info" style="margin-left: 8px">{{ qcTypeLabel }}</el-tag>
      </el-form-item>
      <el-form-item label="预设名称" prop="presetName">
        <el-input v-model="form.presetName" maxlength="100" show-word-limit />
      </el-form-item>

      <template v-if="isSpanFamily">
        <el-form-item :label="'标气浓度 (' + concentrationUnit + ')'" prop="concentrationPpb">
          <el-input-number v-model="concentrationInput" :min="0.1" :precision="3" :step="10" />
          <span class="qc-quick-hint">{{ isCo ? 'CO 以 ppm 计，保存时换算为 ppb' : '必填，大于 0' }}</span>
        </el-form-item>
        <el-form-item v-if="form.qcType === 'span_check' || form.qcType === 'span_check_only'" label="设备零点漂移">
          <el-input-number v-model="zeroDriftInput" :precision="3" :step="0.1" />
          <span class="qc-quick-unit">{{ concentrationUnit }}</span>
          <div class="qc-quick-hint qc-quick-hint-block">可选：填写后跨度漂移按「跨度 − 此值」计算，不再自动配对零点记录</div>
        </el-form-item>
      </template>
      <el-form-item v-else-if="isPointPercentType" label="量程百分比序列" prop="pointPercentsText">
        <el-input v-model="form.pointPercentsText" placeholder="如 0,10,20,40,60,80（升序，至少 2 项）" style="width: 320px" />
        <div class="qc-quick-hint">按百分比显示（存为 0~1 小数）</div>
      </el-form-item>
      <el-form-item v-else-if="isZeroFamily" label="标气浓度">
        <el-input model-value="0" disabled style="width: 140px" />
        <span class="qc-quick-unit">零气</span>
      </el-form-item>

      <el-form-item label="供气流量 (L/min)" prop="flowRateLpm">
        <el-input-number v-model="form.flowRateLpm" :min="0.1" :precision="2" :step="0.5" />
      </el-form-item>
      <el-form-item v-if="policyApplicable" label="校准策略">
        <el-radio-group v-model="form.calibrationPolicy">
          <el-radio value="STANDARD">标准判定</el-radio>
          <el-radio value="CALIBRATE_LOW_DRIFT">低偏差也校准</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="启用">
        <el-switch v-model="enabledBool" />
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">确定</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue';
import { addQuickPreset, updateQuickPreset } from '@/api/quality_control/quick';

const { proxy } = getCurrentInstance();

const visible = ref(false);
const submitting = ref(false);
const formRef = ref();
const form = reactive({
  id: null, parameter: null, qcType: null, presetName: '', enabled: 1,
  concentrationPpb: undefined, flowRateLpm: 4.0, pointPercentsText: '', calibrationPolicy: undefined,
  zeroResponseManualPpb: undefined, remark: ''
});
const emit = defineEmits(['saved']);

const PARAM_LABELS = { '1': 'SO2', '2': 'NOx', '3': 'O3', '4': 'CO', 'MULTI': '多仪器' };
const QC_TYPE_LABELS = {
  zero_check: '零点检查及校准', zero_check_only: '零点只检查', span_check: '跨度检查及校准', span_check_only: '跨度只检查',
  multi_check: '多点校准', precision_check: '精密度检查', accuracy_check: '准确度检查', conversion_check: '转换效率检查',
  multi_zero_check: '多仪器零点检查及校准', multi_zero_check_only: '多仪器零点只检查'
};
const parameterLabel = computed(() => PARAM_LABELS[form.parameter] || form.parameter);
const qcTypeLabel = computed(() => QC_TYPE_LABELS[form.qcType] || form.qcType);
const isCo = computed(() => form.parameter === '4');
const isZeroFamily = computed(() => ['zero_check', 'zero_check_only', 'multi_zero_check', 'multi_zero_check_only'].includes(form.qcType));
const isSpanFamily = computed(() => ['span_check', 'span_check_only'].includes(form.qcType));
const isPointPercentType = computed(() => ['multi_check', 'accuracy_check'].includes(form.qcType));
const policyApplicable = computed(() => ['zero_check', 'span_check', 'multi_zero_check'].includes(form.qcType));
const concentrationUnit = computed(() => (isCo.value ? 'ppm' : 'ppb'));
// 表单值持展示单位（CO 为 ppm），保存换算 ppb；后端预设列恒 ppb（与计划浓度列同契约）
const concentrationInput = computed({
  get: () => (form.concentrationPpb == null ? undefined : (isCo.value ? Number((form.concentrationPpb / 1000).toFixed(3)) : Number(form.concentrationPpb.toFixed(3)))),
  set: v => { form.concentrationPpb = v == null ? undefined : (isCo.value ? Math.round(v * 1000 * 1000) / 1000 : v); }
});
const zeroDriftInput = computed({
  get: () => (form.zeroResponseManualPpb == null ? undefined : Number(form.zeroResponseManualPpb.toFixed(3))),
  set: v => { form.zeroResponseManualPpb = v; }
});
const enabledBool = computed({ get: () => form.enabled === 1, set: v => { form.enabled = v ? 1 : 0; } });

const rules = {
  presetName: [{ required: true, message: '预设名称不能为空', trigger: 'blur' }],
  concentrationPpb: [{ validator: (r, v, cb) => (isSpanFamily.value && (form.concentrationPpb == null || form.concentrationPpb <= 0)) ? cb(new Error('标气浓度必填且大于 0')) : cb(), trigger: 'change' }],
  flowRateLpm: [{ required: true, message: '供气流量必填', trigger: 'change' }],
  pointPercentsText: [{ validator: (r, v, cb) => {
    if (!isPointPercentType.value) return cb();
    const arr = parsePercents(v);
    if (!arr) return cb(new Error('百分比序列须为升序数字，至少 2 项，范围 0~100'));
    cb();
  }, trigger: 'change' }]
};

function parsePercents(text) {
  if (!text || !text.trim()) return null;
  const nums = text.split(/[,，\s]+/).map(Number);
  if (nums.some(n => !isFinite(n) || n < 0 || n > 100)) return null;
  for (let i = 1; i < nums.length; i++) if (nums[i] <= nums[i - 1]) return null;
  return nums.length >= 2 ? nums : null;
}

function open(preset) {
  form.id = preset?.id ?? null;
  form.parameter = preset?.parameter ?? null;
  form.qcType = preset?.qcType ?? null;
  form.presetName = preset?.presetName ?? '';
  form.enabled = preset?.enabled ?? 1;
  form.concentrationPpb = preset?.concentrationPpb != null ? Number(preset.concentrationPpb) : (isCo.value && isSpanFamily.value ? 40000 : undefined);
  form.flowRateLpm = preset?.flowRateLpm != null ? Number(preset.flowRateLpm) : (preset?.parameter === 'MULTI' ? 5.0 : 4.0);
  const pp = preset?.pointPercents ? JSON.parse(preset.pointPercents) : null;
  form.pointPercentsText = pp && pp.length ? pp.map(p => Math.round(p * 100)).join(',') : '';
  form.calibrationPolicy = preset?.calibrationPolicy || undefined;
  form.zeroResponseManualPpb = preset?.zeroResponseManualPpb != null ? Number(preset.zeroResponseManualPpb) : undefined;
  form.remark = preset?.remark ?? '';
  visible.value = true;
}

async function submit() {
  await formRef.value.validate();
  submitting.value = true;
  try {
    const payload = {
      id: form.id, parameter: form.parameter, qcType: form.qcType, presetName: form.presetName.trim(), enabled: form.enabled,
      concentrationPpb: isSpanFamily.value ? form.concentrationPpb : null,
      flowRateLpm: form.flowRateLpm,
      pointPercents: isPointPercentType.value && form.pointPercentsText ? JSON.stringify(parsePercents(form.pointPercentsText).map(p => p / 100)) : null,
      calibrationPolicy: policyApplicable.value ? form.calibrationPolicy : null,
      zeroResponseManualPpb: (isSpanFamily.value && form.zeroResponseManualPpb != null) ? form.zeroResponseManualPpb : null,
      remark: form.remark || null
    };
    if (form.id) await updateQuickPreset(payload); else await addQuickPreset(payload);
    proxy.$modal.msgSuccess('已保存');
    emit('saved');
    visible.value = false;
  } finally {
    submitting.value = false;
  }
}

function onClosed() {
  formRef.value?.resetFields();
}

defineExpose({ open });
</script>

<style scoped>
.qc-quick-hint { font-size: 12px; color: #909399; margin-left: 8px; }
.qc-quick-hint-block { display: block; margin: 4px 0 0; line-height: 1.5; }
.qc-quick-unit { margin-left: 8px; color: #606266; font-size: 13px; }
</style>
