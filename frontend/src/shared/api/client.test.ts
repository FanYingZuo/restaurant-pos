import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApiClient, type ApiClientOptions } from './client'
import { ApiError } from './errors'
import { createKeyKeeper } from './requestKey'

const DEVICE = 'test-token-device'
const SESSION = 'test-token-session'
const UNLOCK = 'test-token-unlock'
const VALID_ID = /^[A-Za-z0-9_-]{1,64}$/

const json = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...headers } })

const errorBody = (code: string) => ({ code, message: '後端訊息', timestamp: '2026-12-01T00:00:00Z' })

function setup(responder: () => Response | Promise<Response> = () => json(200, {}), options: ApiClientOptions = {}) {
  const fetch = vi.fn(async (_url: string, _init: RequestInit) => responder())
  const client = createApiClient({
    fetch,
    deviceToken: () => DEVICE,
    sessionToken: () => SESSION,
    unlockToken: (fn) => `${UNLOCK}-${fn}`,
    ...options,
  })
  const sent = (call = 0) => {
    const [url, init] = fetch.mock.calls[call]
    return { url, init, headers: new Headers(init.headers) }
  }
  return { client, fetch, sent }
}

async function failureOf(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise
  } catch (error) {
    expect(error).toBeInstanceOf(ApiError)
    return error as ApiError
  }
  throw new Error('預期請求失敗')
}

let consoleCalls: unknown[][]

beforeEach(() => {
  consoleCalls = []
  for (const method of ['log', 'info', 'warn', 'error', 'debug'] as const) {
    vi.spyOn(console, method).mockImplementation((...args: unknown[]) => {
      consoleCalls.push(args)
    })
  }
})

afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('標頭自動帶入', () => {
  it.each(['/api/pos/tables', '/api/staff/clock-in', '/api/kds/stations/K1/items'])(
    'H1 %s 帶裝置憑證',
    async (path) => {
      const { client, sent } = setup()
      await client.request('GET', path)
      expect(sent().headers.get('X-Device-Token')).toBe(DEVICE)
      expect(sent().headers.has('X-Session-Token')).toBe(false)
    },
  )

  it('H2 顧客用餐紀錄只帶顧客 token', async () => {
    const { client, sent } = setup()
    await client.request('GET', '/api/customer/sessions/1/orders')
    expect(sent().headers.get('X-Session-Token')).toBe(SESSION)
    expect(sent().headers.has('X-Device-Token')).toBe(false)
  })

  it.each(['/api/pairing', '/api/customer/menu', '/api/customer/images/abc.jpg'])('H3 %s 不帶憑證', async (path) => {
    const { client, sent } = setup()
    await client.request('GET', path)
    for (const header of ['X-Device-Token', 'X-Session-Token', 'X-Unlock-Token']) {
      expect(sent().headers.has(header)).toBe(false)
    }
  })

  it('H4 指定解鎖功能才帶該功能的解鎖憑證', async () => {
    const { client, sent } = setup()
    await client.request('GET', '/api/staff/employees', { unlock: 'EMPLOYEE_MANAGE' })
    await client.request('GET', '/api/staff/employees')
    expect(sent(0).headers.get('X-Unlock-Token')).toBe(`${UNLOCK}-EMPLOYEE_MANAGE`)
    expect(sent(1).headers.has('X-Unlock-Token')).toBe(false)
  })

  it('H5 沒有可用的憑證時不送空標頭', async () => {
    const { client, sent } = setup(undefined, {
      deviceToken: () => null,
      sessionToken: () => '',
      unlockToken: () => null,
    })
    await client.request('GET', '/api/pos/tables', { unlock: 'TABLE_LAYOUT' })
    await client.request('GET', '/api/customer/sessions/1')
    expect(sent(0).headers.has('X-Device-Token')).toBe(false)
    expect(sent(0).headers.has('X-Unlock-Token')).toBe(false)
    expect(sent(1).headers.has('X-Session-Token')).toBe(false)
  })

  it.each([
    'https://evil.example/api/pos/tables',
    '//evil.example/api/pos/tables',
    'api/pos/tables',
    '/other',
    '/apix/pos',
    '/api/../other',
    '/api/%2e%2e/other',
    '/api/customer/sessions/../../pos/tables',
    '/api\\pos\\tables',
  ])('H6 拒絕 %s 且不送出請求', async (path) => {
    const { client, fetch } = setup()
    await expect(client.request('GET', path)).rejects.toThrow()
    expect(fetch).not.toHaveBeenCalled()
  })

  it('H6 不跟隨重新導向，避免憑證被帶到別處', async () => {
    const { client, sent } = setup()
    await client.request('GET', '/api/pos/tables')
    expect(sent().init.redirect).toBe('error')
  })
})

