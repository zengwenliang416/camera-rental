<template>
  <view class="page" :style="staffPageStyle">
    <scroll-view scroll-y class="content">
      <staff-header title="回仓入库" @scanner="scanDevice" />
      <view class="card-head">
        <wd-button size="small" variant="plain" @click="openReturnTasks('RETURN')">
          今日回仓计划
        </wd-button>
        <wd-button size="small" variant="plain" @click="openReturnTasks('OVERDUE')">
          超期核对
        </wd-button>
      </view>
      <scan-banner
        title="扫描设备永久码"
        subtitle="扫描设备机身永久码，完成回仓登记"
        @click="scanDevice"
      />

      <view v-if="resolvedDevice" class="card">
        <view class="card-head">
          <text>已识别设备</text>
          <text class="tag">
            识别成功
          </text>
        </view>
        <view class="device-no">
          {{ resolvedDevice.deviceNo }}
        </view>
        <view class="muted">
          {{ resolvedDevice.equipmentModelCode }} · {{ deviceStatusLabel(resolvedDevice.status) }}
        </view>
        <view v-if="resolvedDevice.warehouseCode" class="muted">
          仓位 {{ resolvedDevice.warehouseCode }}
        </view>
      </view>

      <view class="hint">
        先登记实物收货，设备进入待检测；检测通过后才能恢复可租。
      </view>

      <view v-if="received.length" class="card">
        <view class="strong">
          本次已收 {{ received.length }} 台
        </view>
        <view v-for="item in received" :key="item.assignmentId" class="card-head">
          <text>{{ item.deviceNo }} · 待检测</text>
          <wd-button size="small" variant="plain" @click="openInspection(item)">
            去检测
          </wd-button>
        </view>
      </view>
      <view class="card">
        <view class="muted">
          备注（选填）
        </view>
        <wd-textarea v-model="note" :maxlength="200" show-word-limit placeholder="包装、配件或异常备注..." />
      </view>

      <wd-button variant="plain" block @click="manualFocus = true">
        无法识别，人工输入
      </wd-button>
      <view v-if="manualFocus" class="manual">
        <wd-input v-model="manualCode" placeholder="输入设备编号" clearable @confirm="resolveScannedDevice(manualCode)" />
        <wd-button variant="plain" :loading="resolving" @click="resolveScannedDevice(manualCode)">
          查询设备
        </wd-button>
      </view>
    </scroll-view>
    <view class="footer">
      <view v-if="!canSubmit" class="muted">
        {{ resolving ? '正在识别设备…' : !hasAccessByCodes(['rental:device:assign']) ? '当前账号没有回仓权限' : '请先扫描本次回仓设备' }}
      </view>
      <wd-button type="primary" block :disabled="!canSubmit" :loading="receiving" @click="receive">
        确认收货 · 继续扫下一台
      </wd-button>
    </view>
  </view>
</template>

<script lang="ts" setup>
import { useStaffPageStyle } from '@/hooks/useStaffPageStyle'
import type { RentalDevice } from '@/api/rental/device'
import { useToast } from '@wot-ui/ui/components/wd-toast'
import { computed, ref } from 'vue'
import { getDeviceScheduleDetail, lookupRentalDevice, receiveRentalDevice } from '@/api/rental/device'
import ScanBanner from '@/components/rental/scan-banner.vue'
import StaffHeader from '@/components/rental/staff-header.vue'
import { useStaffExceptionStore } from '@/store/staffException'
import { SCAN_NOTICE_DURATION, useStaffScanner } from '@/hooks/useStaffScanner'
import type { ScanResult } from '@/services/scanner'
import { extractDeviceNo } from '@/utils/staffScan'
import { deviceStatusLabel, staffError } from '@/models/rental/staffOperations'
import { useAccess } from '@/hooks/useAccess'

function openReturnTasks(queue: string) {
  uni.navigateTo({ url: `/pages-rental/tasks/index?queue=${queue}` })
}

