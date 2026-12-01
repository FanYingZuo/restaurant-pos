import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApiClient } from '../api/client'
import { createDeviceStore } from './deviceStore'
import { createPairing, normalizePairingCode } from './pairing'
import { brokenStorage, memoryStorage } from './testStorage'

const CODE = 'TESTCODE'

const json = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers })

const paired = (deviceType: string) =>
  json(200, { deviceId: 7, name: '測試裝置', deviceType, deviceToken: 'test-token-new' })

const errorResponse = (status: number, code: string) =>
  json(status, { code, message: '後端訊息', timestamp: '2026-12-01T00:00:00Z' }, { 'X-Request-Id': 'trace-pair' })

function setup(responder: () => Response | Promise<Response>, storage = memoryStorage()) {
  const fetch = vi.fn(async (_url: string, _init: RequestInit) => responder())
  const pairing = createPairing({ client: createApiClient({ fetch }), storage })
  return { pairing, fetch, storage }
}

let consoleCalls: unknown[][]

beforeEach(() => {
  consoleCalls = []
  for (const method of ['log', 'info', 'warn', 'error', 'debug'] as const) {
    vi.spyOn(console, method).mockImplementation((...args: unknown[]) => void consoleCalls.push(args))
  }
})

afterEach(() => vi.restoreAllMocks())

describe('配對', () => {
  it('P1 去除前後空白並轉大寫後送出', async () => {
    const { pairing, fetch } = setup(() => paired('POS'))
    await pairing.submit('  testcode \n')
    expect(fetch.mock.calls[0][0]).toBe('/api/pairing')
    expect(fetch.mock.calls[0][1].method).toBe('POST')
    expect(fetch.mock.calls[0][1].body).toBe(JSON.stringify({ pairingCode: CODE }))
  })

  it.each(['', 'ABC1234', 'ABCDE12345', 'ABCD 234', 'ABCD-234', '中文配對碼八個字喔'])(
    'P2 格式不合的 "%s" 不送出',
    async (raw) => {
      const { pairing, fetch } = setup(() => paired('POS'))
      expect(normalizePairingCode(raw)).toBeNull()
      await expect(pairing.submit(raw)).resolves.toEqual({
        ok: false,
        message: '請輸入 8 位英數字配對碼',
        requestId: null,
      })
      expect(fetch).not.toHaveBeenCalled()
    },
  )

  it.each([
    ['POS', 'pos', 'kds', '/pos/'],
    ['KDS', 'kds', 'pos', '/kds/'],
  ] as const)('P3 %s 成功後依裝置類型存憑證並回傳目的地', async (type, app, other, destination) => {
    const { pairing, storage } = setup(() => paired(type))
    await expect(pairing.submit(CODE)).resolves.toEqual({ ok: true, destination })
    expect(createDeviceStore(app, storage).load()).toEqual({
      deviceId: 7,
      name: '測試裝置',
      deviceToken: 'test-token-new',
    })
    expect(createDeviceStore(other, storage).load()).toBeNull()
    expect(JSON.stringify(consoleCalls)).not.toContain('test-token-new')
  })

  it.each([
    [403, 'PAIRING_CODE_INVALID', '配對碼錯誤、已過期或已使用'],
    [429, 'PAIRING_LOCKED', '嘗試次數過多，請 10 分鐘後再試'],
    [400, 'VALIDATION_ERROR', '輸入資料格式不正確'],
  ])('P4 %s %s 不存憑證並顯示提示與追蹤編號', async (status, code, message) => {
    const { pairing, storage } = setup(() => errorResponse(status, code))
    await expect(pairing.submit(CODE)).resolves.toEqual({ ok: false, message, requestId: 'trace-pair' })
    expect(storage.keys()).toEqual([])
  })

  it.each([
    ['斷線', () => Promise.reject(new TypeError('offline'))],
    ['回應異常', () => new Response('bad gateway', { status: 502 })],
    ['INTERNAL_ERROR', () => errorResponse(500, 'INTERNAL_ERROR')],
  ])('P5 %s 時提示重試與重新產生配對碼', async (_name, responder) => {
    const { pairing, storage } = setup(responder)
    const result = await pairing.submit(CODE)
    expect(result).toMatchObject({ ok: false })
    if (result && !result.ok) {
      expect(result.message).toMatch(/重試.*配對碼無效.*重新產生/)
      expect(result.requestId).toMatch(/^[A-Za-z0-9_-]{1,64}$/)
    }
    expect(storage.keys()).toEqual([])
  })

  it('P6 瀏覽器無法儲存時送出前就停止', async () => {
    const fetch = vi.fn(async () => paired('POS'))
    const pairing = createPairing({ client: createApiClient({ fetch }), storage: brokenStorage() })
    const result = await pairing.submit(CODE)
    expect(result).toMatchObject({ ok: false, requestId: null })
    if (result && !result.ok) expect(result.message).toMatch(/無法儲存/)
    expect(fetch).not.toHaveBeenCalled()
  })

  it('P6 送出後才寫入失敗時回報需要新的配對碼', async () => {
    let full = false
    const memory = memoryStorage()
    const storage = {
      ...memory,
      setItem: (key: string, value: string) => {
        if (full) throw new Error('quota')
        memory.setItem(key, value)
      },
    }
    const { pairing } = setup(() => {
      full = true
      return paired('POS')
    }, storage)
    const result = await pairing.submit(CODE)
    expect(result).toMatchObject({ ok: false })
    if (result && !result.ok) expect(result.message).toMatch(/無法儲存.*重新產生/)
  })

  it.each([
    ['裝置類型不明', () => paired('PRINTER')],
    ['缺憑證', () => json(200, { deviceId: 7, name: 'x', deviceType: 'POS' })],
    ['空物件', () => json(200, {})],
    ['null', () => json(200, null)],
  ])('P7 回應資料%s時不存憑證', async (_name, responder) => {
    const { pairing, storage } = setup(responder)
    const result = await pairing.submit(CODE)
    expect(result).toMatchObject({ ok: false })
    if (result && !result.ok) expect(result.message).toMatch(/回應異常/)
    expect(storage.keys()).toEqual([])
  })

  it('P8 送出中再次送出只送一次，完成後可再送', async () => {
    let respond!: (response: Response) => void
    const { pairing, fetch } = setup(() => new Promise<Response>((resolve) => (respond = resolve)))
    const first = pairing.submit(CODE)
    await expect(pairing.submit(CODE)).resolves.toBeNull()
    expect(fetch).toHaveBeenCalledTimes(1)
    respond(errorResponse(403, 'PAIRING_CODE_INVALID'))
    await first
    const again = pairing.submit(CODE)
    expect(fetch).toHaveBeenCalledTimes(2)
    respond(paired('POS'))
    await expect(again).resolves.toMatchObject({ ok: true })
  })
})
