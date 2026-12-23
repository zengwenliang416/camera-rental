<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { useToast } from '@wot-ui/ui/components/wd-toast'
import { computed, ref } from 'vue'
import { addCarryTripLine, closeCarryTrip, getCarryTrip, getCarryTrips, openCurrentCarryTrip, removeCarryTripLine } from '@/api/rental/offline'
import type { CarryTrip, CarryTripLine, CarryTripSummary } from '@/api/rental/offline'
import { lookupRentalDevice } from '@/api/rental/device'
import { useAccess } from '@/hooks/useAccess'
import { useStaffPageStyle } from '@/hooks/useStaffPageStyle'
import { useStaffScanner } from '@/hooks/useStaffScanner'
import { businessToday } from '@/models/rental/mobileWorkbench'
import { carryTripCounts, carryTripOwners, carryTripPeriodLabel, deliveryLabel, formatApiDateTime, readableError } from '@/models/rental/offlineHandover'
import { deviceStatusLabel } from '@/models/rental/staffOperations'

definePage({ style: { navigationStyle: 'custom' } })

type Segment = 'MINE' | 'QUERY'
type MineTask = { kind: 'load' } | { kind: 'add' } | { kind: 'remove', deviceId: number } | { kind: 'close' }

const PAGE_SIZE = 50
const staffPageStyle = useStaffPageStyle()
const toast = useToast()
const { hasAccessByCodes } = useAccess()
const canCarry = hasAccessByCodes(['rental:device:assign'])
const segment = ref<Segment>(canCarry ? 'MINE' : 'QUERY')
const error = ref('')

const myTrip = ref<CarryTrip>()
const mineTask = ref<MineTask>()
const manual = ref('')

const queryDate = ref(businessToday())
const trips = ref<CarryTripSummary[]>([])
const tripTotal = ref(0)
const tripsLoading = ref(false)
const tripsLoaded = ref(false)
const ownerFilter = ref<number>()
const detail = ref<CarryTrip>()
const detailLoading = ref(false)
let tripPage = 0
let querySeq = 0

const shownTrip = computed(() => segment.value === 'MINE' ? myTrip.value : detail.value)
const counts = computed(() => carryTripCounts(shownTrip.value?.lines || []))
const removable = computed(() => segment.value === 'MINE' && canCarry && myTrip.value?.status === 'OPEN')
const owners = computed(() => carryTripOwners(trips.value))
const visibleTrips = computed(() => ownerFilter.value == null ? trips.value : trips.value.filter(trip => trip.ownerUserId === ownerFilter.value))

async function runMine(task: MineTask, fallback: string, work: () => Promise<void>) {
  if (mineTask.value) {
    toast.info('正在处理上一步，请稍后')
    return
  }
  mineTask.value = task
  error.value = ''
  try {
    await work()
  } catch (err) {
    error.value = readableError(err, fallback)
  } finally {
    mineTask.value = undefined
  }
}

function openMyTrip() {
  return runMine({ kind: 'load' }, '带货清单打开失败，请重试', async () => {
    myTrip.value = await openCurrentCarryTrip()
  })
}

function addDevice(raw: string) {
  const value = raw.trim()
  const trip = myTrip.value
  if (!value)
    return
  if (segment.value !== 'MINE' || trip?.status !== 'OPEN') {
    toast.info('请在“我的这一趟”进行中时扫码加入')
    return
  }
  return runMine({ kind: 'add' }, '加入清单失败，请重试', async () => {
    const device = await lookupRentalDevice(value)
    manual.value = ''
    if (trip.lines.some(item => item.deviceId === device.id)) {
      toast.info(`${device.deviceNo} 已在清单`)
      return
    }
    const line = await addCarryTripLine(trip.id, device.id)
    trip.lines = [line, ...trip.lines.filter(item => item.deviceId !== line.deviceId)]
    toast.success(`已加入 ${line.deviceNo}`)
  })
}

