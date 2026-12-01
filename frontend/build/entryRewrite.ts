import type { Connect, Plugin } from 'vite'

const ENTRIES = ['pos', 'kds', 'customer']

/**
 * 前端子路徑要回哪一個入口頁；回傳 null 表示不改寫（API、WebSocket、靜態檔案、其他路徑）。
 * 判斷只看路徑，查詢字串原樣保留。
 */
export function rewriteToEntry(url: string): string | null {
  const queryAt = url.indexOf('?')
  const path = queryAt < 0 ? url : url.slice(0, queryAt)
  const query = queryAt < 0 ? '' : url.slice(queryAt)

  const segments = path.split('/')
  const entry = ENTRIES.find((name) => name === segments[1])
  if (!entry || segments[segments.length - 1].includes('.')) {
    return null
  }
  return `/${entry}/index.html${query}`
}

const middleware: Connect.NextHandleFunction = (req, _res, next) => {
  const target = req.url ? rewriteToEntry(req.url) : null
  if (target) {
    req.url = target
  }
  next()
}

/** 開發與預覽伺服器：直接開啟或重新整理子路徑時回對應的入口頁。 */
export function entryRewritePlugin(): Plugin {
  return {
    name: 'entry-rewrite',
    configureServer(server) {
      server.middlewares.use(middleware)
    },
    configurePreviewServer(server) {
      server.middlewares.use(middleware)
    },
  }
}
