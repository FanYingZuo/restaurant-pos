import { parseMessage, type KdsMessage, type Station } from './board'
import { encodeFrame, parseFrames, type StompFrame } from './stomp'

export type RealtimeStatus = 'connecting' | 'connected' | 'disconnected'

/** WebSocket 用到的部分（測試以假物件代替）。 */
export interface SocketLike {
  onopen: (() => void) | null
  onmessage: ((event: { data: unknown }) => void) | null
  onclose: (() => void) | null
  send(data: string): void
  close(): void
}

export interface RealtimeOptions {
  url: string
  /** STOMP CONNECT 的 host 標頭。 */
  host: string
  station: Station
  /** 每次連線時讀取裝置憑證；放在 CONNECT 帧，不放網址。 */
  token: () => string | null
  onMessage: (message: KdsMessage) => void
  /** 連上並訂閱後、以及每 60 秒定時對帳：整份重新載入。 */
  onReload: () => void
  /** 沒有憑證或被伺服器拒絕：由呼叫端以 REST 確認憑證是否失效（失效時用戶端會轉回配對頁）。 */
  onRejected: () => void
  onStatus: (status: RealtimeStatus) => void
  createSocket?: (url: string) => SocketLike
}

/** 可靠性契約（S6、K2）：60 秒沒收到任何訊息視為斷線；每 60 秒對帳。伺服器每 25 秒送心跳。 */
const SILENCE_MS = 60_000
const RECONCILE_MS = 60_000
const WATCH_MS = 5_000
const BACKOFF_MS = [1_000, 2_000, 4_000, 8_000, 15_000, 30_000]

/** 與頁面同來源的 /ws；https 用 wss。 */
export function socketUrl(location: { protocol: string; host: string }): string {
  return `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`
}

function browserSocket(url: string): SocketLike {
  const socket = new WebSocket(url)
  socket.binaryType = 'arraybuffer'
  const adapter: SocketLike = {
    onopen: null,
    onmessage: null,
    onclose: null,
    send: (data) => socket.send(data),
    close: () => socket.close(),
  }
  socket.onopen = () => adapter.onopen?.()
  socket.onmessage = (event) => adapter.onmessage?.({ data: event.data })
  socket.onclose = () => adapter.onclose?.()
  return adapter
}

const textOf = (data: unknown) =>
  typeof data === 'string' ? data : data instanceof ArrayBuffer ? new TextDecoder().decode(data) : ''

function jsonOf(text: string): unknown {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

/** KDS 即時更新（K2）：STOMP over 原生 WebSocket、斷線重連、靜默偵測、定時對帳。 */
export function createKdsRealtime(options: RealtimeOptions) {
  const createSocket = options.createSocket ?? browserSocket
  let socket: SocketLike | null = null
  let stopped = true
  let attempts = 0
  let lastSeen = 0
  let retry: ReturnType<typeof setTimeout> | null = null
  let watch: ReturnType<typeof setInterval> | null = null
  let reconcile: ReturnType<typeof setInterval> | null = null

  function scheduleReconnect() {
    if (stopped || retry !== null) return
    const delay = BACKOFF_MS[Math.min(attempts, BACKOFF_MS.length - 1)]
    attempts += 1
    retry = setTimeout(() => {
      retry = null
      connect()
    }, delay)
  }

  /** 放棄這條連線：不等瀏覽器的關閉流程，立刻改為斷線並排程重連。 */
  function abandon(current: SocketLike) {
    current.onopen = null
    current.onmessage = null
    current.onclose = null
    try {
      current.close()
    } catch {
      // 已經關閉
    }
    if (socket === current) {
      socket = null
      options.onStatus('disconnected')
      scheduleReconnect()
    }
  }

  function handle(current: SocketLike, frame: StompFrame) {
    switch (frame.command) {
      case 'CONNECTED':
        attempts = 0
        current.send(encodeFrame('SUBSCRIBE', { id: `kds-${options.station}`, destination: `/topic/kds/${options.station}` }))
        options.onStatus('connected')
        options.onReload()
        break
      case 'MESSAGE': {
        const message = parseMessage(jsonOf(frame.body))
        if (message) options.onMessage(message)
        break
      }
      case 'ERROR':
        abandon(current)
        options.onRejected()
        break
    }
  }

  function connect() {
    if (stopped) return
    const token = options.token()
    if (!token) {
      options.onStatus('disconnected')
      options.onRejected()
      scheduleReconnect()
      return
    }
    options.onStatus('connecting')
    lastSeen = Date.now()
    const current = createSocket(options.url)
    socket = current
    current.onopen = () =>
      current.send(
        encodeFrame('CONNECT', { 'accept-version': '1.2', host: options.host, 'heart-beat': '0,25000', 'X-Device-Token': token }),
      )
    current.onmessage = (event) => {
      if (socket !== current) return
      lastSeen = Date.now()
      for (const item of parseFrames(textOf(event.data))) {
        if (item !== 'heartbeat') handle(current, item)
        if (socket !== current) break
      }
    }
    current.onclose = () => {
      if (socket === current) abandon(current)
    }
  }

  return {
    start(): void {
      if (!stopped) return
      stopped = false
      watch = setInterval(() => {
        if (socket && Date.now() - lastSeen >= SILENCE_MS) abandon(socket)
      }, WATCH_MS)
      reconcile = setInterval(() => options.onReload(), RECONCILE_MS)
      connect()
    },

    stop(): void {
      stopped = true
      for (const timer of [watch, reconcile]) if (timer !== null) clearInterval(timer)
      if (retry !== null) clearTimeout(retry)
      watch = reconcile = retry = null
      const current = socket
      socket = null
      if (current) abandon(current)
    },
  }
}
