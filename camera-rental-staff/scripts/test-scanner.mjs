import assert from 'node:assert/strict'
import fs from 'node:fs'
import { createRequire } from 'node:module'
import os from 'node:os'
import path from 'node:path'
import { pathToFileURL } from 'node:url'
import ts from 'typescript'

// Mock 只替代 Native.js 和页面生命周期；加载实际适配器/消费逻辑。
const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'staff-scanner-test-'))
const vueUrl = pathToFileURL(createRequire(import.meta.url).resolve('vue/dist/vue.runtime.esm-bundler.js')).href
const vue = `'${vueUrl}'`
function compile(source, target, replacements = []) {
  let code = ts.transpileModule(fs.readFileSync(new URL(source, import.meta.url), 'utf8'), {
    compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ES2022 },
  }).outputText
  for (const [from, to] of replacements)
    code = code.replace(from, to)
  fs.writeFileSync(path.join(dir, target), code)
}

try {
  compile('../src/services/scanner/android.ts', 'android.mjs')
  const { AndroidScanner } = await import(pathToFileURL(path.join(dir, 'android.mjs')))
  const native = { mode: 1, opened: false, receiver: undefined, registrations: 0, closes: 0, failSwitch: false }
  const manager = {
    getScannerState: () => native.opened,
    openScanner: () => (native.opened = true),
    closeScanner: () => {
      native.closes++
      native.opened = false
      return true
    },
    getOutputMode: () => native.mode,
    switchOutputMode: (mode) => {
      if (native.failSwitch && mode === 0)
        return false
      native.mode = mode
      return true
    },
    getParameterString: () => ['vendor.custom.action', 'custom_data'],
    startDecode: () => true,
    stopDecode: () => true,
  }
  const activity = {
    registerReceiver: (receiver, _filter, flag) => {
      assert.equal(flag, 2)
      native.receiver = receiver
      native.registrations++
    },
    unregisterReceiver: () => { native.receiver = undefined },
  }
  globalThis.plus = { android: {
    newObject: name => name.includes('ScanManager') ? manager : { addAction() {} },
    runtimeMainActivity: () => activity,
    getAttribute: (_target, name) => name === 'SDK_INT' ? 33 : 1,
    implements: (_name, receiver) => receiver,
    invoke: (target, name, ...args) => target[name](...args),
  } }
  const adapter = new AndroidScanner()
  const results = []
  adapter.initialize(value => results.push(value))
  adapter.initialize(value => results.push(value))
  assert.equal(native.registrations, 1, '重复初始化不能重复注册')
  assert.equal(native.mode, 0)
  const receiver = native.receiver
  const intent = (action, text) => ({
    getAction: () => action,
    getStringExtra: (key) => {
      assert.equal(key, 'custom_data')
      return text
    },
  })
  receiver.onReceive(null, intent('unrelated', 'ignored'))
  receiver.onReceive(null, intent('vendor.custom.action', '  TEST-01  '))
  assert.deepEqual(results, ['TEST-01'], '使用设备配置的 Action/key，忽略其他广播')
  adapter.dispose()
  receiver.onReceive(null, intent('vendor.custom.action', 'late'))
  assert.deepEqual(results, ['TEST-01'], '释放后的晚到广播不投递')
  assert.equal(native.mode, 1, '退出恢复键盘模式')
  assert.equal(native.closes, 1, '只关闭本适配器开启的扫描引擎')
  native.failSwitch = true
  assert.throws(() => adapter.initialize(() => {}), /广播模式/)
  assert.equal(native.receiver, undefined, '初始化失败回滚监听')
  assert.equal(native.mode, 1)
  native.failSwitch = false
  native.opened = true
  const closes = native.closes
  adapter.initialize(() => {})
  adapter.dispose()
  assert.equal(native.opened, true, '保留原本开启的扫描引擎')
  assert.equal(native.closes, closes)
  console.log('PASS native: 自定义协议、幂等注册、晚到广播、模式恢复、失败回滚、引擎所有权')

  fs.writeFileSync(path.join(dir, 'mocks.mjs'), `
export const hooks = { show: [], hide: [], unload: [] }
export const onShow = cb => hooks.show.push(cb)
export const onHide = cb => hooks.hide.push(cb)
export const onUnload = cb => hooks.unload.push(cb)
export const listeners = new Set()
export const scannerConnected = { value: true }
export const scanner = {
  initialize: async () => {}, stopDecode: () => {}, start: async () => {},
  subscribe: cb => { listeners.add(cb); return () => listeners.delete(cb) },
  scanCamera: async () => ({ text: 'camera', source: 'camera', receivedAt: 4000 })
}
`)
  compile('../src/hooks/useStaffScanner.ts', 'hook.mjs', [
    ['\'@dcloudio/uni-app\'', '\'./mocks.mjs\''],
    ['\'@/services/scanner\'', '\'./mocks.mjs\''],
    ['\'vue\'', vue],
  ])
  const { useStaffScanner } = await import(pathToFileURL(path.join(dir, 'hook.mjs')))
  const { hooks, listeners, scannerConnected } = await import(pathToFileURL(path.join(dir, 'mocks.mjs')))
  const toasts = []
  globalThis.uni = { showToast: value => toasts.push(value.title) }
  const seen = []
  let finish
  const page = useStaffScanner(async (result) => {
    seen.push(result.text)
    if (result.text === 'first')
      await new Promise((resolve) => { finish = resolve })
    if (result.text === 'fail')
      throw new Error('network')
  }, 'device')
  const emit = (text, receivedAt) => listeners.forEach(cb => cb({ text, receivedAt, source: 'vendor-broadcast' }))
  const flush = () => new Promise(resolve => setImmediate(resolve))
  hooks.show.forEach(cb => cb())
  hooks.show.forEach(cb => cb())
  assert.equal(listeners.size, 1)
  emit('first', 1000)
  emit('busy', 1100)
  assert.deepEqual(seen, ['first'])
  assert.ok(toasts.some(text => text.includes('上一条')))
  finish()
  await flush()
  emit('first', 1200)
  assert.deepEqual(seen, ['first'], '短时间重复码去重')
  emit('fail', 2000)
  await flush()
  emit('fail', 2100)
  await flush()
  assert.equal(seen.filter(text => text === 'fail').length, 2, '失败可立即重试')
  scannerConnected.value = false
  await page.scan()
  assert.equal(seen.at(-1), 'camera')
  hooks.hide.forEach(cb => cb())
  emit('hidden', 5000)
  assert.equal(listeners.size, 0)
  assert.equal(seen.at(-1), 'camera', '隐藏页不消费')
  console.log('PASS lifecycle: 单页订阅、忙碌提示、重复码抑制、失败重试、相机回退、隐藏页隔离')

  emit('53547118', 6000)
  await flush()
  assert.equal(seen.at(-1), 'camera', '隐藏页仍不消费')
  hooks.show.forEach(cb => cb())
  emit('53547118', 7000)
  await flush()
  assert.equal(seen.at(-1), '53547118', '扫码头没有码制，照旧交给页面')
  hooks.unload.forEach(cb => cb())

  compile('../src/services/scanner/scanFormat.ts', 'scanFormat.mjs')
  compile('../src/services/scanner/index.ts', 'scanner.mjs', [
    ['\'./android\'', '\'./android.mjs\''],
    ['\'./scanFormat\'', '\'./scanFormat.mjs\''],
    ['\'vue\'', vue],
  ])
  compile('../src/hooks/useStaffScanner.ts', 'camera-hook.mjs', [
    ['\'@dcloudio/uni-app\'', '\'./mocks.mjs\''],
    ['\'@/services/scanner\'', '\'./scanner.mjs\''],
    ['\'vue\'', vue],
  ])
  fs.writeFileSync(path.join(dir, 'http.mjs'), `
export const requests = []
const devices = [{ id: 7, deviceNo: 'X300U-01', serialNumber: 'SN-X300U-0001', equipmentModelCode: 'X300U', status: 'AVAILABLE', enabled: true },
  { id: 8, deviceNo: 'A7M4-02', serialNumber: '20481637', equipmentModelCode: 'A7M4', status: 'AVAILABLE', enabled: true }]
export const http = {
  get: async (url, query) => {
    requests.push(url + ' ' + query.keyword)
    const list = devices.filter(item => item.deviceNo.includes(query.keyword) || item.serialNumber.includes(query.keyword))
    return { list, total: list.length }
  },
  post: async (url, body) => {
    requests.push(url)
    if (body.payload === 'CRD1|X300U-01|X300U|0123456789abcdef')
      return devices[0]
    throw { code: 1040002002, msg: '设备二维码无效，请确认扫的是本系统的标签' }
  },
}
`)
  compile('../src/api/rental/device.ts', 'device.mjs', [['\'@/http/http\'', '\'./http.mjs\'']])
  const { useStaffScanner: useCameraScanner } = await import(pathToFileURL(path.join(dir, 'camera-hook.mjs')))
  const { lookupRentalDevice } = await import(pathToFileURL(path.join(dir, 'device.mjs')))
  const { requests } = await import(pathToFileURL(path.join(dir, 'http.mjs')))
  const { ref } = await import(vueUrl)
  // 照 1.1.2 安装包 __uniappscan.js：scanType 的 qrCode/barCode 决定解码器认哪些码制，成功时回传 EAN_8、CODE_128 这类名字。
  const symbology = { QR_CODE: 'qrCode', EAN_8: 'barCode', EAN_13: 'barCode', UPC_E: 'barCode', CODE_128: 'barCode' }
  let frame
  globalThis.plus.os = { name: 'iOS' }
  globalThis.uni.scanCode = ({ scanType }) => {
    const allowed = frame.scanType === undefined || scanType.includes(symbology[frame.scanType])
    return allowed ? Promise.resolve({ ...frame }) : new Promise(() => {})
  }
  const cameraPage = (target) => {
    const found = []
    const errors = []
    hooks.show.length = 0
    const handle = useCameraScanner(async (scan) => {
      try {
        found.push((await lookupRentalDevice(scan.text, scan)).deviceNo)
      } catch (error) {
        errors.push(error.message)
      }
    }, target)
    hooks.show.forEach(cb => cb())
    return { found, errors, scan: async (reading) => {
      frame = reading
      await handle.scan()
      await flush()
    } }
  }
  const label = { scanType: 'QR_CODE', result: 'CRD1|X300U-01|X300U|0123456789abcdef' }

  const devicePage = cameraPage('device')
  const notices = []
  globalThis.uni.showToast = value => notices.push(value)
  const productNotice = { title: '这是商品条码，请扫设备二维码或序列号条码', icon: 'none', duration: 3000 }
  await devicePage.scan({ scanType: 'EAN_8', result: '53547118' })
  assert.deepEqual(requests, [], '误读成 EAN-8 时不发查询')
  assert.deepEqual(notices, [productNotice], '提示改短，显示 3 秒')
  await devicePage.scan(label)
  assert.deepEqual(devicePage.found, ['X300U-01'], '提示后马上再扫，二维码照常查到')
  assert.deepEqual(requests, ['/rental/device/resolve-qr'])
  for (const misread of [{ scanType: 'EAN_13', result: '6901234567892' }, { scanType: 'UPC_E', result: '01234565' }]) {
    await devicePage.scan(misread)
  }
  assert.equal(requests.length, 1, '换成 EAN-13、UPC-E 也不发查询')
  await devicePage.scan({ scanType: 'CODE_128', result: 'SN-X300U-0001' })
  assert.deepEqual(devicePage.found, ['X300U-01', 'X300U-01'], 'Code 128 序列号照常查到')
  await devicePage.scan({ scanType: 'CODE_128', result: '20481637' })
  assert.equal(devicePage.found.at(-1), 'A7M4-02', '全是数字的 Code 128 序列号也照常查到')
  await devicePage.scan({ scanType: 'CODE_128', result: 'SN-UNKNOWN-9' })
  const notFound = '扫到的是条形码（Code 128：SN-UNKNOWN-9），没有对应的设备。如果扫的是捷租达标签，请对准二维码再扫一次'
  assert.equal(devicePage.errors.at(-1), notFound)
  await devicePage.scan({ scanType: undefined, result: '53547118' })
  assert.equal(requests.at(-1), '/rental/device/page 53547118', '拿不到码制时照旧查询')
  assert.equal(devicePage.errors.at(-1), '未找到完全匹配的设备，请核对完整编号或扫描永久二维码')

  const scanTarget = ref('waybill')
  const shipPage = cameraPage(scanTarget)
  const waybills = []
  hooks.show.length = 0
  const ship = useCameraScanner(scan => waybills.push(scan.text), scanTarget)
  hooks.show.forEach(cb => cb())
  frame = { scanType: 'EAN_13', result: '6901234567892' }
  await ship.scan()
  frame = { scanType: 'CODE_128', result: 'SF1234567890123' }
  await ship.scan()
  assert.deepEqual(waybills, ['6901234567892', 'SF1234567890123'], '扫运单那一步不按码制拦')
  scanTarget.value = 'device'
  frame = { scanType: 'EAN_13', result: '6901234567892' }
  await ship.scan()
  assert.deepEqual(waybills, ['6901234567892', 'SF1234567890123'], '发货页切到扫设备后拦商品条码')
  assert.equal(shipPage.found.length, 0)
  console.log('PASS camera: 商品条码不发查询且能马上再扫、二维码和 Code 128 照常查到、查不到时写出条形码、无码制照旧、运单不拦、扫码头不变')
} finally {
  fs.rmSync(dir, { recursive: true, force: true })
  delete globalThis.plus
  delete globalThis.uni
}
