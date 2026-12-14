/** 顧客掃描 QR 進入的網址：/customer/order/{sessionId}#t={token}（C1）。 */
export interface CustomerEntry {
  sessionId: number | null
  token: string | null
}

export interface BrowserLike {
  location: { pathname: string; search: string; hash: string }
  history: { state: unknown; replaceState(data: unknown, unused: string, url?: string): void }
}

const ORDER_PATH = /^\/customer\/order\/([0-9]{1,15})\/?$/

export function parseEntry(pathname: string, hash: string): CustomerEntry {
  const match = ORDER_PATH.exec(pathname)
  const token = new URLSearchParams(hash.replace(/^#/, '')).get('t')
  return {
    sessionId: match ? Number(match[1]) : null,
    token: token && token.length <= 256 ? token : null,
  }
}

/**
 * 讀出網址片段的 token 後立刻用 replaceState 清掉網址列（§4.5）。
 * token 之後只留在記憶體、以 X-Session-Token 標頭送出；不寫入任何儲存空間或日誌。
 */
export function takeEntry(win: BrowserLike): CustomerEntry {
  const entry = parseEntry(win.location.pathname, win.location.hash)
  if (win.location.hash) {
    win.history.replaceState(win.history.state, '', win.location.pathname + win.location.search)
  }
  return entry
}
