<!--仪器精密度审核记录表-->
<template>
  <div class="report-d4">
    <div v-if="info.qc_stamp" class="qc-stamp" :class="'qc-stamp--' + info.qc_stamp">
      {{ info.qc_stamp === 'pass' ? '合格' : '不合格' }}
    </div>
    <h2 style="text-align: center;">{{ reportData.title }}</h2>
    <table class="report-table">
      <tbody>
      <tr>
        <td>仪器名称：{{ info.instrument_name }}</td>
        <td>仪器编号：{{ info.instrument_no }}</td>
        <td>审核日期：{{ info.report_date }}</td>
      </tr>
      <tr>
        <td>标气来源：{{ info.gas_source }}</td>
        <td>标气编号：{{ info.gas_no }}</td>
        <td>标气浓度：{{ formatReportValue(info, 'gas_concentration') }}</td>
      </tr>
      <tr>
        <td colspan="3">通入仪器标气浓度：{{ concSummary }}</td>
      </tr>
      <tr>
        <th>序号</th>
        <th colspan="2">仪器响应值</th>
      </tr>
      <tr v-for="(response, index) in (reportData.instrument_responses || [])" :key="index">
        <td>{{ index + 1 }}</td>
        <td colspan="2">
          {{ formatReportListValue(reportData, 'instrument_responses', index) }}
          <div v-if="minuteClock((reportData.instrument_responses_minute || [])[index])" class="report-minute-note">{{ minuteClock((reportData.instrument_responses_minute || [])[index]) }}</div>
        </td>
      </tr>
      <tr>
        <td colspan="3">相对标准偏差：{{ formatReportValue(reportData, 'relative_standard_deviation') }}</td>
      </tr>
      <tr>
        <td colspan="3">审核结果：{{ reportData.audit_result }}</td>
      </tr>
      <tr>
        <td colspan="3">备注：{{ remarkDisplay }}</td>
      </tr>
      <tr>
        <td>填表人</td>
        <td colspan="2">{{ reportData.filer }}</td>
      </tr>
      <tr>
        <td>复核人</td>
        <td colspan="2">{{ reportData.reviewer }}</td>
      </tr>
      </tbody>
    </table>
  </div>
</template>

<script setup>
import { defineProps, computed } from 'vue';
import { formatReportRemarkDisplay } from './formatReportRemarkDisplay.js';
import { formatReportValue, formatReportListValue, minuteClock } from './formatReportValue.js';

const props = defineProps({
  reportData: {
    type: Object,
    required: true
  }
});

const info = computed(() => props.reportData.instrument_info || {});

const remarkDisplay = computed(() => formatReportRemarkDisplay(props.reportData && props.reportData.remark));

const concSummary = computed(() => {
  const arr = props.reportData.gas_concentrations_input;
  if (!Array.isArray(arr) || arr.length === 0) {
    return '';
  }
  const cells = arr.map((_, index) => formatReportListValue(props.reportData, 'gas_concentrations_input', index));
  const first = cells[0];
  const allSame = cells.every((x) => x === first);
  return allSame ? first : cells.join('，');
});
</script>

<style scoped>
/* 读数取值分钟小字：读数单元格下方 HH:mm（按串自带偏移的本地时间），无分钟不渲染 */
.report-minute-note {
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
}
.report-d4 {
  font-family: Arial, sans-serif;
  position: relative;
}
.qc-stamp {
  position: absolute;
  right: 18px;
  top: 10px;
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
  text-align: left;
}
.report-table th {
  background-color: #f4f4f4;
}
</style>
