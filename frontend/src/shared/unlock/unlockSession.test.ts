import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory } from 'vue-router'
import { createDeviceApp } from '../device/deviceApp'
import { createDeviceStore } from '../device/deviceStore'
import { memoryStorage } from '../device/testStorage'

const PIN = '1234'
const page = { render: () => null }

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status })
const errorResponse = (status: number, code: string) =>
  json(status, { code, message: 'x', timestamp: '2026-12-01T00:00:00Z' })

type Call = { url: string; method: string; headers: Headers; body: unknown; keepalive?: boolean }

function setup(override?: (call: Call) => Response | Promise<Response> | undefined) {
  const storage = memoryStorage()
  createDeviceStore('pos', storage).save({ deviceId: 1, name: '櫃台', deviceToken: 'test-token-device' })
  const calls: Call[] = []
  let issued = 0
  const device = createDeviceApp('pos', {
    storage,
    history: createMemoryHistory(),
    homePage: page,
    pairPage: page,
    pages: [
      { path: '/staff', component: page, meta: { unlock: 'EMPLOYEE_MANAGE' } },
      { path: '/staff/audit', component: page, meta: { unlock: 'EMPLOYEE_MANAGE' } },
      { path: '/devices', component: page, meta: { unlock: 'DEVICE_MANAGE' } },
    ],
    fetch: async (url, init) => {
      const call = {
        url,
        method: init.method!,
        headers: new Headers(init.headers),
        body: init.body,
        keepalive: init.keepalive,
      }
      calls.push(call)
      const custom = await override?.(call)
      if (custom) return custom
      if (url === '/api/staff/unlock' && call.method === 'POST') {
        return json(200, { unlockToken: `test-token-unlock-${++issued}`, function: 'EMPLOYEE_MANAGE' })
      }
      return call.method === 'DELETE' ? new Response(null, { status: 204 }) : json(200, [])
    },
  })
  const releases = () => calls.filter((c) => c.method === 'DELETE' && c.url === '/api/staff/unlock')
  return { device, unlock: device.unlock, calls, releases, storage }
}

beforeEach(() => {
  vi.spyOn(console, 'error').mockImplementation(() => {})
})
afterEach(() => vi.restoreAllMocks())

