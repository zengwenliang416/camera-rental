<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { useToast } from '@wot-ui/ui/components/wd-toast'
import { computed, ref } from 'vue'
import { addCarryTripLine, closeCarryTrip, CONCERT_GONE_CODE, getCarryConcertDetail, getCarryConcerts, getCarryTrip, getCarryTrips, openCurrentCarryTrip, removeCarryTripLine, setCarryTripConcert } from '@/api/rental/offline'
import type { CarryConcertDetail, CarryConcertSummary, CarryTrip, CarryTripLine, CarryTripSummary } from '@/api/rental/offline'
import { lookupRentalDevice } from '@/api/rental/device'
import { useAccess } from '@/hooks/useAccess'
import { useStaffPageStyle } from '@/hooks/useStaffPageStyle'
import { useStaffScanner } from '@/hooks/useStaffScanner'
import type { ScanResult } from '@/services/scanner'
import { modelLabel, modelTallyText, needsStandTag, UNREGISTERED_MODEL } from '@/models/rental/carryTripModels'
import { businessToday, shiftDate } from '@/models/rental/mobileWorkbench'
import { carryTripCounts, carryTripOwners, carryTripPeriodLabel, concertLabel, deliveryLabel, formatApiDateTime, isServerRejection, readableError } from '@/models/rental/offlineHandover'
import { formatApiDate } from '@/models/rental/orderDisplay'
import { deviceStatusLabel } from '@/models/rental/staffOperations'
import { useUserStore } from '@/store/user'

definePage({ style: { navigationStyle: 'custom' } })

type Segment = 'MINE' | 'QUERY' | 'CONCERT'
type MineTask = { kind: 'load' } | { kind: 'refresh' } | { kind: 'add' } | { kind: 'remove', deviceId: number } | { kind: 'close' }

const PAGE_SIZE = 50
const CONCERT_GONE_NOTICE = '这场已经没有带货记录了'
const staffPageStyle = useStaffPageStyle()
const toast = useToast()
const { hasAccessByCodes } = useAccess()
const canCarry = hasAccessByCodes(['rental:device:assign'])
const canQuery = hasAccessByCodes(['rental:device:query'])
const segment = ref<Segment>(canCarry ? 'MINE' : 'QUERY')
const errors = ref<Record<Segment, string>>({ MINE: '', QUERY: '', CONCERT: '' })
const error = computed(() => errors.value[segment.value])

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
let detailSeq = 0

const shownTrip = computed(() => segment.value === 'MINE' ? myTrip.value : segment.value === 'QUERY' ? detail.value : undefined)
const counts = computed(() => carryTripCounts(shownTrip.value?.lines || []))
const removable = computed(() => segment.value === 'MINE' && canCarry && myTrip.value?.status === 'OPEN')
const owners = computed(() => carryTripOwners(trips.value))
const visibleTrips = computed(() => ownerFilter.value == null ? trips.value : trips.value.filter(trip => trip.ownerUserId === ownerFilter.value))
const userStore = useUserStore()
const detailEditable = computed(() => canCarry && detail.value?.ownerUserId === userStore.userInfo.userId)

const concertDate = ref('')
const concertShows = ref<CarryConcertSummary[]>([])
const concertTotal = ref(0)
const concertsLoading = ref(false)
const concertsLoaded = ref(false)
const concertDetail = ref<CarryConcertDetail>()
const concertDetailLoading = ref(false)
let concertPage = 0
let concertSeq = 0
let concertDetailSeq = 0

const editorTrip = ref<CarryTrip>()
const editorVisible = ref(false)
const editorDate = ref(businessToday())
const editorName = ref('')
const editorShows = ref<CarryConcertSummary[]>([])
const editorLoading = ref(false)
const editorSaving = ref(false)
let editorSeq = 0

function refreshFailed(err: unknown) {
  return `刷新失败，下面还是上次的内容：${readableError(err, '请检查网络后重试')}`
}

async function runMine(task: MineTask, fallback: string, work: () => Promise<void>) {
  if (mineTask.value) {
    toast.info('正在处理上一步，请稍后')
    return
  }
  mineTask.value = task
  errors.value.MINE = ''
  try {
    await work()
  } catch (err) {
    errors.value.MINE = task.kind === 'refresh' ? refreshFailed(err) : readableError(err, fallback)
  } finally {
    mineTask.value = undefined
  }
}

function openMyTrip() {
  return runMine({ kind: 'load' }, '带货清单打开失败，请重试', async () => {
    myTrip.value = await openCurrentCarryTrip()
  })
}