const { scan } = useStaffScanner(result => addDevice(result.text))

function removeDevice(line: CarryTripLine) {
  const trip = myTrip.value
  if (!trip)
    return
  return runMine({ kind: 'remove', deviceId: line.deviceId }, '移除失败，请重试', async () => {
    await removeCarryTripLine(trip.id, line.deviceId)
    trip.lines = trip.lines.filter(item => item.deviceId !== line.deviceId)
  })
}

async function closeTrip() {
  const trip = myTrip.value
  if (!trip || mineTask.value)
    return
  const result = await uni.showModal({ title: '结束这一趟', content: `本趟共 ${counts.value.total} 台，已交付 ${counts.value.delivered} 台。没交付的设备带回即可，不用办入库。确认结束？` })
  if (!result.confirm)
    return
  await runMine({ kind: 'close' }, '结束失败，请重试', async () => {
    myTrip.value = await closeCarryTrip(trip.id)
  })
}

async function loadTrips(more = false) {
  const seq = ++querySeq
  const pageNo = more ? tripPage + 1 : 1
  tripsLoading.value = true
  error.value = ''
  try {
    const page = await getCarryTrips({ date: queryDate.value, pageNo, pageSize: PAGE_SIZE })
    if (seq !== querySeq)
      return
    trips.value = more ? [...trips.value, ...page.list] : page.list
    tripTotal.value = page.total
    tripPage = pageNo
    tripsLoaded.value = true
  } catch (err) {
    if (seq === querySeq)
      error.value = readableError(err, '清单查询失败，请重试')
  } finally {
    if (seq === querySeq)
      tripsLoading.value = false
  }
}

function changeDate(event: { detail: { value: string } }) {
  queryDate.value = event.detail.value
  ownerFilter.value = undefined
  trips.value = []
  tripsLoaded.value = false
  void loadTrips()
}

async function openDetail(tripId: number) {
  if (detailLoading.value)
    return
  detailLoading.value = true
  error.value = ''
  try {
    detail.value = await getCarryTrip(tripId)
  } catch (err) {
    error.value = readableError(err, '清单明细获取失败，请重试')
  } finally {
    detailLoading.value = false
  }
}

function refreshDetail() {
  if (detail.value)
    void openDetail(detail.value.id)
}

function switchSegment(next: Segment) {
  if (next === segment.value) {
    error.value = ''
    void reloadShown()
    return
  }
  segment.value = next
  error.value = ''
  if (next === 'QUERY' && !tripsLoaded.value)
    void loadTrips()
  if (next === 'MINE' && canCarry && !myTrip.value)
    void openMyTrip()
}

function reloadShown() {
  if (segment.value === 'MINE')
    return canCarry && !mineTask.value && myTrip.value?.status !== 'CLOSED' ? openMyTrip() : Promise.resolve()
  return detail.value ? openDetail(detail.value.id) : loadTrips()
}

const refreshing = ref(false)

async function pullRefresh() {
  refreshing.value = true
  try {
    await reloadShown()
  } finally {
    refreshing.value = false
  }
}

onShow(() => void reloadShown())

function back() {
  uni.navigateBack({ fail: () => uni.switchTab({ url: '/pages/index/index' }) })
}
</script>

