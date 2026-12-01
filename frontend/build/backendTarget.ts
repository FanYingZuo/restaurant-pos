const DEFAULT_BACKEND = 'http://127.0.0.1:8080'

/**
 * 開發代理要連的後端（環境變數 POS_DEV_BACKEND）。
 * 只接受本機的 http 來源，避免把憑證轉送到其他主機。
 */
export function backendTarget(value: string | undefined): string {
  const text = value?.trim()
  if (!text) return DEFAULT_BACKEND

  const url = URL.canParse(text) ? new URL(text) : null
  const isLocalOrigin =
    url !== null &&
    url.protocol === 'http:' &&
    (url.hostname === '127.0.0.1' || url.hostname === 'localhost') &&
    (url.href === `${url.origin}/`)
  if (!isLocalOrigin) {
    throw new Error('POS_DEV_BACKEND 只接受本機網址，例如 http://127.0.0.1:18080')
  }
  return url.origin
}
