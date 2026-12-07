<!--分析仪转换效率测试记录表 - 表 D.6-->
<template>
  <div class="report-d6">
    <div v-if="info.qc_stamp" class="qc-stamp" :class="'qc-stamp--' + info.qc_stamp">
      {{ info.qc_stamp === 'pass' ? '合格' : '不合格' }}
    </div>
    <h2 style="text-align: center;">{{ reportData.title }}</h2>
    <table class="report-table">
      <tbody>
      <!-- 表头信息 -->
      <tr>
        <td colspan="4">仪器名称及编号：{{ reportData.instrument_info.instrument_name_and_no }}</td>
        <td colspan="4">测试时间：{{ reportData.instrument_info.report_date }}</td>
      </tr>
      <tr>
        <td colspan="4">标气来源及编号：{{ reportData.instrument_info.gas_source }}</td>
        <td colspan="4">
          标气浓度：<br>
          NO₂：{{ formatReportValue(reportData.instrument_info, 'no2_concentration') }}<br>
          NO：{{ formatReportValue(reportData.instrument_info, 'no_concentration') }}
        </td>
      </tr>

      <!-- 使用NO2标气进行转换效率测试 -->
      <tr>
        <th rowspan="4" class="section-header">使用NO₂标气进行转换效率测试</th>
        <th colspan="3"></th>
        <th>第一次</th>
        <th>第二次</th>
        <th>第三次</th>
        <th>平均值</th>
      </tr>
      <tr>
        <td colspan="3">氮氧化物分析仪读数</td>
        <td>{{ getArrayValue('orig_no2_datas', 0) }}</td>
        <td>{{ getArrayValue('orig_no2_datas', 1) }}</td>
        <td>{{ getArrayValue('orig_no2_datas', 2) }}</td>
        <td>{{ formatReportValue(reportData, 'orig_no2_avg') }}</td>
      </tr>
      <tr>
        <td colspan="3">NO₂读数</td>
        <td>-</td>
        <td>-</td>
        <td>-</td>
        <td>-</td>
      </tr>
      <tr>
        <td colspan="3">转换效率(%)</td>
        <td>-</td>
        <td>-</td>
        <td>-</td>
        <td>{{ formatReportValue(reportData, 'no2_efficiency') }}</td>
      </tr>

      <!-- 使用NO标气进行转换效率测试 -->
      <tr>
        <th rowspan="6" class="section-header">使用NO标气进行转换效率测试</th>
        <th colspan="2">校准仪中 O₃ 开/关</th>
        <th>氮氧化物分析仪读数</th>
        <th>第一次</th>
        <th>第二次</th>
        <th>第三次</th>
        <th>平均值</th>
      </tr>
      <!-- O3关 -->
      <tr>
        <td rowspan="2" class="o3-status">关</td>
        <td colspan="2">[NO]<sub>orig</sub></td>
        <td>
          {{ getArrayValue('orig_no_datas', 0) }}
          <div v-if="getMinuteValue('orig_no_datas', 0)" class="report-minute-note">{{ getMinuteValue('orig_no_datas', 0) }}</div>
        </td>
        <td>
          {{ getArrayValue('orig_no_datas', 1) }}
          <div v-if="getMinuteValue('orig_no_datas', 1)" class="report-minute-note">{{ getMinuteValue('orig_no_datas', 1) }}</div>
        </td>
        <td>
          {{ getArrayValue('orig_no_datas', 2) }}
          <div v-if="getMinuteValue('orig_no_datas', 2)" class="report-minute-note">{{ getMinuteValue('orig_no_datas', 2) }}</div>
        </td>
        <td>{{ formatReportValue(reportData, 'orig_no_avg') }}</td>
      </tr>
      <tr>
        <td colspan="2">[NOx]<sub>orig</sub></td>
        <td>
          {{ getArrayValue('orig_nox_datas', 0) }}
          <div v-if="getMinuteValue('orig_nox_datas', 0)" class="report-minute-note">{{ getMinuteValue('orig_nox_datas', 0) }}</div>
        </td>
        <td>
          {{ getArrayValue('orig_nox_datas', 1) }}
          <div v-if="getMinuteValue('orig_nox_datas', 1)" class="report-minute-note">{{ getMinuteValue('orig_nox_datas', 1) }}</div>
        </td>
        <td>
          {{ getArrayValue('orig_nox_datas', 2) }}
          <div v-if="getMinuteValue('orig_nox_datas', 2)" class="report-minute-note">{{ getMinuteValue('orig_nox_datas', 2) }}</div>
        </td>
        <td>{{ formatReportValue(reportData, 'orig_nox_avg') }}</td>
      </tr>
      <!-- O3开 -->
      <tr>
        <td rowspan="2" class="o3-status">开</td>
        <td colspan="2">[NO]<sub>rem</sub></td>
        <td>
          {{ getArrayValue('rem_no_datas', 0) }}
          <div v-if="getMinuteValue('rem_no_datas', 0)" class="report-minute-note">{{ getMinuteValue('rem_no_datas', 0) }}</div>
        </td>
        <td>
          {{ getArrayValue('rem_no_datas', 1) }}
          <div v-if="getMinuteValue('rem_no_datas', 1)" class="report-minute-note">{{ getMinuteValue('rem_no_datas', 1) }}</div>
        </td>
        <td>
          {{ getArrayValue('rem_no_datas', 2) }}
          <div v-if="getMinuteValue('rem_no_datas', 2)" class="report-minute-note">{{ getMinuteValue('rem_no_datas', 2) }}</div>
        </td>
        <td>{{ formatReportValue(reportData, 'rem_no_avg') }}</td>
      </tr>
      <tr>
        <td colspan="2">[NOx]<sub>rem</sub></td>
        <td>
          {{ getArrayValue('rem_nox_datas', 0) }}
          <div v-if="getMinuteValue('rem_nox_datas', 0)" class="report-minute-note">{{ getMinuteValue('rem_nox_datas', 0) }}</div>
        </td>
        <td>
          {{ getArrayValue('rem_nox_datas', 1) }}
          <div v-if="getMinuteValue('rem_nox_datas', 1)" class="report-minute-note">{{ getMinuteValue('rem_nox_datas', 1) }}</div>
        </td>
        <td>
          {{ getArrayValue('rem_nox_datas', 2) }}
          <div v-if="getMinuteValue('rem_nox_datas', 2)" class="report-minute-note">{{ getMinuteValue('rem_nox_datas', 2) }}</div>
        </td>
        <td>{{ formatReportValue(reportData, 'rem_nox_avg') }}</td>
      </tr>
      <!-- 转换效率 -->
      <tr>
        <td colspan="3">转换效率(%)</td>
        <td>-</td>
        <td>-</td>
        <td>-</td>
        <td>{{ formatReportValue(reportData, 'efficiency') }}</td>
      </tr>

      <!-- 结果评价 -->
      <tr>
        <td colspan="8">
          结果评价：
          <label><input type="checkbox" :checked="isPass" disabled> 合格</label>
          <label><input type="checkbox" :checked="!isPass" disabled> 不合格</label>
        </td>
      </tr>
      <tr>
        <td colspan="8">备注：{{ reportData.result_evaluation || '' }}</td>
      </tr>
      <tr>
        <td colspan="4">填表人：{{ reportData.filer || '' }}</td>
        <td colspan="4">复核人：{{ reportData.reviewer || '' }}</td>
      </tr>
      </tbody>
    </table>
  </div>