function refreshMyTrip() {
  const trip = myTrip.value
  if (!canCarry || mineTask.value)
    return Promise.resolve()
  if (!trip)
    return openMyTrip()
  if (trip.status === 'CLOSED' && !canQuery)
    return Promise.resolve()
  return runMine({ kind: 'refresh' }, '', async () => {
    myTrip.value = trip.status === 'CLOSED' ? await getCarryTrip(trip.id) : await openCurrentCarryTrip()
  })
}

function addDevice(raw: string, fromScan?: ScanResult) {
  const value = raw.trim()
  const trip = myTrip.value
  if (!value)
    return
  if (segment.value !== 'MINE' || trip?.status !== 'OPEN') {
    toast.info('请在“我的这一趟”进行中时扫码加入')
    return
  }
  return runMine({ kind: 'add' }, '加入清单失败，请重试', async () => {
    const device = await lookupRentalDevice(value, fromScan)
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

const { scan } = useStaffScanner(result => addDevice(result.text, result), 'device')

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
  const refreshing = !more && trips.value.length > 0
  tripsLoading.value = true
  errors.value.QUERY = ''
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
      errors.value.QUERY = refreshing ? refreshFailed(err) : readableError(err, '清单查询失败，请重试')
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
  const seq = ++detailSeq
  const refreshing = detail.value != null
  detailLoading.value = true
  errors.value.QUERY = ''
  try {
    const trip = await getCarryTrip(tripId)
    if (seq === detailSeq)
      detail.value = trip
  } catch (err) {
    if (seq === detailSeq)
      errors.value.QUERY = refreshing ? refreshFailed(err) : readableError(err, '清单明细获取失败，请重试')
  } finally {
    if (seq === detailSeq)
      detailLoading.value = false
  }
}

function closeDetail() {
  detailSeq++
  detailLoading.value = false
  detail.value = undefined
  errors.value.QUERY = ''
}

function refreshDetail() {
  if (detail.value)
    void openDetail(detail.value.id)
}

function switchSegment(next: Segment) {
  segment.value = next
  errors.value[next] = ''
  void reloadShown()
}

function reloadShown() {
  if (segment.value === 'MINE')
    return refreshMyTrip()
  if (segment.value === 'CONCERT')
    return concertDetail.value ? openConcertDetail(concertDetail.value) : loadConcerts()
  return detail.value ? openDetail(detail.value.id) : loadTrips()
}

async function loadConcerts(options: { more?: boolean, notice?: string } = {}) {
  const seq = ++concertSeq
  const pageNo = options.more ? concertPage + 1 : 1
  const refreshing = !options.more && concertShows.value.length > 0
  concertsLoading.value = true
  errors.value.CONCERT = options.notice ?? ''
  try {
    const page = await getCarryConcerts({ date: concertDate.value || undefined, pageNo, pageSize: PAGE_SIZE })
    if (seq !== concertSeq)
      return
    concertShows.value = options.more ? [...concertShows.value, ...page.list] : page.list
    concertTotal.value = page.total
    concertPage = pageNo
    concertsLoaded.value = true
  } catch (err) {
    if (seq === concertSeq)
      errors.value.CONCERT = refreshing ? refreshFailed(err) : readableError(err, '演唱会查询失败，请重试')
  } finally {
    if (seq === concertSeq)
      concertsLoading.value = false
  }
}

function changeConcertDate(value: string) {
  concertDate.value = value
  concertShows.value = []
  concertsLoaded.value = false
  void loadConcerts()
}

async function openConcertDetail(show: CarryConcertSummary) {
  const seq = ++concertDetailSeq
  const refreshing = concertDetail.value != null
  concertDetailLoading.value = true
  errors.value.CONCERT = ''
  try {
    const shown = await getCarryConcertDetail(formatApiDate(show.concertDate), show.concertName)
    if (seq === concertDetailSeq)
      concertDetail.value = shown
  } catch (err) {
    if (seq !== concertDetailSeq)
      return
    if (isServerRejection(err) && err.code === CONCERT_GONE_CODE) {
      backToConcertList(CONCERT_GONE_NOTICE)
      return
    }
    errors.value.CONCERT = refreshing ? refreshFailed(err) : readableError(err, '演唱会明细获取失败，请重试')
  } finally {
    if (seq === concertDetailSeq)
      concertDetailLoading.value = false
  }
}

function backToConcertList(notice?: string) {
  concertDetailSeq++
  concertDetailLoading.value = false
  concertDetail.value = undefined
  void loadConcerts({ notice })
}

function deviceLabel(device: { deviceId: number, deviceNo: string | null }) {
  return device.deviceNo || `设备 #${device.deviceId}（档案缺失）`
}

function openConcertEditor(trip: CarryTrip) {
  editorTrip.value = trip
  editorDate.value = trip.concertDate ? formatApiDate(trip.concertDate) : businessToday()
  editorName.value = ''
  editorVisible.value = true
  void loadEditorShows()
}

async function loadEditorShows() {
  const seq = ++editorSeq
  editorLoading.value = true
  try {
    const page = await getCarryConcerts({ date: editorDate.value, pageNo: 1, pageSize: 100 })
    if (seq === editorSeq)
      editorShows.value = page.list
  } catch (err) {
    if (seq === editorSeq) {
      editorShows.value = []
      toast.error(readableError(err, '当天的演出获取失败'))
    }
  } finally {
    if (seq === editorSeq)
      editorLoading.value = false
  }
}

function setEditorDate(value: string) {
  editorDate.value = value
  void loadEditorShows()
}

async function chooseConcert(name: string) {
  const trip = editorTrip.value
  const value = name.trim()
  if (!trip || !value || editorSaving.value)
    return
  const sameShow = trip.concertDate != null && formatApiDate(trip.concertDate) === editorDate.value
    && trip.concertName?.replace(/\s+/g, ' ').toLowerCase() === value.replace(/\s+/g, ' ').toLowerCase()
  if (trip.concertName != null && trip.lines.length > 0 && !sameShow) {
    const result = await uni.showModal({ title: '改演唱会', content: `这一趟的 ${trip.lines.length} 台都会改到新的一场，换场请先结束这一趟` })
    if (!result.confirm)
      return
  }
  await saveConcert(trip, { concertDate: editorDate.value, concertName: value })
}

async function saveConcert(trip: CarryTrip, data: { concertDate?: string, concertName?: string }) {
  editorSaving.value = true
  try {
    const updated = await setCarryTripConcert(trip.id, data)
    if (myTrip.value?.id === updated.id)
      myTrip.value = updated
    if (detail.value?.id === updated.id)
      detail.value = updated
    trips.value = trips.value.map(item => item.id === updated.id ? { ...item, concertDate: updated.concertDate, concertName: updated.concertName } : item)
    editorVisible.value = false
    toast.success(updated.concertName ? '已选演唱会' : '已清除演唱会')
  } catch (err) {
    toast.error(readableError(err, '演唱会保存失败，请重试'))
  } finally {
    editorSaving.value = false
  }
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
      <view class="workbench-action-grid trip-tabs">
        <wd-button size="small" :variant="segment === 'MINE' ? 'base' : 'plain'" @click="switchSegment('MINE')">
          我的这一趟
        </wd-button>
        <wd-button size="small" :variant="segment === 'QUERY' ? 'base' : 'plain'" @click="switchSegment('QUERY')">
          查清单
        </wd-button>
        <wd-button size="small" :variant="segment === 'CONCERT' ? 'base' : 'plain'" @click="switchSegment('CONCERT')">
          演唱会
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
          <view class="trip-concert" @click="openConcertEditor(myTrip)">
            <text class="trip-concert-label">演唱会（选填）</text>
            <text>{{ concertLabel(myTrip) || '未选，点此选择' }} ›</text>
          </view>
          <view v-if="myTrip.lines.length" class="trip-models">
            {{ modelTallyText(myTrip.lines) }}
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

      <template v-else-if="segment === 'QUERY' && !detail">
        <view class="workbench-card">
          <picker mode="date" :value="queryDate" @change="changeDate">
            <view class="trip-date">
              出发日期：{{ queryDate }} · 点击修改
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
          <view v-if="concertLabel(trip)" class="trip-concert-tag">
            演唱会：{{ concertLabel(trip) }}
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

      <view v-else-if="segment === 'QUERY' && detail" class="workbench-card">
        <view class="workbench-row">
          <text class="workbench-title">{{ detail.ownerName }} 的带货清单</text>
          <text class="trip-status" :class="detail.status">{{ detail.status === 'OPEN' ? '进行中' : '已结束' }}</text>
        </view>
        <view class="workbench-note">
          {{ carryTripPeriodLabel(detail) }}
        </view>
        <view v-if="detailEditable" class="trip-concert" @click="openConcertEditor(detail)">
          <text class="trip-concert-label">演唱会（选填）</text>
          <text>{{ concertLabel(detail) || '未选，点此补选' }} ›</text>
        </view>
        <view v-else-if="concertLabel(detail)" class="trip-concert-tag">
          演唱会：{{ concertLabel(detail) }}
        </view>
        <view v-if="detail.lines.length" class="trip-models">
          {{ modelTallyText(detail.lines) }}
        </view>
        <view class="workbench-row">
          <text>共 {{ counts.total }} 台 · 已交付 {{ counts.delivered }} 台</text>
          <text v-if="counts.deliveredByOther" class="delivery DELIVERED_BY_OTHER">被别人交付 {{ counts.deliveredByOther }} 台</text>
        </view>
        <view class="workbench-actions">
          <wd-button size="small" variant="plain" @click="closeDetail">
            返回列表
          </wd-button>
          <wd-button size="small" variant="plain" :loading="detailLoading" @click="refreshDetail">
            刷新
          </wd-button>
        </view>
      </view>

      <template v-else-if="segment === 'CONCERT' && !concertDetail">
        <view class="workbench-card">
          <picker mode="date" :value="concertDate || businessToday()" @change="changeConcertDate($event.detail.value)">
            <view class="trip-date">
              演出日期：{{ concertDate || '全部' }} · 点击选择
            </view>
          </picker>
          <wd-button v-if="concertDate" size="small" variant="plain" @click="changeConcertDate('')">
            看全部日期
          </wd-button>
        </view>
        <view v-if="concertsLoading && !concertShows.length" class="workbench-note">
          正在查询…
        </view>
        <view v-else-if="concertsLoaded && !concertShows.length" class="workbench-note">
          {{ concertDate ? `${concertDate} 没有登记演唱会的带货清单` : '还没有登记演唱会的带货清单' }}
        </view>
        <view v-for="show in concertShows" :key="`${formatApiDate(show.concertDate)}|${show.concertName}`" class="workbench-card" @click="openConcertDetail(show)">
          <view class="workbench-title">
            {{ concertLabel(show) }}
          </view>
          <view class="workbench-note">
            机器 {{ show.machineCount }} 台 · 支架 {{ show.standCount }} 件 · {{ show.staffCount }} 人带货
          </view>
        </view>
        <wd-button v-if="concertShows.length < concertTotal" block variant="plain" :loading="concertsLoading" @click="loadConcerts({ more: true })">
          加载更多
        </wd-button>
        <view v-if="concertDetailLoading" class="workbench-note">
          正在打开演唱会…
        </view>
      </template>

      <template v-else-if="segment === 'CONCERT' && concertDetail">
        <view class="workbench-card">
          <view class="workbench-title">
            {{ concertLabel(concertDetail) }}
          </view>
          <view class="workbench-row">
            <text>机器 {{ concertDetail.machineCount }} 台 · 支架 {{ concertDetail.standCount }} 件</text>
            <text>{{ concertDetail.staffCount }} 人带货</text>
          </view>
          <view class="workbench-actions">
            <wd-button size="small" variant="plain" @click="backToConcertList()">
              返回列表
            </wd-button>
            <wd-button size="small" variant="plain" :loading="concertDetailLoading" @click="openConcertDetail(concertDetail)">
              刷新
            </wd-button>
          </view>
        </view>
        <view class="workbench-card">
          <view class="workbench-title">
            按机型
          </view>
          <view v-for="model in concertDetail.models" :key="`${model.stand}|${model.modelCode}`" class="workbench-row trip-detail-row">
            <text>{{ model.modelCode || UNREGISTERED_MODEL }}<text v-if="needsStandTag(model)" class="trip-stand">支架</text></text>
            <text>{{ model.count }} {{ model.stand ? '件' : '台' }}</text>
          </view>
        </view>
        <view class="workbench-card">
          <view class="workbench-title">
            每个人带的
          </view>
          <view v-for="person in concertDetail.staff" :key="person.userId" class="workbench-row trip-detail-row">
            <text>{{ person.name || `员工 #${person.userId}` }}</text>
            <text>机器 {{ person.machineCount }} 台<text v-if="person.standCount"> · 支架 {{ person.standCount }} 件</text></text>
          </view>
        </view>
        <view v-for="device in concertDetail.devices" :key="device.deviceId" class="workbench-card trip-line">
          <view class="workbench-row">
            <text class="workbench-title">{{ deviceLabel(device) }}</text>
            <text v-if="device.carriers.length > 1" class="delivery DELIVERED_BY_OTHER">{{ device.carriers.length }} 人都带了</text>
          </view>
          <view class="workbench-row trip-line-meta">
            <text>{{ device.modelCode || UNREGISTERED_MODEL }}<text v-if="needsStandTag(device)"> · 支架</text></text>
            <text>{{ device.carriers.map(name => name || '未知员工').join('、') }}</text>
          </view>
        </view>
      </template>

      <view v-for="line in shownTrip?.lines || []" :key="line.deviceId" class="workbench-card trip-line">
        <view class="workbench-row">
          <text class="workbench-title">{{ line.deviceNo }}</text>
          <text class="delivery" :class="line.delivery">{{ deliveryLabel(line) }}</text>
        </view>
        <view class="workbench-row trip-line-meta">
          <text>{{ modelLabel(line.equipmentModelCode) }} · {{ deviceStatusLabel(line.deviceStatus) }}<text v-if="line.deliveredAt"> · {{ formatApiDateTime(line.deliveredAt) }}</text></text>
          <wd-button v-if="removable" size="small" variant="plain" :loading="mineTask?.kind === 'remove' && mineTask.deviceId === line.deviceId" :disabled="!!mineTask" @click="removeDevice(line)">
            移除
          </wd-button>
        </view>
      </view>
    </scroll-view>

    <wd-popup v-model="editorVisible" position="bottom" safe-area-inset-bottom>
      <view class="concert-editor">
        <view class="workbench-title">
          选演唱会
        </view>
        <picker mode="date" :value="editorDate" @change="setEditorDate($event.detail.value)">
          <view class="trip-date">
            演出日期：{{ editorDate }} · 点击修改
          </view>
        </picker>
        <view class="concert-editor-days">
          <wd-button size="small" variant="plain" @click="setEditorDate(shiftDate(businessToday(), -1))">
            昨天
          </wd-button>
          <wd-button size="small" variant="plain" @click="setEditorDate(businessToday())">
            今天
          </wd-button>
          <wd-button size="small" variant="plain" @click="setEditorDate(shiftDate(businessToday(), 1))">
            明天
          </wd-button>
        </view>
        <view class="workbench-note">
          {{ editorLoading ? '正在查当天已登记的演出…' : editorShows.length ? '当天已登记的演出，点一下就选上' : '当天还没有登记的演出' }}
        </view>
        <view v-for="show in editorShows" :key="show.concertName" class="concert-editor-show" @click="chooseConcert(show.concertName)">
          <text>{{ show.concertName }}</text>
          <text class="workbench-note">机器 {{ show.machineCount }} 台 · {{ show.staffCount }} 人</text>
        </view>
        <view class="workbench-note">
          登记其他演唱会
        </view>
        <view class="trip-manual">
          <view class="trip-manual-input">
            <wd-input v-model="editorName" :maxlength="64" placeholder="一般只填歌手名，同一天有两场就加午场或晚场" clearable />
          </view>
          <wd-button size="small" :loading="editorSaving" :disabled="editorSaving || !editorName.trim()" @click="chooseConcert(editorName)">
            选这场
          </wd-button>
        </view>
        <view class="workbench-actions">
          <wd-button v-if="editorTrip?.concertName" size="small" variant="plain" :disabled="editorSaving" @click="editorTrip && saveConcert(editorTrip, {})">
            清除演唱会
          </wd-button>
          <wd-button size="small" variant="plain" @click="editorVisible = false">
            取消
          </wd-button>
        </view>
      </view>
    </wd-popup>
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
.trip-tabs {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}
.trip-concert {
  display: flex;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 12rpx;
  padding: 16rpx;
  font-size: 26rpx;
  background: var(--staff-soft);
}
.trip-concert-label {
  flex-shrink: 0;
  color: var(--staff-muted);
}
.trip-concert-tag {
  margin-top: 8rpx;
  font-size: 26rpx;
  font-weight: 700;
}
.trip-models {
  margin-top: 12rpx;
  font-size: 26rpx;
  font-weight: 700;
}
.trip-detail-row {
  padding: 10rpx 0;
  border-bottom: 1rpx solid var(--staff-border);
  font-size: 26rpx;
}
.trip-stand {
  margin-left: 8rpx;
  font-size: 22rpx;
  color: var(--staff-muted);
}
.concert-editor {
  padding: 32rpx 24rpx;
}
.concert-editor-days {
  display: flex;
  gap: 12rpx;
  margin-bottom: 12rpx;
}
.concert-editor-show {
  display: flex;
  justify-content: space-between;
  padding: 20rpx 16rpx;
  margin-top: 8rpx;
  border: 2rpx solid var(--staff-border);
  font-size: 28rpx;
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