const staffPageStyle = useStaffPageStyle()
definePage({
  style: {
    navigationStyle: 'custom',
  },
})
const toast = useToast()
const exceptions = useStaffExceptionStore()
const deviceNo = ref('')
const resolvedDevice = ref<RentalDevice>()
const note = ref('')
const receiving = ref(false)
const received = ref<Array<{
  deviceNo: string
  deviceId: number
  assignmentId: number
}>>([])
const manualFocus = ref(false)
const manualCode = ref('')
const resolving = ref(false)
const { hasAccessByCodes } = useAccess()
const canSubmit = computed(() => Boolean(resolvedDevice.value) && !resolving.value && !receiving.value && hasAccessByCodes(['rental:device:assign']))
async function resolveScannedDevice(raw: string, fromScan?: ScanResult) {
  const payload = String(raw || '').trim()
  if (!payload || resolving.value || receiving.value)
    return
  const previousDeviceId = resolvedDevice.value?.id
  resolving.value = true
  resolvedDevice.value = undefined
  deviceNo.value = ''
  try {
    const device = await lookupRentalDevice(payload.startsWith('CRD1|') ? payload : extractDeviceNo(payload), fromScan)
    if (previousDeviceId !== device.id) {
      if (note.value)
        toast.info('已切换设备，请重新填写本台设备备注')
      note.value = ''
    }
    resolvedDevice.value = device
    deviceNo.value = device.deviceNo
    manualCode.value = device.deviceNo
  } catch (error) {
    note.value = ''
    const message = staffError(error, '设备识别失败')
    exceptions.record({ kind: 'scan', title: '设备识别失败', detail: message, source: '扫码入库' })
    toast.warning({ msg: message, duration: SCAN_NOTICE_DURATION })
  } finally {
    resolving.value = false
  }
}
const { scan: scanDevice } = useStaffScanner(result => resolveScannedDevice(result.text, result), 'device')
function openInspection(item: {
  deviceId: number
  assignmentId: number
  deviceNo: string
}) {
  uni.navigateTo({ url: `/pages-rental/inspection/index?deviceId=${item.deviceId}&assignmentId=${item.assignmentId}&deviceNo=${encodeURIComponent(item.deviceNo)}` })
}
async function receive() {
  const device = resolvedDevice.value
  if (!device || !canSubmit.value)
    return
  receiving.value = true
  try {
    const detail = await getDeviceScheduleDetail(device.id)
    const assignment = detail.currentAssignment?.status?.startsWith('DISPATCHED') ? detail.currentAssignment : detail.latestAssignment
    if (!assignment?.id)
      throw new Error('没有可收货的出库记录，请核对设备')
    const result = await receiveRentalDevice(device.id, assignment.id, note.value.trim() || undefined)
    if (result.assignmentStatus === 'RETURNED')
      throw new Error('该轮次已完成回仓检测，无需重复收货')
    if (!received.value.some(item => item.assignmentId === result.assignmentId))
      received.value.unshift({ deviceId: device.id, deviceNo: device.deviceNo, assignmentId: result.assignmentId })
    resolvedDevice.value = undefined
    note.value = ''
    manualCode.value = ''
    toast.success('收货成功，待检测；可继续扫描')
  } catch (error) {
    toast.warning(staffError(error, '收货结果未确认，请重新查询设备'))
  } finally {
    receiving.value = false
  }
}
</script>

<style scoped>
.page {
  padding-top: var(--staff-status-bar-height, 0px);
  box-sizing: border-box;
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--staff-surface);
}
.content {
  flex: 1;
  min-height: 0;
  height: 0;
  padding: 12rpx 28rpx 24rpx;
  box-sizing: border-box;
}
.card {
  padding: 24rpx 0;
  border-bottom: 2rpx solid var(--staff-border);
}
.card-head {
  display: flex;
  justify-content: space-between;
  font-size: 24rpx;
}
.tag {
  padding: 4rpx 12rpx;
  color: var(--staff-info);
  background: var(--staff-info-soft);
  font-size: 20rpx;
}
.device-no {
  margin-top: 12rpx;
  font-size: 44rpx;
  font-weight: 800;
}
.muted {
  margin-top: 8rpx;
  color: var(--staff-muted);
  font-size: 24rpx;
}
.strong {
  margin-top: 6rpx;
  font-size: 32rpx;
  font-weight: 800;
}
.split {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 24rpx;
  margin-top: 20rpx;
}
.hint {
  margin: 16rpx 0;
  padding: 20rpx;
  color: var(--staff-info);
  background: var(--staff-info-soft);
  font-size: 24rpx;
}
.manual {
  margin-top: 12rpx;
}
.footer {
  margin-bottom: 110rpx;
  padding: 16rpx 28rpx calc(16rpx + env(safe-area-inset-bottom));
}
</style>