</template>

<script setup>
import { defineProps, computed } from 'vue';
import { formatReportValue, formatReportListValue, minuteClock } from './formatReportValue.js';

const props = defineProps({
  reportData: {
    type: Object,
    required: true
  }
});

const info = computed(() => props.reportData.instrument_info || {});

/** 数据数组单元格：统一走机器值列表渲染（读 <键>_num/<键>_unit 同位元素，无机器键回退展示串），空位沿组件 '-' 占位。 */
const getArrayValue = (key, index) => formatReportListValue(props.reportData, key, index);

/** 读数取值分钟小字（同位下标取 <键>_minute，按串自带偏移显示 HH:mm）：无分钟组或空位返回空串不渲染。 */
const getMinuteValue = (key, index) => minuteClock((props.reportData[key + '_minute'] || [])[index]);

/** 与后端 execution_log 中 statusMap/result.isPass 一致，不用中文备注推断。 */
const isPass = computed(() => {
  if (props.reportData.is_pass === true) {
    return true;
  }
  if (props.reportData.is_pass === false) {
    return false;
  }
  return info.value.qc_stamp === 'pass';
});
</script>

<style scoped>
/* 读数取值分钟小字：读数单元格下方 HH:mm（按串自带偏移的本地时间），无分钟不渲染 */
.report-minute-note {
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
}
.report-d6 {
  font-family: "SimSun", "宋体", Arial, sans-serif;
  padding: 20px;
  position: relative;
}

.qc-stamp {
  position: absolute;
  right: 24px;
  top: 16px;
  width: 86px;
  height: 86px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 800;
  letter-spacing: 2px;
  transform: rotate(-12deg);
  opacity: 0.92;
  pointer-events: none;
  border: 4px solid;
  font-size: 22px;
  z-index: 2;
}

.qc-stamp--pass {
  color: #0a7a32;
  border-color: rgba(10, 122, 50, 0.55);
  background: rgba(103, 194, 58, 0.12);
}

.qc-stamp--fail {
  color: #c0392b;
  border-color: rgba(192, 57, 43, 0.55);
  background: rgba(245, 108, 108, 0.12);
}

.report-table {
  width: 100%;
  border-collapse: collapse;
  margin-top: 10px;
}

.report-table th,
.report-table td {
  border: 1px solid #000;
  padding: 8px;
  text-align: center;
  vertical-align: middle;
}

.report-table th {
  background-color: #f0f0f0;
  font-weight: bold;
}

.report-table td {
  text-align: center;
}

.report-table tr:first-child td,
.report-table tr:nth-child(2) td {
  text-align: left;
}

.section-header {
  background-color: #e8e8e8;
  font-weight: bold;
  writing-mode: vertical-rl;
  text-orientation: upright;
  letter-spacing: 2px;
  padding: 10px 5px;
}

.o3-status {
  font-weight: bold;
  background-color: #f8f8f8;
}

.report-table tr:nth-last-child(3) td,
.report-table tr:nth-last-child(2) td,
.report-table tr:last-child td {
  text-align: left;
}

.report-table label {
  margin-right: 20px;
  cursor: default;
}

.report-table input[type="checkbox"] {
  margin-right: 5px;
}

sub {
  font-size: 0.8em;
  vertical-align: sub;
}
</style>
