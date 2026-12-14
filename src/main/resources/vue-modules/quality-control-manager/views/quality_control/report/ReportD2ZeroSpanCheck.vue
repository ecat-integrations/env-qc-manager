<!--仪器运行状况检查记录表-->
<template>
  <div class="report-d2">
    <div v-if="reportData.instrument_info && reportData.instrument_info.qc_stamp" class="qc-stamp" :class="'qc-stamp--' + reportData.instrument_info.qc_stamp">
      {{ reportData.instrument_info.qc_stamp === 'pass' ? '合格' : '不合格' }}
    </div>
    <h2 style="text-align: center;">{{ reportData.title }}</h2>
    <table class="report-table">
      <!-- 表头部分 -->
      <tbody>
      <tr>
        <td>仪器名称及编号</td>
        <td colspan="2">{{ formatGasSourceInfo(reportData.instrument_info.instrument_name, reportData.instrument_info.instrument_no) }}</td>
        <td>校准日期</td>
        <td colspan="2">{{reportData.instrument_info.report_date }}</td>
      </tr>
      <tr>
        <td>标气来源及编号</td>
        <td colspan="2">{{ formatGasSourceInfo(reportData.instrument_info.gas_source, reportData.instrument_info.gas_no) }}</td>
        <td>标气浓度</td>
        <td colspan="2">{{ formatReportValue(reportData.instrument_info, 'gas_concentration') }}</td>
      </tr>
      <tr>
        <td>使用满量程</td>
        <td colspan="5">{{ reportData.full_span }}</td>
      </tr>

      <!-- 校准点部分 -->
      <tr>
        <th rowspan="2">校准点</th>
        <th rowspan="2">开始时间</th>
        <th rowspan="2">结束时间</th>
        <th rowspan="2">标准浓度</th>
        <th>显示值</th>
        <th>标定值</th>
      </tr>
      <tr>
        <th>响应浓度</th>
        <th>响应浓度</th>
      </tr>
      <tr v-for="(point, index) in reportData.calibration_points" :key="index">
        <td>{{ point.point_name }}</td>
        <td>{{ point.start_time }}</td>
        <td>{{ point.end_time }}</td>
        <td>{{ formatReportValue(point, 'standard_concentration') }}</td>
        <td>
          {{ formatReportValue(point, 'display_value') }}
          <div v-if="minuteClock(point.display_value_minute)" class="report-minute-note">{{ minuteClock(point.display_value_minute) }}</div>
        </td>
        <td>
          {{ formatReportValue(point, 'calibration_value') }}
          <div v-if="minuteClock(point.calibration_value_minute)" class="report-minute-note">{{ minuteClock(point.calibration_value_minute) }}</div>
        </td>
      </tr>

      <!-- 零点漂移取值说明行（后端 span_zero_note：配对/人工/历史口径说明，多行以 \n 连接，无说明时后端写空串） -->
      <tr v-if="reportData.span_zero_note">
        <td colspan="6">
          说明：<template v-for="(line, i) in spanZeroNoteLines" :key="i">{{ line }}<br v-if="i < spanZeroNoteLines.length - 1" /></template>
        </td>
      </tr>

      <!-- 漂移部分 -->
      <tr>
        <td>零点漂移</td>
        <td colspan="5">{{ formatReportValue(reportData, 'zero_drift_result') }}</td>
      </tr>
      <tr>
        <td>跨度漂移(%)</td>
        <td colspan="5">{{ formatReportValue(reportData, 'span_80_drift_result') }}</td>
      </tr>

      <!-- 关键参数部分：正常范围占 2 列，便于长文案与后续列排版 -->
      <tr>
        <th class="kp-th-name">关键参数列表</th>
        <th class="kp-th-value">检查值</th>
        <th colspan="2" class="kp-th-range">正常范围</th>
        <th colspan="2" class="kp-th-remark">处理记录</th>
      </tr>
      <tr v-for="(param, index) in reportData.key_parameters" :key="index">
        <td class="kp-cell-name">{{ param.tName }}</td>
        <td class="kp-cell-value">{{ param.tValue }}</td>
        <td colspan="2" class="kp-cell-range">{{ param.tRange }}</td>
        <td colspan="2" class="kp-cell-remark">{{ param.tRemark }}</td>
      </tr>
      <tr>
        <td></td>
        <td></td>
        <td colspan="2"></td>
        <td colspan="2"></td>
      </tr>

      <!-- 备注部分 -->
      <tr>
        <td colspan="6" class="report-remark-cell">备注：{{ reportRemarkDisplay }}</td>
      </tr>
      <!-- 填表人和复核人部分 -->
      <tr>
        <td>填表人：</td>
        <td colspan="2">{{ reportData.filer || reportData.filler }}</td>
        <td>复核人：</td>
        <td colspan="2">{{ reportData.reviewer }}</td>
      </tr>
      </tbody>
    </table>
  </div>
</template>

<script setup>
import { computed, defineProps } from 'vue';
import { formatReportRemarkDisplay } from './formatReportRemarkDisplay.js';
import { formatReportValue, minuteClock, formatGasSourceInfo } from './formatReportValue.js';

const props = defineProps({
  reportData: {
    type: Object,
    required: true,

    default: () => ({
      // title: '默认标题',
      // calibration_points: [],
      // 其他默认值...
    })
  }
});

const reportRemarkDisplay = computed(() => formatReportRemarkDisplay(props.reportData && props.reportData.remark));

// 说明行按 \n 拆行渲染：说明串由后端以 \n 连接多行，直接插值会把换行折叠成一行
const spanZeroNoteLines = computed(() => String((props.reportData && props.reportData.span_zero_note) || '').split('\n'));
</script>

<style scoped>
/* 读数取值分钟小字：读数单元格下方 HH:mm（按串自带偏移的本地时间），无分钟不渲染 */
.report-minute-note {
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
}
tr {
  height: 40px;
}
.report-d2 {
  font-family: Arial, sans-serif;
  position: relative;
  width: 100%;
  max-width: 100%;
  box-sizing: border-box;
}

.report-remark-cell {
  text-align: left;
  white-space: pre-wrap;
  word-break: break-word;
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
  max-width: 100%;
  table-layout: fixed;
  border-collapse: collapse;
  margin-top: 10px;
  border: 2px solid #000;
}

.report-table .kp-th-name,
.report-table .kp-cell-name {
  width: 16%;
}

.report-table .kp-th-value,
.report-table .kp-cell-value {
  width: 14%;
}

.report-table .kp-th-range,
.report-table .kp-cell-range {
  width: 38%;
  word-break: break-word;
  white-space: normal;
  text-align: left;
}

.report-table .kp-th-remark,
.report-table .kp-cell-remark {
  width: 32%;
  word-break: break-word;
  white-space: normal;
  text-align: left;
}

.report-table th,
.report-table td {
  border: 1px solid #000;
  padding: 8px;
  text-align: center;
}

.report-table th {
  background-color: #f4f4f4;
}

/* 单元格内容垂直居中 */
.report-table td, .report-table th {
  vertical-align: middle;
}

/* 左对齐 */
.left-align {
  text-align: left;
}
</style>
