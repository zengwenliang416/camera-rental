import dayjs from 'dayjs'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'
import type { ApiDateTime, CarryTripDelivery, CarryTripLine, CarryTripSummary, OfflineCheckoutRequest, OfflineCheckoutView, OfflineCommandResult, OfflineDeviceView, OfflineOrderPeriod } from '@/api/rental/offline'
import type { ApiDate } from '@/api/rental/order'
import { isMobile } from '@/utils/validator'
import { formatApiDate, formatMonthDay, shiftIsoDate } from './orderDisplay'
import { staffError } from './staffOperations'

dayjs.extend(utc)
dayjs.extend(timezone)

export function offlineViewKey(view?: OfflineDeviceView) {
  if (!view)
    return ''
  if (view.action === 'CHECKIN')
    return `${view.deviceId}:CHECKIN:${view.handover.id}`
  if (view.action === 'RESTORE')
    return `${view.deviceId}:RESTORE:${view.repair.handoverId}`
  return `${view.deviceId}:${view.action}`
}

export function orderLabel(period: OfflineOrderPeriod) {
  return period.orderNo || `#${period.rentalOrderId}`
}

export function orderPeriodLabel(period: OfflineOrderPeriod) {
  const start = formatMonthDay(period.occupyStartDate)
  if (!start)
    return '时间待定'
  const end = formatMonthDay(shiftIsoDate(period.occupyEndDateExclusive, -1))
  return `${start}～${end || '待定'}`
}

export function returnDateHint(view: OfflineCheckoutView) {
  if (!view.returnDateRequired)
    return '预计归还日期选填，不早于今天'
  const latest = formatMonthDay(view.returnDateMax)
  return latest ? `预计归还日期必填，最晚 ${latest}` : '预计归还日期必填'
}

export interface CheckoutDraft {
  customerMobile: string
  customerName: string
  expectedReturnDate: string
}

export type CheckoutFields = Omit<OfflineCheckoutRequest, 'deviceId' | 'requestKey'>

function normalizeMobileInput(value: string) {
  return value.replace(/\s+/g, '')
}

export function mobileInputHint(value: string) {
  const mobile = normalizeMobileInput(value)
  return mobile.length >= 11 && !isMobile(mobile) ? '客户电话格式不正确' : ''
}

export function parseCheckoutDraft(view: OfflineCheckoutView, draft: CheckoutDraft): { fields: CheckoutFields, error: '' } | { fields: undefined, error: string } {
  const customerMobile = normalizeMobileInput(draft.customerMobile)
  if (!customerMobile)
    return { fields: undefined, error: '请填写客户电话' }
  if (!isMobile(customerMobile))
    return { fields: undefined, error: '客户电话格式不正确' }
  if (view.returnDateRequired && !draft.expectedReturnDate)
    return { fields: undefined, error: returnDateHint(view) }
  const customerName = draft.customerName.trim()
  return {
    fields: {
      customerMobile,
      customerName: customerName || undefined,
      expectedReturnDate: draft.expectedReturnDate || undefined,
    },
    error: '',
  }
}

export function returnDatePickerRange(view: OfflineCheckoutView) {
  return {
    start: formatApiDate(view.returnDateMin),
    end: formatApiDate(view.returnDateMax) || '2100-12-31',
  }
}

export function isServerRejection(error: unknown): error is { code: number } {
  return typeof error === 'object' && error !== null && typeof (error as { code?: unknown }).code === 'number'
}

export function readableError(error: unknown, fallback: string) {
  return error instanceof Error || isServerRejection(error) ? staffError(error, fallback) : fallback
}

export function formatApiDateTime(value?: ApiDateTime | null) {
  if (value == null || value === '')
    return ''
  if (Array.isArray(value)) {
    const [, month, day, hour = 0, minute = 0] = value
    return `${month}月${day}日 ${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')}`
  }
  if (typeof value === 'number')
    return dayjs(value).tz('Asia/Shanghai').format('M月D日 HH:mm')
  const matched = value.match(/^\d{4}-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})/)
  return matched ? `${Number(matched[1])}月${Number(matched[2])}日 ${matched[3]}:${matched[4]}` : value
}

export type OfflineCommand = 'CHECKOUT' | 'CHECKIN' | 'RESTORE'

export interface OfflineSettled {
  command: OfflineCommand
  result: OfflineCommandResult
}

const DEVICE_STATE: Record<string, { label: string, tone: string }> = {
  AVAILABLE: { label: '在库', tone: 'tone-ok' },
  RENTED: { label: '已出库', tone: 'tone-out' },
  MAINTENANCE: { label: '维修中', tone: 'tone-blocked' },
}

export function settledState(settled: OfflineSettled) {
  return DEVICE_STATE[settled.result.deviceStatus] ?? { label: settled.result.deviceStatus, tone: 'tone-out' }
}

export function settledFacts(settled: OfflineSettled): { label: string, value: string }[] {
  const handover = settled.result.handover
  if (settled.command === 'CHECKOUT') {
    return [
      { label: '客户电话', value: handover.customerMobile },
      { label: '姓名', value: handover.customerName || '未填写' },
      { label: '出库时间', value: formatApiDateTime(handover.checkoutTime) || '-' },
      { label: '经手人', value: handover.checkoutUserName || '-' },
      { label: '预计归还', value: formatMonthDay(handover.expectedReturnDate) || '未填写' },
    ]
  }
  if (settled.command === 'RESTORE') {
    return [
      { label: '恢复时间', value: formatApiDateTime(handover.restoreTime) || '-' },
      { label: '经手人', value: handover.restoreUserName || '-' },
    ]
  }
  const repair = handover.status === 'MAINTENANCE'
  const facts = [
    { label: repair ? '转维修时间' : '入库时间', value: formatApiDateTime(handover.returnTime) || '-' },
    { label: '经手人', value: handover.returnUserName || '-' },
  ]
  return repair && handover.returnNote ? [...facts, { label: '问题说明', value: handover.returnNote }] : facts
}

const DELIVERY_LABEL: Record<CarryTripDelivery, string> = {
  NOT_DELIVERED: '未交付',
  DELIVERED: '已交付',
  DELIVERED_BY_OTHER: '已被别人交付',
}

export function deliveryLabel(line: CarryTripLine) {
  const label = DELIVERY_LABEL[line.delivery]
  return line.delivery === 'DELIVERED_BY_OTHER' && line.deliveredByName ? `${label} · 经手人 ${line.deliveredByName}` : label
}

export function carryTripCounts(lines: CarryTripLine[]) {
  return {
    total: lines.length,
    delivered: lines.filter(line => line.delivery === 'DELIVERED').length,
    deliveredByOther: lines.filter(line => line.delivery === 'DELIVERED_BY_OTHER').length,
  }
}

export function concertLabel(item: { concertDate: ApiDate | null, concertName: string | null }) {
  return item.concertDate && item.concertName ? `${formatMonthDay(item.concertDate)} ${item.concertName}` : ''
}

export function carryTripPeriodLabel(trip: Pick<CarryTripSummary, 'startedAt' | 'closedAt' | 'status'>) {
  const started = `${formatApiDateTime(trip.startedAt)} 开始`
  if (trip.status === 'OPEN')
    return `${started} · 进行中`
  return `${started} · ${formatApiDateTime(trip.closedAt)} 结束`
}

export function carryTripOwners(trips: CarryTripSummary[]) {
  const owners = new Map<number, string>()
  for (const trip of trips) {
    if (!owners.has(trip.ownerUserId))
      owners.set(trip.ownerUserId, trip.ownerName)
  }
  return Array.from(owners, ([id, name]) => ({ id, name }))
}