describe('請求與回應', () => {
  it('R1 一般資料送 JSON', async () => {
    const { client, sent } = setup()
    await client.request('POST', '/api/pos/tables', { body: { tableNo: 'A1' } })
    expect(sent().init.method).toBe('POST')
    expect(sent().headers.get('Content-Type')).toBe('application/json')
    expect(sent().init.body).toBe('{"tableNo":"A1"}')
  })

  it('R1 圖片上傳不自行設定 Content-Type', async () => {
    const { client, sent } = setup()
    const form = new FormData()
    await client.request('PUT', '/api/pos/menu/items/1/image', { body: form })
    expect(sent().headers.has('Content-Type')).toBe(false)
    expect(sent().init.body).toBe(form)
  })

  it('R2 成功回應回傳資料', async () => {
    const { client } = setup(() => json(201, { id: 1, note: null }))
    await expect(client.request('POST', '/api/pos/tables')).resolves.toEqual({ id: 1, note: null })
  })

  it('R2 204 不回傳內容', async () => {
    const { client } = setup(() => new Response(null, { status: 204 }))
    await expect(client.request('DELETE', '/api/pos/tables/1')).resolves.toBeUndefined()
  })

  it('R3 帶憑證抓取圖片資料', async () => {
    const { client, sent } = setup(() => new Response('png-bytes', { headers: { 'Content-Type': 'image/png' } }))
    const blob = await client.requestBlob('/api/pos/sessions/1/qr')
    expect(await blob.text()).toBe('png-bytes')
    expect(sent().headers.get('X-Device-Token')).toBe(DEVICE)
  })

  it('R4 標準錯誤依錯誤碼顯示中文提示', async () => {
    const { client } = setup(() => json(409, errorBody('TABLE_OCCUPIED')))
    const error = await failureOf(client.request('POST', '/api/pos/sessions'))
    expect(error).toMatchObject({ kind: 'server', code: 'TABLE_OCCUPIED', status: 409, message: '桌位使用中' })
  })

  it('R4 判斷看錯誤碼而非狀態碼；圖片請求的錯誤相同', async () => {
    const { client } = setup(() => json(500, errorBody('QR_EXPIRED')))
    const error = await failureOf(client.requestBlob('/api/pos/sessions/1/qr'))
    expect(error).toMatchObject({ kind: 'server', code: 'QR_EXPIRED' })
  })

  it('R5 網路中斷標示為連線失敗且沒有錯誤碼', async () => {
    const { client } = setup(() => Promise.reject(new TypeError('fetch failed')))
    const error = await failureOf(client.request('GET', '/api/pos/tables'))
    expect(error).toMatchObject({ kind: 'network', code: null, status: null })
    expect(error.message).toMatch(/連線失敗/)
  })

  it.each([
    ['錯誤網頁', () => new Response('<html>raw-proxy-page</html>', { status: 502 })],
    ['缺欄位的 JSON', () => json(500, { error: 'raw-proxy-page' })],
    ['成功狀態但不是 JSON', () => new Response('<html>raw-proxy-page</html>', { status: 200 })],
    ['null', () => json(500, null)],
  ])('R6 非約定格式（%s）不顯示原始內容', async (_name, responder) => {
    const { client } = setup(responder)
    const error = await failureOf(client.request('GET', '/api/pos/tables'))
    expect(error).toMatchObject({ kind: 'unexpected', code: null })
    expect(error.message).not.toContain('raw-proxy-page')
    expect(JSON.stringify(consoleCalls)).not.toContain('raw-proxy-page')
  })

  it('R6 圖片請求拿到網頁也視為非預期回應', async () => {
    const { client } = setup(() => new Response('<html></html>', { headers: { 'Content-Type': 'text/html' } }))
    const error = await failureOf(client.requestBlob('/api/pos/sessions/1/qr'))
    expect(error.kind).toBe('unexpected')
  })

  it('R7 裝置憑證失效時通知呼叫端，其他錯誤不通知', async () => {
    const onDeviceTokenInvalid = vi.fn()
    const invalid = setup(() => json(401, errorBody('DEVICE_TOKEN_INVALID')), { onDeviceTokenInvalid })
    await failureOf(invalid.client.request('GET', '/api/pos/tables'))
    expect(onDeviceTokenInvalid).toHaveBeenCalledTimes(1)
    const other = setup(() => json(401, errorBody('SESSION_TOKEN_INVALID')), { onDeviceTokenInvalid })
    await failureOf(other.client.request('GET', '/api/customer/sessions/1'))
    expect(onDeviceTokenInvalid).toHaveBeenCalledTimes(1)
  })

  it.each([
    ['後端錯誤', () => json(409, errorBody('CONCURRENT_MODIFICATION'))],
    ['斷線', () => Promise.reject(new TypeError(`bad header ${DEVICE}`))],
  ])('R8 失敗（%s）不自動重送，錯誤物件與主控台不含憑證與內容', async (_name, responder) => {
    const { client, fetch } = setup(responder)
    const error = await failureOf(
      client.request('POST', '/api/staff/employees?q=fake-query', {
        unlock: 'EMPLOYEE_MANAGE',
        body: { pin: 'fake-body-value' },
      }),
    )
    expect(fetch).toHaveBeenCalledTimes(1)
    const exposed = [
      error.message,
      error.stack,
      String(error.cause),
      JSON.stringify(error),
      JSON.stringify(consoleCalls),
    ].join('\n')
    for (const secret of [DEVICE, UNLOCK, 'fake-body-value', 'fake-query']) {
      expect(exposed).not.toContain(secret)
    }
  })
})

