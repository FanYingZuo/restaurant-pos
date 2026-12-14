import { afterEach, beforeEach, describe, expect, it, vi, type Mock } from 'vitest'
import type { KdsMessage } from './board'
import { createKdsRealtime, socketUrl, type RealtimeStatus, type SocketLike } from './realtime'
import { parseFrames, type StompFrame } from './stomp'

class FakeSocket implements SocketLike {
  sent: string[] = []
  closed = false
  onopen: (() => void) | null = null
  onmessage: ((event: { data: unknown }) => void) | null = null
  onclose: (() => void) | null = null
  constructor(readonly url: string) {}
  send(data: string) {
    this.sent.push(data)
  }
  close() {
    if (this.closed) return
    this.closed = true
    this.onclose?.()
  }
  // 測試用：模擬伺服器
  open() {
    this.onopen?.()
  }
  receive(data: string) {
    this.onmessage?.({ data })
  }
  dropped() {
    this.closed = true
    this.onclose?.()
  }
  frames(): StompFrame[] {
    return this.sent.flatMap((data) => parseFrames(data)).filter((frame): frame is StompFrame => frame !== 'heartbeat')
  }
}

const CONNECTED = 'CONNECTED\nversion:1.2\nheart-beat:25000,0\n\n\0'

describe('WebSocket 網址', () => {
  it('與頁面同來源，https 用 wss', () => {
    expect(socketUrl({ protocol: 'http:', host: 'pos.local:8080' })).toBe('ws://pos.local:8080/ws')
    expect(socketUrl({ protocol: 'https:', host: 'pos.example' })).toBe('wss://pos.example/ws')
  })
})

describe('KDS 即時連線', () => {
  let sockets: FakeSocket[]
  let statuses: RealtimeStatus[]
  let handlers: { message: Mock<(message: KdsMessage) => void>; reload: Mock<() => void>; rejected: Mock<() => void> }

  const start = (token: string | null = 'test-token-xxxx') => {
    const realtime = createKdsRealtime({
      url: 'ws://pos.test/ws',
      host: 'pos.test',
      station: 'K2',
      token: () => token,
      onMessage: handlers.message,
      onReload: handlers.reload,
      onRejected: handlers.rejected,
      onStatus: (status) => statuses.push(status),
      createSocket: (url) => {
        const socket = new FakeSocket(url)
        sockets.push(socket)
        return socket
      },
    })
    realtime.start()
    return realtime
  }

  const connect = (socket: FakeSocket) => {
    socket.open()
    socket.receive(CONNECTED)
  }

  beforeEach(() => {
    vi.useFakeTimers()
    sockets = []
    statuses = []
    handlers = { message: vi.fn<(message: KdsMessage) => void>(), reload: vi.fn<() => void>(), rejected: vi.fn<() => void>() }
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('CONNECT 帧帶裝置憑證與心跳設定；憑證不放網址', () => {
    start()
    expect(sockets[0].url).toBe('ws://pos.test/ws')
    sockets[0].open()
    expect(sockets[0].frames()).toEqual([
      {
        command: 'CONNECT',
        headers: {
          'accept-version': '1.2',
          host: 'pos.test',
          'heart-beat': '0,25000',
          'X-Device-Token': 'test-token-xxxx',
        },
        body: '',
      },
    ])
  })

  it('連上後訂閱自己的站別並整份重新載入', () => {
    start()
    connect(sockets[0])
    expect(sockets[0].frames()[1]).toEqual({
      command: 'SUBSCRIBE',
      headers: { id: 'kds-K2', destination: '/topic/kds/K2' },
      body: '',
    })
    expect(statuses).toEqual(['connecting', 'connected'])
    expect(handlers.reload).toHaveBeenCalledTimes(1)
  })

  it('收到的訊息解析後交給清單；格式不對的忽略', () => {
    start()
    connect(sockets[0])
    sockets[0].receive('MESSAGE\ndestination:/topic/kds/K2\n\n{"type":"ITEM_REMOVE","orderItemId":5}\0')
    sockets[0].receive('MESSAGE\ndestination:/topic/kds/K2\n\n{"type":"ITEM_REMOVE"}\0')
    sockets[0].receive('MESSAGE\ndestination:/topic/kds/K2\n\nnot-json\0')
    expect(handlers.message.mock.calls).toEqual([[{ type: 'ITEM_REMOVE', orderItemId: 5 }]])
  })

  it('斷線後依 1、2、4 秒重連；連上後重設等待時間並重新載入', () => {
    start()
    connect(sockets[0])
    sockets[0].dropped()
    expect(statuses.at(-1)).toBe('disconnected')
    vi.advanceTimersByTime(999)
    expect(sockets).toHaveLength(1)
    vi.advanceTimersByTime(1)
    expect(sockets).toHaveLength(2)
    sockets[1].dropped()
    vi.advanceTimersByTime(2000)
    expect(sockets).toHaveLength(3)
    sockets[2].dropped()
    vi.advanceTimersByTime(3999)
    expect(sockets).toHaveLength(3)
    vi.advanceTimersByTime(1)
    connect(sockets[3])
    expect(handlers.reload).toHaveBeenCalledTimes(2)
    sockets[3].dropped()
    vi.advanceTimersByTime(1000)
    expect(sockets).toHaveLength(5)
  })

  it('60 秒沒收到任何東西（含心跳）視為斷線並重連', () => {
    start()
    connect(sockets[0])
    vi.advanceTimersByTime(50_000)
    sockets[0].receive('\n')
    vi.advanceTimersByTime(59_000)
    expect(sockets[0].closed).toBe(false)
    vi.advanceTimersByTime(6_000)
    expect(sockets[0].closed).toBe(true)
    vi.advanceTimersByTime(1000)
    expect(sockets).toHaveLength(2)
  })

  it('不論連線狀態，每 60 秒整份重新載入對帳', () => {
    start()
    expect(handlers.reload).toHaveBeenCalledTimes(0)
    vi.advanceTimersByTime(60_000)
    expect(handlers.reload).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(60_000)
    expect(handlers.reload).toHaveBeenCalledTimes(2)
  })

  it('被伺服器拒絕（ERROR 帧）時通知確認憑證，並照常重連', () => {
    start()
    sockets[0].open()
    sockets[0].receive('ERROR\nmessage:x\n\n\0')
    expect(handlers.rejected).toHaveBeenCalledTimes(1)
    expect(sockets[0].closed).toBe(true)
    vi.advanceTimersByTime(1000)
    expect(sockets).toHaveLength(2)
  })

  it('沒有憑證時不連線', () => {
    start(null)
    expect(sockets).toHaveLength(0)
    expect(handlers.rejected).toHaveBeenCalledTimes(1)
  })

  it('停止後關閉連線、不再重連也不再對帳', () => {
    const realtime = start()
    connect(sockets[0])
    realtime.stop()
    expect(sockets[0].closed).toBe(true)
    vi.advanceTimersByTime(180_000)
    expect(sockets).toHaveLength(1)
    expect(handlers.reload).toHaveBeenCalledTimes(1)
  })
})
