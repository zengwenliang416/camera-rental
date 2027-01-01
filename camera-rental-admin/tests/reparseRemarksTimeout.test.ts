import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import type { InternalAxiosRequestConfig } from 'axios'
import { createServer, type ViteDevServer } from 'vite'

const root = new URL('..', import.meta.url).pathname
const stubs: Record<string, string> = {
  'element-plus': 'export const ElMessage = {}, ElMessageBox = {}, ElNotification = {}',
  '/src/router': 'export const resetRouter = () => undefined',
  '/src/hooks/web/useCache': 'export const deleteUserCache = () => undefined',
  '/src/utils/auth': `const none = () => undefined
    export { none as getAccessToken, none as getRefreshToken, none as getTenantId,
      none as getVisitTenantId, none as removeToken, none as setToken }`,
  '/src/utils/encrypt': "export const ApiEncrypt = { getEncryptHeader: () => 'X-Api-Encrypt' }"
}
const UNIFIED_TIMEOUT_MS = 30_000
const SLOWEST_MEASURED_REPARSE_MS = 125_000
const LONGEST_ACCEPTABLE_WAIT_MS = 600_000

const stubFor = (id: string) => Object.keys(stubs).find((name) => id.endsWith(name))

let server: ViteDevServer
const timeouts = new Map<string, number | undefined>()

before(async () => {
  Object.assign(globalThis, { useI18n: () => ({ t: (key: string) => key }) })
  server = await createServer({
    configFile: false,
    root,
    appType: 'custom',
    server: { middlewareMode: true },
    optimizeDeps: { noDiscovery: true },
    resolve: { alias: { '@': `${root}/src` } },
    plugins: [
      {
        name: 'request-test-stubs',
        enforce: 'pre',
        resolveId: (id) => (stubFor(id) ? `\0stub:${stubFor(id)}` : undefined),
        load: (id) => (id.startsWith('\0stub:') ? stubs[id.slice('\0stub:'.length)] : undefined)
      }
    ]
  })
  const { service } = await server.ssrLoadModule('/src/config/axios/service.ts')
  service.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
    timeouts.set(config.url!, config.timeout)
    return {
      data: { code: 0, data: {} },
      status: 200,
      statusText: '',
      headers: {},
      config,
      request: {}
    }
  }
})

after(async () => {
  await server.close()
})

test('only the remark reparse waits longer than the unified 30 seconds, and not forever', async () => {
  const api = await server.ssrLoadModule('/src/api/rental/xianyu.ts')

  await api.reparseXianyuSellerRemarks()
  await api.convertXianyuOrder(1)
  await api.getXianyuOrderPage({ pageNo: 1, pageSize: 10 })

  const reparse = timeouts.get('/rental/xianyu/order/reparse-remarks')!
  assert.ok(reparse > SLOWEST_MEASURED_REPARSE_MS, `reparse gives up after ${reparse} ms`)
  assert.ok(reparse <= LONGEST_ACCEPTABLE_WAIT_MS, `reparse gives up after ${reparse} ms`)
  assert.equal(timeouts.get('/rental/xianyu/order/convert'), UNIFIED_TIMEOUT_MS)
  assert.equal(timeouts.get('/rental/xianyu/order/page'), UNIFIED_TIMEOUT_MS)
})