<template>
  <view class="mobile-workbench" :style="staffPageStyle">
    <wd-navbar title="带货清单" left-arrow safe-area-inset-top placeholder @click-left="back" />
    <view class="trip-top">
      <view class="workbench-action-grid">
        <wd-button size="small" :variant="segment === 'MINE' ? 'base' : 'plain'" @click="switchSegment('MINE')">
          我的这一趟
        </wd-button>
        <wd-button size="small" :variant="segment === 'QUERY' ? 'base' : 'plain'" @click="switchSegment('QUERY')">
          查清单
        </wd-button>
      </view>
      <view v-if="error" class="workbench-error">
        {{ error }}
      </view>
    </view>
    <scroll-view scroll-y class="workbench-content" refresher-enabled :refresher-triggered="refreshing" @refresherrefresh="pullRefresh">
      <template v-if="segment === 'MINE'">
        <view v-if="!canCarry" class="workbench-card workbench-note">
          当前账号没有带货权限，可在“查清单”查看记录。
        </view>
        <view v-else-if="!myTrip" class="workbench-card">
          <view class="workbench-note">
            {{ mineTask ? '正在打开这一趟…' : '这一趟还没打开' }}
          </view>
          <wd-button v-if="!mineTask" size="small" @click="openMyTrip">
            重新打开
          </wd-button>
        </view>
        <view v-else class="workbench-card">
          <view class="workbench-row">
            <text class="workbench-title">共 {{ counts.total }} 台 · 已交付 {{ counts.delivered }} 台</text>
            <text class="trip-status" :class="myTrip.status">{{ myTrip.status === 'OPEN' ? '进行中' : '已结束' }}</text>
          </view>
          <view class="workbench-note">
            {{ carryTripPeriodLabel(myTrip) }}<text v-if="counts.deliveredByOther">
              · 被别人交付 {{ counts.deliveredByOther }} 台
            </text>
          </view>
          <template v-if="myTrip.status === 'OPEN'">
            <wd-button block :loading="mineTask?.kind === 'add'" @click="scan">
              扫码加入 · 可连续按侧键
            </wd-button>
            <view class="trip-manual">
              <view class="trip-manual-input">
                <wd-input v-model="manual" placeholder="完整设备编号或二维码内容" clearable @confirm="addDevice(manual)" />
              </view>
              <wd-button size="small" :disabled="!!mineTask || !manual.trim()" @click="addDevice(manual)">
                加入
              </wd-button>
            </view>
            <view class="workbench-secondary-action">
              <wd-button block variant="plain" :loading="mineTask?.kind === 'close'" :disabled="!!mineTask" @click="closeTrip">
                结束这一趟
              </wd-button>
            </view>
          </template>
          <template v-else>
            <view class="workbench-note">
              这一趟已结束，清单已保存。
            </view>
            <wd-button block :loading="mineTask?.kind === 'load'" @click="openMyTrip">
              开始新的一趟
            </wd-button>
          </template>
        </view>
        <view v-if="myTrip && !myTrip.lines.length" class="workbench-note">
          还没有设备，扫码加入
        </view>
      </template>

      <template v-else-if="!detail">
        <view class="workbench-card">
          <picker mode="date" :value="queryDate" @change="changeDate">
            <view class="trip-date">
              日期：{{ queryDate }} · 点击修改
            </view>
          </picker>
          <view v-if="owners.length" class="workbench-actions">
            <wd-button size="small" :variant="ownerFilter == null ? 'base' : 'plain'" @click="ownerFilter = undefined">
              全部员工
            </wd-button>
            <wd-button v-for="owner in owners" :key="owner.id" size="small" :variant="ownerFilter === owner.id ? 'base' : 'plain'" @click="ownerFilter = owner.id">
              {{ owner.name }}
            </wd-button>
          </view>
        </view>
        <view v-if="tripsLoading && !trips.length" class="workbench-note">
          正在查询…
        </view>
        <view v-else-if="tripsLoaded && !trips.length" class="workbench-note">
          {{ queryDate }} 没有带货清单
        </view>
        <view v-for="trip in visibleTrips" :key="trip.id" class="workbench-card" @click="openDetail(trip.id)">
          <view class="workbench-row">
            <text class="workbench-title">{{ trip.ownerName }}</text>
            <text class="trip-status" :class="trip.status">{{ trip.status === 'OPEN' ? '进行中' : '已结束' }}</text>
          </view>
          <view class="workbench-note">
            {{ carryTripPeriodLabel(trip) }}
          </view>
          <view class="workbench-row">
            <text>带了 {{ trip.deviceCount }} 台 · 已交付 {{ trip.deliveredCount }} 台</text>
            <text v-if="trip.deliveredByOtherCount" class="delivery DELIVERED_BY_OTHER">被别人交付 {{ trip.deliveredByOtherCount }} 台</text>
          </view>
        </view>
        <wd-button v-if="trips.length < tripTotal" block variant="plain" :loading="tripsLoading" @click="loadTrips(true)">
          加载更多
        </wd-button>
        <view v-if="detailLoading" class="workbench-note">
          正在打开清单…
        </view>
      </template>

      <view v-else class="workbench-card">
        <view class="workbench-row">
          <text class="workbench-title">{{ detail.ownerName }} 的带货清单</text>
          <text class="trip-status" :class="detail.status">{{ detail.status === 'OPEN' ? '进行中' : '已结束' }}</text>
        </view>
        <view class="workbench-note">
          {{ carryTripPeriodLabel(detail) }}
        </view>
        <view class="workbench-row">
          <text>共 {{ counts.total }} 台 · 已交付 {{ counts.delivered }} 台</text>
          <text v-if="counts.deliveredByOther" class="delivery DELIVERED_BY_OTHER">被别人交付 {{ counts.deliveredByOther }} 台</text>
        </view>
        <view class="workbench-actions">
          <wd-button size="small" variant="plain" @click="detail = undefined">
            返回列表
          </wd-button>
          <wd-button size="small" variant="plain" :loading="detailLoading" @click="refreshDetail">
            刷新
          </wd-button>
        </view>
      </view>

      <view v-for="line in shownTrip?.lines || []" :key="line.deviceId" class="workbench-card trip-line">
        <view class="workbench-row">
          <text class="workbench-title">{{ line.deviceNo }}</text>
          <text class="delivery" :class="line.delivery">{{ deliveryLabel(line) }}</text>
        </view>
        <view class="workbench-row trip-line-meta">
          <text>{{ line.equipmentModelCode }} · {{ deviceStatusLabel(line.deviceStatus) }}<text v-if="line.deliveredAt"> · {{ formatApiDateTime(line.deliveredAt) }}</text></text>
          <wd-button v-if="removable" size="small" variant="plain" :loading="mineTask?.kind === 'remove' && mineTask.deviceId === line.deviceId" :disabled="!!mineTask" @click="removeDevice(line)">
            移除
          </wd-button>
        </view>
      </view>
    </scroll-view>
  </view>