describe('追蹤編號', () => {
  it('X1 每次送出都帶新的 X-Request-Id（含圖片請求）', async () => {
    const { client, sent } = setup()
    await client.request('GET', '/api/pos/tables')
    await client.request('GET', '/api/pos/tables')
    await client.requestBlob('/api/pos/sessions/1/qr')
    await client.request('GET', '/api/customer/menu')
    const ids = [0, 1, 2, 3].map((i) => sent(i).headers.get('X-Request-Id')!)
    for (const id of ids) expect(id).toMatch(VALID_ID)
    expect(new Set(ids).size).toBe(4)
  })

  it('X1 手動重送沿用冪等鍵但更換追蹤編號', async () => {
    let attempts = 0
    const { client, sent } = setup(() =>
      ++attempts === 1 ? Promise.reject(new TypeError('offline')) : json(201, {}),
    )
    const keeper = createKeyKeeper()
    const submit = () =>
      keeper.run('submit-1', (requestId) =>
        client.request('POST', '/api/customer/sessions/1/orders', { body: { requestId } }),
      )
    await expect(submit()).rejects.toBeInstanceOf(ApiError)
    await submit()
    expect(sent(1).init.body).toBe(sent(0).init.body)
    expect(sent(1).headers.get('X-Request-Id')).not.toBe(sent(0).headers.get('X-Request-Id'))
  })

  it('X2 錯誤物件與主控台用回應中的編號', async () => {
    const { client } = setup(() => json(409, errorBody('TABLE_OCCUPIED'), { 'X-Request-Id': 'server-id-1' }))
    const error = await failureOf(client.request('POST', '/api/pos/sessions?q=fake-query'))
    expect(error.requestId).toBe('server-id-1')
    expect(consoleCalls).toHaveLength(1)
    expect(consoleCalls[0].join(' ')).toBe('API 請求失敗 [server-id-1] POST /api/pos/sessions TABLE_OCCUPIED')
  })

  it.each([
    ['沒有回應', () => Promise.reject(new TypeError('offline')), 'network'],
    ['回應沒帶編號', () => new Response('bad gateway', { status: 502 }), 'unexpected'],
    ['回應的編號格式不合', () => new Response('x', { status: 502, headers: { 'X-Request-Id': 'bad value' } }), 'unexpected'],
  ])('X2 %s 時用前端送出的編號', async (_name, responder, kind) => {
    const { client, sent } = setup(responder)
    const error = await failureOf(client.request('GET', '/api/pos/tables'))
    const id = sent().headers.get('X-Request-Id')!
    expect(error.requestId).toBe(id)
    expect(consoleCalls[0].join(' ')).toBe(`API 請求失敗 [${id}] GET /api/pos/tables ${kind}`)
  })

  it('X3 沒有 crypto.randomUUID 仍能產生追蹤編號', async () => {
    const real = globalThis.crypto
    vi.stubGlobal('crypto', { getRandomValues: real.getRandomValues.bind(real) })
    const { client, sent } = setup()
    await client.request('GET', '/api/pos/tables')
    await client.request('GET', '/api/pos/tables')
    expect(sent(0).headers.get('X-Request-Id')).toMatch(VALID_ID)
    expect(sent(1).headers.get('X-Request-Id')).not.toBe(sent(0).headers.get('X-Request-Id'))
  })
})