describe('管理者解鎖', () => {
  it('解鎖後只存記憶體，受管控請求帶解鎖憑證', async () => {
    const { unlock, calls, storage } = setup()
    expect(unlock.isUnlocked('EMPLOYEE_MANAGE')).toBe(false)
    await unlock.unlock('EMPLOYEE_MANAGE', PIN)
    expect(JSON.parse(calls[0].body as string)).toEqual({ pin: PIN, function: 'EMPLOYEE_MANAGE' })
    expect(unlock.isUnlocked('EMPLOYEE_MANAGE')).toBe(true)
    expect(unlock.isUnlocked('DEVICE_MANAGE')).toBe(false)
    await unlock.request('GET', '/api/staff/employees')
    expect(calls[1].headers.get('X-Unlock-Token')).toBe('test-token-unlock-1')
    expect(storage.keys().map((key) => storage.getItem(key)).join()).not.toMatch(/unlock|1234/)
  })

  it('解鎖失敗不記任何狀態', async () => {
    const { unlock } = setup(() => errorResponse(403, 'NOT_MANAGER'))
    await expect(unlock.unlock('EMPLOYEE_MANAGE', PIN)).rejects.toMatchObject({ code: 'NOT_MANAGER' })
    expect(unlock.isUnlocked('EMPLOYEE_MANAGE')).toBe(false)
  })

  it('離開管控頁面即呼叫釋放', async () => {
    const { device, unlock, releases } = setup()
    await device.router.push('/staff')
    await unlock.unlock('EMPLOYEE_MANAGE', PIN)
    await device.router.push('/')
    expect(releases()).toHaveLength(1)
    expect(releases()[0].headers.get('X-Unlock-Token')).toBe('test-token-unlock-1')
    expect(unlock.isUnlocked('EMPLOYEE_MANAGE')).toBe(false)
  })

  it('同一功能的頁面之間切換不釋放，換到另一功能就釋放', async () => {
    const { device, unlock, releases } = setup()
    await device.router.push('/staff')
    await unlock.unlock('EMPLOYEE_MANAGE', PIN)
    await device.router.push('/staff/audit')
    expect(releases()).toHaveLength(0)
    await device.router.push('/devices')
    expect(releases()).toHaveLength(1)
  })

  it('沒有解鎖時離開不呼叫釋放', async () => {
    const { device, unlock, releases } = setup()
    await device.router.push('/staff')
    await device.router.push('/')
    unlock.release()
    expect(releases()).toHaveLength(0)
  })

  it('解鎖途中離開，拿到憑證後立刻釋放且不保留', async () => {
    let respond!: (r: Response) => void
    const { device, unlock, releases } = setup((call) =>
      call.method === 'POST' ? new Promise<Response>((resolve) => (respond = resolve)) : undefined,
    )
    await device.router.push('/staff')
    const pending = unlock.unlock('EMPLOYEE_MANAGE', PIN)
    await device.router.push('/')
    respond(json(200, { unlockToken: 'test-token-unlock-late', function: 'EMPLOYEE_MANAGE' }))
    await pending
    expect(unlock.isUnlocked('EMPLOYEE_MANAGE')).toBe(false)
    expect(releases()).toHaveLength(1)
    expect(releases()[0].headers.get('X-Unlock-Token')).toBe('test-token-unlock-late')
  })

  it('解鎖途中換到另一功能的頁面，晚到的憑證也立刻釋放', async () => {
    let respond!: (r: Response) => void
    const { device, unlock, releases } = setup((call) =>
      call.method === 'POST' ? new Promise<Response>((resolve) => (respond = resolve)) : undefined,
    )
    await device.router.push('/staff')
    const pending = unlock.unlock('EMPLOYEE_MANAGE', PIN)
    await device.router.push('/devices')
    respond(json(200, { unlockToken: 'test-token-unlock-late', function: 'EMPLOYEE_MANAGE' }))
    await pending
    expect(unlock.current()).toBeNull()
    expect(releases()).toHaveLength(1)
  })

  it('關閉分頁時以 keepalive 釋放', async () => {
    const { unlock, releases } = setup()
    await unlock.unlock('EMPLOYEE_MANAGE', PIN)
    unlock.release()
    expect(releases()[0].keepalive).toBe(true)
  })

  it('釋放失敗也清掉本機狀態且不丟例外', async () => {
    const { unlock } = setup((call) => {
      if (call.method === 'DELETE') throw new TypeError('offline')
      return undefined
    })
    await unlock.unlock('EMPLOYEE_MANAGE', PIN)
    expect(() => unlock.release()).not.toThrow()
    expect(unlock.isUnlocked('EMPLOYEE_MANAGE')).toBe(false)
  })

  it('受管控請求回 FORBIDDEN 視為失效，回到解鎖畫面', async () => {
    const { unlock } = setup((call) => (call.method === 'GET' ? errorResponse(403, 'FORBIDDEN') : undefined))
    await unlock.unlock('EMPLOYEE_MANAGE', PIN)
    await expect(unlock.request('GET', '/api/staff/employees')).rejects.toMatchObject({ code: 'FORBIDDEN' })
    expect(unlock.isUnlocked('EMPLOYEE_MANAGE')).toBe(false)
  })

  it('其他錯誤保留解鎖', async () => {
    const { unlock } = setup((call) => (call.method === 'GET' ? errorResponse(409, 'LAST_MANAGER') : undefined))
    await unlock.unlock('EMPLOYEE_MANAGE', PIN)
    await expect(unlock.request('GET', '/api/staff/employees')).rejects.toBeTruthy()
    expect(unlock.isUnlocked('EMPLOYEE_MANAGE')).toBe(true)
  })

  it('未解鎖時受管控請求不送出', async () => {
    const { unlock, calls } = setup()
    await expect(unlock.request('GET', '/api/staff/employees')).rejects.toMatchObject({ code: 'FORBIDDEN' })
    expect(calls).toHaveLength(0)
  })
})
