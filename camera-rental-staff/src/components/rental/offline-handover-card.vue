<template>
  <view class="offline-card">
    <view class="offline-head">
      <text class="offline-title">线下交付</text>
      <text v-if="settled || decision" class="offline-state" :class="stateTone">{{ stateLabel }}</text>
    </view>

    <view v-if="error" class="offline-error">
      {{ error }}
    </view>
    <wd-button v-if="!decision && !loading && error" size="small" variant="plain" @click="emit('retry')">
      重新获取
    </wd-button>
    <view v-if="!decision && loading" class="offline-muted">
      正在获取线下交付状态…
    </view>

    <template v-if="settled">
      <view class="offline-notice" :class="{ 'done-by-other': settled.result.outcome === 'DONE_BY_OTHER' }">
        {{ settled.result.message }}
      </view>
      <view class="offline-facts">
        <view v-for="fact in settledFacts(settled)" :key="fact.label" class="offline-fact">
          <text class="offline-muted">{{ fact.label }}</text><text>{{ fact.value }}</text>
        </view>
      </view>
      <view class="offline-muted">
        要继续办理，请重新扫码或点“查询”
      </view>
    </template>

    <template v-else-if="decision?.action === 'CHECKOUT'">
      <view v-if="decision.upcoming" class="offline-upcoming">
        <view class="offline-strong">
          之后有订单 {{ orderLabel(decision.upcoming) }}
        </view>
        <view>
          排期 {{ orderPeriodLabel(decision.upcoming) }}
        </view>
        <view class="offline-strong">
          {{ returnDateHint(decision) }}
        </view>
      </view>
      <view class="offline-field">
        <view class="offline-label">
          客户电话<text class="offline-required">*</text>
        </view>
        <wd-input v-model="draft.customerMobile" type="number" :maxlength="11" placeholder="11 位手机号" clearable />
        <view v-if="mobileHint" class="offline-field-error">
          {{ mobileHint }}
        </view>
      </view>
      <view class="offline-field">
        <view class="offline-label">
          客户姓名（选填）
        </view>
        <wd-input v-model="draft.customerName" :maxlength="64" placeholder="姓名" clearable />
      </view>
      <view class="offline-field">
        <view class="offline-label">
          预计归还日期<text v-if="decision.returnDateRequired" class="offline-required">*</text><text v-else>（选填）</text>
        </view>
        <view class="offline-date-row">
          <picker class="offline-date" mode="date" :value="draft.expectedReturnDate || pickerRange.start" :start="pickerRange.start" :end="pickerRange.end" @change="changeReturnDate">
            <view class="offline-date-value">
              {{ draft.expectedReturnDate || '点击选择' }}
            </view>
          </picker>
          <wd-button v-if="draft.expectedReturnDate && !decision.returnDateRequired" size="small" variant="plain" @click="draft.expectedReturnDate = ''">
            清除
          </wd-button>
        </view>
      </view>
      <view v-if="formError" class="offline-field-error">
        {{ formError }}
      </view>
      <view class="offline-submit">
        <wd-button type="primary" block :loading="submitting" :disabled="submitting || !canOperate" @click="confirmCheckout">
          确认出库
        </wd-button>
      </view>
    </template>

    <template v-else-if="decision?.action === 'CHECKIN'">
      <view class="offline-facts">
        <view class="offline-fact">
          <text class="offline-muted">客户电话</text><text class="offline-strong">{{ decision.handover.customerMobile }}</text>
        </view>
        <view class="offline-fact">
          <text class="offline-muted">姓名</text><text>{{ decision.handover.customerName || '未填写' }}</text>
        </view>
        <view class="offline-fact">
          <text class="offline-muted">出库时间</text><text>{{ formatApiDateTime(decision.handover.checkoutTime) || '-' }}</text>
        </view>
        <view class="offline-fact">
          <text class="offline-muted">经手人</text><text>{{ decision.handover.checkoutUserName || '-' }}</text>
        </view>
        <view class="offline-fact">
          <text class="offline-muted">预计归还</text><text>{{ formatMonthDay(decision.handover.expectedReturnDate) || '未填写' }}</text>
        </view>
      </view>
      <view class="offline-actions">
        <wd-button type="primary" :loading="submitting" :disabled="submitting || !canOperate" @click="emit('checkin', 'OK')">
          确认入库
        </wd-button>
        <wd-button variant="plain" :disabled="submitting || !canOperate" @click="reportProblem">
          有问题
        </wd-button>
      </view>
    </template>

    <template v-else-if="decision?.action === 'RESTORE'">
      <view v-if="!errorRepeatsReason" class="offline-blocked">
        {{ decision.message }}
      </view>
      <view class="offline-facts">
        <view class="offline-fact">
          <text class="offline-muted">转维修经手人</text><text>{{ decision.repair.reportedByName || '-' }}</text>
        </view>
        <view class="offline-fact">
          <text class="offline-muted">转维修时间</text><text>{{ formatApiDateTime(decision.repair.reportedAt) || '-' }}</text>
        </view>
        <view v-if="decision.repair.note" class="offline-fact">
          <text class="offline-muted">问题说明</text><text>{{ decision.repair.note }}</text>
        </view>
      </view>
      <view class="offline-submit">
        <wd-button type="primary" block :loading="submitting" :disabled="submitting || !canOperate" @click="confirmRestore">
          修好了，恢复可租
        </wd-button>
      </view>
    </template>

    <template v-else-if="decision?.action === 'BLOCKED'">
      <view v-if="!errorRepeatsReason" class="offline-blocked">
        {{ decision.message }}
      </view>
      <view v-for="(order, index) in decision.orders" :key="`${order.rentalOrderId}-${index}`" class="offline-order">
        <text class="offline-strong">订单 {{ orderLabel(order) }}</text><text>{{ orderPeriodLabel(order) }}</text>
      </view>
    </template>

    <view v-if="!settled && decision && decision.action !== 'BLOCKED' && !canOperate" class="offline-muted">
      当前账号没有线下出入库权限
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import type { OfflineCheckinResult, OfflineDeviceView } from '@/api/rental/offline'
import type { CheckoutDraft, CheckoutFields, OfflineSettled } from '@/models/rental/offlineHandover'
import { formatApiDateTime, mobileInputHint, orderLabel, orderPeriodLabel, parseCheckoutDraft, returnDateHint, returnDatePickerRange, settledFacts, settledState } from '@/models/rental/offlineHandover'
import { formatMonthDay } from '@/models/rental/orderDisplay'

