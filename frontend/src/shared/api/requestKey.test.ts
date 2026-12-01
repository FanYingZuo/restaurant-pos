import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from './errors'
import { createKeyKeeper, createRequestKey } from './requestKey'

const VALID = /^[A-Za-z0-9_-]{1,64}$/

const serverError = (code: string) => new ApiError('server', code, 409, 'trace-test')

/** 執行一次操作，回傳這次用的鍵；failure 有值時讓操作失敗。 */
async function attempt(keeper: ReturnType<typeof createKeyKeeper>, operation: string, failure?: unknown) {
  let used = ''
  const run = keeper.run(operation, async (key) => {
    used = key
    if (failure) throw failure
  })
  if (failure) await expect(run).rejects.toBe(failure)
  else await run
  return used
}

afterEach(() => vi.unstubAllGlobals())

describe('冪等鍵', () => {
  it('K1 格式合法且不重複', () => {
    const keys = Array.from({ length: 200 }, () => createRequestKey())
    for (const key of keys) expect(key).toMatch(VALID)
    expect(new Set(keys).size).toBe(200)
  })

  it.each([
    ['斷線', new ApiError('network', null, null, 'trace-test')],
    ['非預期回應', new ApiError('unexpected', null, 502, 'trace-test')],
    ['INTERNAL_ERROR', serverError('INTERNAL_ERROR')],
    ['CONCURRENT_MODIFICATION', serverError('CONCURRENT_MODIFICATION')],
    ['不認得的錯誤碼', serverError('SOME_NEW_CODE')],
    ['非 API 錯誤', new Error('程式錯誤')],
  ])('K2 結果不明（%s）重送沿用原鍵', async (_name, failure) => {
    const keeper = createKeyKeeper()
    const first = await attempt(keeper, 'pay-1', failure)
    const second = await attempt(keeper, 'pay-1', failure)
    const third = await attempt(keeper, 'pay-1')
    expect(first).toMatch(VALID)
    expect([second, third]).toEqual([first, first])
  })

  it('K3 成功後下一次用新鍵', async () => {
    const keeper = createKeyKeeper()
    expect(await attempt(keeper, 'pay-1')).not.toBe(await attempt(keeper, 'pay-1'))
  })

  it.each(['PAYMENT_FAILED', 'DUPLICATE_REQUEST', 'PAYMENT_IDEMPOTENCY_CONFLICT', 'VALIDATION_ERROR'])(
    'K4 後端明確拒絕（%s）後用新鍵',
    async (code) => {
      const keeper = createKeyKeeper()
      const first = await attempt(keeper, 'pay-1', serverError(code))
      expect(await attempt(keeper, 'pay-1')).not.toBe(first)
    },
  )

  it('K5 不同操作各用各的鍵', async () => {
    const keeper = createKeyKeeper()
    const offline = new ApiError('network', null, null, 'trace-test')
    const a = await attempt(keeper, 'pay-1', offline)
    const b = await attempt(keeper, 'pay-2', offline)
    expect(a).not.toBe(b)
    expect(await attempt(keeper, 'pay-1')).toBe(a)
    expect(await attempt(keeper, 'pay-2')).toBe(b)
  })

  it('K5 較早的請求晚回來時不會清掉後來的鍵', async () => {
    const keeper = createKeyKeeper()
    let finishSlow!: () => void
    let slowKey = ''
    const slow = keeper.run('pay-1', (key) => {
      slowKey = key
      return new Promise<void>((resolve) => (finishSlow = resolve))
    })
    await attempt(keeper, 'pay-1', serverError('PAYMENT_FAILED'))
    const offline = new ApiError('network', null, null, 'trace-test')
    const next = await attempt(keeper, 'pay-1', offline)
    finishSlow()
    await slow
    expect(next).not.toBe(slowKey)
    expect(await attempt(keeper, 'pay-1')).toBe(next)
  })

  it('K6 沒有 crypto.randomUUID 仍能產生', () => {
    const real = globalThis.crypto
    vi.stubGlobal('crypto', { getRandomValues: real.getRandomValues.bind(real) })
    expect(createRequestKey()).toMatch(VALID)
    expect(createRequestKey()).not.toBe(createRequestKey())
  })
})
