import { ApiError } from './errors'
import { createRequestKey } from './requestKey'

export type UnlockFunction = 'EMPLOYEE_MANAGE' | 'TABLE_LAYOUT' | 'DEVICE_MANAGE'

type TokenSource = () => string | null

export interface ApiClientOptions {
  deviceToken?: TokenSource
  sessionToken?: TokenSource
  unlockToken?: (fn: UnlockFunction) => string | null
  /** 任何請求回 DEVICE_TOKEN_INVALID 時呼叫。 */
  onDeviceTokenInvalid?: () => void
  fetch?: (url: string, init: RequestInit) => Promise<Response>
}

export interface RequestOptions {
  /** FormData 原樣送出，其他值轉成 JSON。 */
  body?: unknown
  /** 需要管理者解鎖的操作指定功能。 */
  unlock?: UnlockFunction
  /** 分頁關閉時仍要送出的請求。 */
  keepalive?: boolean
}

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

const REQUEST_ID_HEADER = 'X-Request-Id'
const VALID_REQUEST_ID = /^[A-Za-z0-9_-]{1,64}$/
const BASE = 'http://same-origin.invalid'

/**
 * 只接受本系統的相對路徑，回傳不含查詢字串的路徑。
 * 解析後路徑會改變的寫法（..、反斜線、完整網址）一律拒絕，避免憑證送到別處。
 */
function checkedPathname(path: string): string {
  const queryAt = path.indexOf('?')
  const pathname = queryAt < 0 ? path : path.slice(0, queryAt)
  const parsed = new URL(path, BASE)
  if (!pathname.startsWith('/api/') || parsed.origin !== BASE || parsed.pathname !== pathname) {
    throw new Error('API 路徑必須是 /api/ 開頭的相對路徑')
  }
  return pathname
}

const under = (pathname: string, prefix: string) => pathname.startsWith(`${prefix}/`)

export function createApiClient(options: ApiClientOptions = {}) {
  const send = options.fetch ?? ((url: string, init: RequestInit) => fetch(url, init))

  function headersFor(pathname: string, unlock: UnlockFunction | undefined): Record<string, string> {
    const headers: Record<string, string> = {}
    const add = (name: string, value: string | null | undefined) => {
      if (value) headers[name] = value
    }
    if (['/api/pos', '/api/staff', '/api/kds'].some((prefix) => under(pathname, prefix))) {
      add('X-Device-Token', options.deviceToken?.())
      if (unlock) add('X-Unlock-Token', options.unlockToken?.(unlock))
    } else if (under(pathname, '/api/customer/sessions')) {
      add('X-Session-Token', options.sessionToken?.())
    }
    return headers
  }

  /** 送出一次（不自動重送），成功時以 read 取出內容。 */
  async function perform<T>(
    method: HttpMethod,
    path: string,
    { body, unlock, keepalive }: RequestOptions,
    read: (response: Response) => Promise<T>,
  ): Promise<T> {
    const pathname = checkedPathname(path)
    const headers = headersFor(pathname, unlock)
    const sentId = createRequestKey()
    headers[REQUEST_ID_HEADER] = sentId

    let payload: BodyInit | undefined
    if (body instanceof FormData) {
      payload = body
    } else if (body !== undefined) {
      headers['Content-Type'] = 'application/json'
      payload = JSON.stringify(body)
    }

    let requestId = sentId
    const fail = (error: ApiError): never => {
      // 只記識別資訊：不記查詢字串、標頭與內容
      console.error(`API 請求失敗 [${error.requestId}] ${method} ${pathname} ${error.code ?? error.kind}`)
      throw error
    }

    let response: Response
    try {
      response = await send(path, { method, headers, body: payload, redirect: 'error', keepalive })
    } catch {
      return fail(new ApiError('network', null, null, requestId))
    }

    const returnedId = response.headers.get(REQUEST_ID_HEADER)
    if (returnedId && VALID_REQUEST_ID.test(returnedId)) requestId = returnedId

    if (response.ok) {
      try {
        return await read(response)
      } catch {
        return fail(new ApiError('unexpected', null, response.status, requestId))
      }
    }

    const code = await errorCodeOf(response)
    if (code === null) {
      return fail(new ApiError('unexpected', null, response.status, requestId))
    }
    if (code === 'DEVICE_TOKEN_INVALID') options.onDeviceTokenInvalid?.()
    return fail(new ApiError('server', code, response.status, requestId))
  }

  return {
    /** 204 回傳 undefined。 */
    request<T = void>(method: HttpMethod, path: string, requestOptions: RequestOptions = {}): Promise<T> {
      return perform(method, path, requestOptions, async (response) =>
        response.status === 204 ? (undefined as T) : ((await response.json()) as T),
      )
    },

    /** 取得需要帶標頭的圖片（例如 QR）；img 標籤無法自行帶標頭。 */
    requestBlob(path: string, requestOptions: RequestOptions = {}): Promise<Blob> {
      return perform('GET', path, requestOptions, async (response) => {
        if (response.headers.get('Content-Type')?.startsWith('text/html')) {
          throw new Error('非預期的回應類型')
        }
        return response.blob()
      })
    },
  }
}

export type ApiClient = ReturnType<typeof createApiClient>

/** 標準錯誤回應（code、message、timestamp）回傳錯誤碼，其他格式回 null。 */
async function errorCodeOf(response: Response): Promise<string | null> {
  try {
    const body: unknown = await response.json()
    if (typeof body !== 'object' || body === null) return null
    const { code, message, timestamp } = body as Record<string, unknown>
    return typeof code === 'string' && typeof message === 'string' && typeof timestamp === 'string' ? code : null
  } catch {
    return null
  }
}
