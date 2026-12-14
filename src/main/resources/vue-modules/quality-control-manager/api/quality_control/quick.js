import request from '@/utils/request'

// 查询快捷质控预设（enabledOnly=true 只取启用）
export function listQuickPresets(enabledOnly) {
  return request({
    url: '/quality_control/quick/presets',
    method: 'get',
    params: { enabledOnly: enabledOnly ? 'true' : 'false' }
  })
}

// 查询快捷质控预设详细
export function getQuickPreset(id) {
  return request({
    url: '/quality_control/quick/presets/' + id,
    method: 'get'
  })
}

// 新增快捷质控预设
export function addQuickPreset(data) {
  return request({
    url: '/quality_control/quick/presets',
    method: 'post',
    data: data
  })
}

// 修改快捷质控预设
export function updateQuickPreset(data) {
  return request({
    url: '/quality_control/quick/presets',
    method: 'put',
    data: data
  })
}

// 删除快捷质控预设
export function delQuickPreset(id) {
  return request({
    url: '/quality_control/quick/presets/' + id,
    method: 'delete'
  })
}

// 按预设一键发起（返回 BatchResult：accepted/batchId/recordIds/failureReason）
export function executeQuick(presetId, instruments) {
  return request({
    url: '/quality_control/quick/execute',
    method: 'post',
    data: { presetId, instruments: instruments || [] }
  })
}
