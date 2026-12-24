import { useToast } from '@wot-ui/ui/components/wd-toast'
import { ref } from 'vue'
import { getOfflineDevice, offlineCheckin, offlineCheckout, offlineRestore } from '@/api/rental/offline'
import type { OfflineCheckinResult, OfflineCommandResult, OfflineDeviceView } from '@/api/rental/offline'
import type { CheckoutFields, OfflineCommand, OfflineSettled } from '@/models/rental/offlineHandover'
import { isServerRejection, offlineViewKey, readableError } from '@/models/rental/offlineHandover'
import { operationKey } from '@/models/rental/staffOperations'

export function useOfflineHandover(onChanged: () => Promise<void>) {
  const toast = useToast()
  const view = ref<OfflineDeviceView>()
  const loading = ref(false)
  const submitting = ref(false)
  const error = ref('')
  const settled = ref<OfflineSettled>()
  let deviceId: number | undefined
  let loadSeq = 0
  let pendingRequest: { scope: string, key: string } | undefined

  async function refresh() {
    const id = deviceId
    if (id == null)
      return
    const seq = ++loadSeq
    loading.value = true
    try {
      const next = await getOfflineDevice(id)
      if (seq === loadSeq)
        view.value = next
    } catch (err) {
      if (seq === loadSeq)
        error.value = readableError(err, '线下交付状态获取失败，请重试')
    } finally {
      if (seq === loadSeq)
        loading.value = false
    }
  }

  function select(id: number) {
    deviceId = id
    view.value = undefined
    error.value = ''
    settled.value = undefined
    return refresh()
  }

  function clear() {
    deviceId = undefined
    loadSeq++
    view.value = undefined
    loading.value = false
    error.value = ''
    settled.value = undefined
  }

  function retry() {
    error.value = ''
    return refresh()
  }

  async function submit(target: OfflineDeviceView, command: OfflineCommand, send: (requestKey: string) => Promise<OfflineCommandResult>) {
    if (submitting.value)
      return
    const scope = offlineViewKey(target)
    const requestKey = pendingRequest?.scope === scope ? pendingRequest.key : operationKey('offline')
    pendingRequest = { scope, key: requestKey }
    submitting.value = true
    error.value = ''
    try {
      const result = await send(requestKey)
      pendingRequest = undefined
      if (result.outcome === 'DONE_BY_OTHER')
        toast.warning(result.message)
      else
        toast.success(result.message)
      if (deviceId !== target.deviceId)
        return
      settled.value = { command, result }
      await onChanged()
    } catch (err) {
      if (deviceId !== target.deviceId)
        return
      error.value = readableError(err, '网络异常，结果未确认；请再次点击确认，不会重复办理')
      if (isServerRejection(err))
        await Promise.all([refresh(), onChanged()])
    } finally {
      submitting.value = false
    }
  }

  function checkout(fields: CheckoutFields) {
    const target = view.value
    if (target?.action !== 'CHECKOUT')
      return
    return submit(target, 'CHECKOUT', requestKey => offlineCheckout({ deviceId: target.deviceId, requestKey, ...fields }))
  }

  function checkin(result: OfflineCheckinResult, note?: string) {
    const target = view.value
    if (target?.action !== 'CHECKIN')
      return
    return submit(target, 'CHECKIN', requestKey => offlineCheckin({ deviceId: target.deviceId, handoverId: target.handover.id, requestKey, result, note }))
  }

  function restore() {
    const target = view.value
    if (target?.action !== 'RESTORE')
      return
    return submit(target, 'RESTORE', requestKey => offlineRestore({ deviceId: target.deviceId, handoverId: target.repair.handoverId, requestKey }))
  }

  return { view, loading, submitting, error, settled, select, clear, retry, checkout, checkin, restore }
}
