/**
 * 最小的 STOMP 1.2 帧編碼與解析（只用到 CONNECT、SUBSCRIBE 與伺服器的 CONNECTED、MESSAGE、ERROR），
 * 直接用瀏覽器原生 WebSocket，不另加套件。
 */
export interface StompFrame {
  command: string
  headers: Record<string, string>
  body: string
}

/** 收到的內容：一個帧，或一段只有換行的心跳。 */
export type StompEvent = StompFrame | 'heartbeat'

/** 標頭值不跳脫：只送 CONNECT（規範不跳脫）與 SUBSCRIBE（值為固定的英數與斜線）。 */
export function encodeFrame(command: string, headers: Record<string, string>, body = ''): string {
  const lines = Object.entries(headers).map(([key, value]) => `${key}:${value}\n`)
  return `${command}\n${lines.join('')}\n${body}\0`
}

const ESCAPES: Record<string, string> = { n: '\n', r: '\r', c: ':', '\\': '\\' }
const unescapeHeader = (text: string) => text.replace(/\\(.)/g, (match, char: string) => ESCAPES[char] ?? match)

function parseFrame(chunk: string): StompFrame | null {
  const separator = /\r?\n\r?\n/.exec(chunk)
  const head = separator ? chunk.slice(0, separator.index) : chunk
  const body = separator ? chunk.slice(separator.index + separator[0].length) : ''
  const [command, ...lines] = head.split(/\r?\n/)
  if (!command) return null
  const headers: Record<string, string> = {}
  for (const line of lines) {
    const colon = line.indexOf(':')
    if (colon <= 0) continue
    const key = unescapeHeader(line.slice(0, colon))
    // 同名標頭以第一個為準；CONNECTED 帧不跳脫
    if (!(key in headers)) headers[key] = command === 'CONNECTED' ? line.slice(colon + 1) : unescapeHeader(line.slice(colon + 1))
  }
  return { command, headers, body }
}

/** 一則 WebSocket 訊息可能含多個帧；帧之間或單獨的換行視為心跳。內容以結尾的 NUL 切分（JSON 內容不含 NUL）。 */
export function parseFrames(data: string): StompEvent[] {
  const events: StompEvent[] = []
  let rest = data
  while (rest.length > 0) {
    const newlines = /^(?:\r?\n)+/.exec(rest)
    if (newlines) {
      events.push('heartbeat')
      rest = rest.slice(newlines[0].length)
      continue
    }
    const end = rest.indexOf('\0')
    const frame = parseFrame(end === -1 ? rest : rest.slice(0, end))
    if (frame) events.push(frame)
    rest = end === -1 ? '' : rest.slice(end + 1)
  }
  return events
}