</template>

<style scoped>
.trip-top {
  padding: 0 24rpx;
}
.trip-top .workbench-action-grid {
  margin: 16rpx 0 0;
}
.trip-top .workbench-error {
  margin: 12rpx 0 0;
}
.trip-status {
  font-size: 24rpx;
  font-weight: 700;
  color: var(--staff-muted);
}
.trip-status.OPEN {
  color: var(--staff-info);
}
.trip-manual {
  display: flex;
  gap: 12rpx;
  align-items: center;
  margin-top: 16rpx;
}
.trip-manual-input {
  flex: 1;
  min-width: 0;
  padding: 4rpx 12rpx;
  border: 2rpx solid var(--staff-border);
}
.trip-date {
  padding: 16rpx 0;
  font-size: 28rpx;
}
.trip-line {
  margin-bottom: 12rpx;
  padding: 18rpx 24rpx;
}
.trip-line-meta {
  margin-top: 8rpx;
  color: var(--staff-muted);
}
.delivery {
  flex-shrink: 0;
  padding: 4rpx 12rpx;
  font-size: 22rpx;
  font-weight: 700;
  color: var(--staff-muted);
  background: var(--staff-soft);
}
.delivery.DELIVERED {
  color: var(--staff-success);
}
.delivery.DELIVERED_BY_OTHER {
  color: var(--staff-danger);
  background: var(--staff-danger-soft);
}
</style>