const props = defineProps<{
  decision?: OfflineDeviceView
  loading: boolean
  submitting: boolean
  error: string
  settled?: OfflineSettled
  canOperate: boolean
}>()
const emit = defineEmits<{
  checkout: [fields: CheckoutFields]
  checkin: [result: OfflineCheckinResult, note?: string]
  restore: []
  retry: []
}>()

const draft = reactive<CheckoutDraft>({ customerMobile: '', customerName: '', expectedReturnDate: '' })
const formError = ref('')
watch(draft, () => {
  formError.value = ''
})
const mobileHint = computed(() => mobileInputHint(draft.customerMobile))
const pickerRange = computed(() => props.decision?.action === 'CHECKOUT' ? returnDatePickerRange(props.decision) : { start: '', end: '' })

const STATE: Record<OfflineDeviceView['action'], { label: string, tone: string }> = {
  CHECKOUT: { label: '在库', tone: 'tone-ok' },
  CHECKIN: { label: '已出库', tone: 'tone-out' },
  RESTORE: { label: '维修中', tone: 'tone-blocked' },
  BLOCKED: { label: '不能线下办理', tone: 'tone-blocked' },
}
const stateLabel = computed(() => props.settled ? settledState(props.settled).label : props.decision ? STATE[props.decision.action].label : '')
const stateTone = computed(() => props.settled ? settledState(props.settled).tone : props.decision ? STATE[props.decision.action].tone : '')
const errorRepeatsReason = computed(() => !!props.error && !!props.decision?.message && props.error.includes(props.decision.message))

function changeReturnDate(event: { detail: { value: string } }) {
  draft.expectedReturnDate = event.detail.value
}

