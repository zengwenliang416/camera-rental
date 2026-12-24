import { http } from '@/http/http'
import type { PageResult } from '@/http/types'
import type { ApiDate } from './order'

export type ApiDateTime = number | string | number[]

export type OfflineBlockReason = 'ORDER_RENTED' | 'ORDER_OCCUPIED' | 'MAINTENANCE' | 'INSPECTION_PENDING' | 'MANUAL_HOLD' | 'DISABLED' | 'UNAVAILABLE'

export interface OfflineOrderPeriod {
  rentalOrderId: number
  orderNo: string | null
  occupyStartDate: ApiDate | null
  occupyEndDateExclusive: ApiDate | null
}

export interface OfflineHandover {
  id: number
  deviceId: number
  deviceNo: string
  status: 'OUT' | 'RETURNED' | 'MAINTENANCE'
  customerName: string | null
  customerMobile: string
  expectedReturnDate: ApiDate | null
  checkoutUserName: string | null
  checkoutTime: ApiDateTime
  returnUserName: string | null
  returnTime: ApiDateTime | null
  returnNote: string | null
  restoreUserName: string | null
  restoreTime: ApiDateTime | null
}

interface OfflineDeviceBase {
  deviceId: number
  deviceNo: string
  equipmentModelCode: string
  deviceStatus: string
  message: string
}

export interface OfflineCheckoutView extends OfflineDeviceBase {
  action: 'CHECKOUT'
  upcoming: OfflineOrderPeriod | null
  returnDateRequired: boolean
  returnDateMin: ApiDate
  returnDateMax: ApiDate | null
}

export interface OfflineCheckinView extends OfflineDeviceBase {
  action: 'CHECKIN'
  handover: OfflineHandover
}

export interface OfflineRepair {
  handoverId: number
  reportedByName: string | null
  reportedAt: ApiDateTime
  note: string | null
}

export interface OfflineRestoreView extends OfflineDeviceBase {
  action: 'RESTORE'
  repair: OfflineRepair
}

export interface OfflineBlockedView extends OfflineDeviceBase {
  action: 'BLOCKED'
  blockReason: OfflineBlockReason
  orders: OfflineOrderPeriod[]
}

export type OfflineDeviceView = OfflineCheckoutView | OfflineCheckinView | OfflineRestoreView | OfflineBlockedView

export interface OfflineCommandResult {
  outcome: 'APPLIED' | 'REPLAYED' | 'DONE_BY_OTHER'
  message: string
  deviceStatus: string
  handover: OfflineHandover
}

export interface OfflineCheckoutRequest {
  deviceId: number
  requestKey: string
  customerMobile: string
  customerName?: string
  expectedReturnDate?: string
}

export type OfflineCheckinResult = 'OK' | 'PROBLEM'

export interface OfflineCheckinRequest {
  deviceId: number
  handoverId: number
  requestKey: string
  result: OfflineCheckinResult
  note?: string
}

export interface OfflineRestoreRequest {
  deviceId: number
  handoverId: number
  requestKey: string
}

export type CarryTripDelivery = 'NOT_DELIVERED' | 'DELIVERED' | 'DELIVERED_BY_OTHER'

export interface CarryTripSummary {
  id: number
  ownerUserId: number
  ownerName: string
  status: 'OPEN' | 'CLOSED'
  startedAt: ApiDateTime
  closedAt: ApiDateTime | null
  deviceCount: number
  deliveredCount: number
  deliveredByOtherCount: number
  concertDate: ApiDate | null
  concertName: string | null
}

export interface CarryTripLine {
  deviceId: number
  deviceNo: string
  equipmentModelCode: string
  deviceStatus: string
  addedAt: ApiDateTime
  delivery: CarryTripDelivery
  deliveredByName: string | null
  deliveredAt: ApiDateTime | null
}

export interface CarryTrip extends CarryTripSummary {
  lines: CarryTripLine[]
}

export interface CarryTripConcertRequest {
  concertDate?: string
  concertName?: string
}

export interface CarryConcertSummary {
  concertDate: ApiDate
  concertName: string
  machineCount: number
  standCount: number
  staffCount: number
}

export interface CarryConcertModel {
  modelCode: string | null
  stand: boolean
  count: number
}

export interface CarryConcertStaff {
  userId: number
  name: string | null
  machineCount: number
  standCount: number
}

export interface CarryConcertDevice {
  deviceId: number
  deviceNo: string | null
  modelCode: string | null
  stand: boolean
  carriers: (string | null)[]
}

export interface CarryConcertDetail extends CarryConcertSummary {
  models: CarryConcertModel[]
  staff: CarryConcertStaff[]
  devices: CarryConcertDevice[]
}

const quiet = { hideErrorToast: true }

export function getOfflineDevice(deviceId: number) {
  return http.get<OfflineDeviceView>('/rental/staff/offline/device', { deviceId }, undefined, quiet)
}

export function offlineCheckout(data: OfflineCheckoutRequest) {
  return http.post<OfflineCommandResult>('/rental/staff/offline/checkout', data, undefined, undefined, quiet)
}

export function offlineCheckin(data: OfflineCheckinRequest) {
  return http.post<OfflineCommandResult>('/rental/staff/offline/checkin', data, undefined, undefined, quiet)
}

export function offlineRestore(data: OfflineRestoreRequest) {
  return http.post<OfflineCommandResult>('/rental/staff/offline/restore', data, undefined, undefined, quiet)
}

export function openCurrentCarryTrip() {
  return http.post<CarryTrip>('/rental/staff/carry-trips/current')
}

export function addCarryTripLine(tripId: number, deviceId: number) {
  return http.post<CarryTripLine>(`/rental/staff/carry-trips/${tripId}/lines`, { deviceId })
}

export function removeCarryTripLine(tripId: number, deviceId: number) {
  return http.post<boolean>(`/rental/staff/carry-trips/${tripId}/lines/remove`, { deviceId })
}

export function closeCarryTrip(tripId: number) {
  return http.post<CarryTrip>(`/rental/staff/carry-trips/${tripId}/close`)
}

export function getCarryTrips(params: { date: string, ownerUserId?: number, pageNo: number, pageSize: number }) {
  return http.get<PageResult<CarryTripSummary>>('/rental/staff/carry-trips', params)
}

export function getCarryTrip(tripId: number) {
  return http.get<CarryTrip>(`/rental/staff/carry-trips/${tripId}`)
}

export function setCarryTripConcert(tripId: number, data: CarryTripConcertRequest) {
  return http.post<CarryTrip>(`/rental/staff/carry-trips/${tripId}/concert`, data)
}

export function getCarryConcerts(params: { date?: string, pageNo: number, pageSize: number }) {
  return http.get<PageResult<CarryConcertSummary>>('/rental/staff/carry-concerts', params)
}

/** 演唱会明细接口用这个错误码表示“这一天没有这场演出的带货记录”（场次的清单都改走或移空了）。 */
export const CONCERT_GONE_CODE = 1_040_008_001

export function getCarryConcertDetail(date: string, name: string) {
  return http.get<CarryConcertDetail>('/rental/staff/carry-concerts/detail', { date, name }, undefined, quiet)
}