function confirmCheckout() {
  if (props.decision?.action !== 'CHECKOUT' || props.submitting)
    return
  const parsed = parseCheckoutDraft(props.decision, draft)
  formError.value = parsed.error
  if (parsed.fields)
    emit('checkout', parsed.fields)
}

async function confirmRestore() {
  if (props.submitting)
    return
  const result = await uni.showModal({
    title: '恢复可租',
    content: '确认这台设备已经修好，可以再租出去？',
    confirmText: '恢复可租',
  })
  if (result.confirm)
    emit('restore')
}

async function reportProblem() {
  if (props.submitting)
    return
  const result = await uni.showModal({
    title: '有问题，转维修',
    editable: true,
    placeholderText: '可填一句说明（选填）',
    confirmText: '转维修',
  })
  if (result.confirm)
    emit('checkin', 'PROBLEM', result.content?.trim() || undefined)
}
</script>

<style scoped>
.offline-card {
  margin: 16rpx 0 8rpx;
  padding: 24rpx;
  border: 2rpx solid var(--staff-ink);
  background: var(--staff-surface);
}
.offline-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}
.offline-title {
  font-size: 32rpx;
  font-weight: 800;
}
.offline-state {
  padding: 6rpx 16rpx;
  font-size: 26rpx;
  font-weight: 800;
}
.tone-ok {
  color: var(--staff-success);
  background: var(--staff-soft);
}
.tone-out {
  color: var(--staff-info);
  background: var(--staff-info-soft);
}
.tone-blocked {
  color: var(--staff-danger);
  background: var(--staff-danger-soft);
}
.offline-notice {
  margin-top: 16rpx;
  padding: 16rpx;
  color: var(--staff-success);
  background: var(--staff-soft);
  font-size: 26rpx;
  font-weight: 700;
}
.offline-notice.done-by-other {
  color: var(--staff-danger);
  background: var(--staff-danger-soft);
}
.offline-error,
.offline-blocked {
  margin-top: 16rpx;
  padding: 16rpx;
  color: var(--staff-danger);
  background: var(--staff-danger-soft);
  font-size: 26rpx;
  font-weight: 700;
  line-height: 1.5;
}
.offline-upcoming {
  margin-top: 16rpx;
  padding: 16rpx;
  border-left: 6rpx solid var(--staff-accent, #e10600);
  color: var(--staff-accent-text);
  background: var(--staff-accent-soft);
  font-size: 26rpx;
  line-height: 1.6;
}
.offline-field {
  margin-top: 16rpx;
}
.offline-field :deep(.wd-input) {
  padding: 8rpx 12rpx;
  border: 2rpx solid var(--staff-border);
}
.offline-label {
  margin-bottom: 8rpx;
  color: var(--staff-muted);
  font-size: 24rpx;
}
.offline-required {
  color: var(--staff-danger);
}
.offline-field-error {
  margin: 8rpx 0 0;
  color: var(--staff-danger);
  font-size: 24rpx;
}
.offline-date-row {
  display: flex;
  gap: 12rpx;
  align-items: center;
}
.offline-date {
  flex: 1;
  min-width: 0;
}
.offline-date-value {
  padding: 18rpx 12rpx;
  border: 2rpx solid var(--staff-border);
  font-size: 28rpx;
}
.offline-submit {
  margin-top: 20rpx;
}
.offline-facts {
  margin-top: 12rpx;
}
.offline-fact {
  display: flex;
  justify-content: space-between;
  gap: 16rpx;
  padding: 10rpx 0;
  border-bottom: 1rpx solid var(--staff-border);
  font-size: 26rpx;
}
.offline-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12rpx;
  margin-top: 20rpx;
}
.offline-actions :deep(.wd-button) {
  width: 100%;
  min-height: 44px;
  margin: 0;
}
.offline-order {
  display: flex;
  justify-content: space-between;
  gap: 16rpx;
  padding: 12rpx 0;
  border-bottom: 1rpx solid var(--staff-border);
  font-size: 26rpx;
}
.offline-muted {
  margin-top: 12rpx;
  color: var(--staff-muted);
  font-size: 24rpx;
}
.offline-strong {
  font-weight: 800;
}
</style>
