import { fileURLToPath } from 'node:url'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'
import { backendTarget } from './build/backendTarget.ts'
import { entryRewritePlugin } from './build/entryRewrite.ts'

const BACKEND = backendTarget(process.env.POS_DEV_BACKEND)

// 讓瀏覽器看到的前端與 API 同來源。
const proxy = {
  '^/api(/|$)': { target: BACKEND },
  '^/ws$': { target: BACKEND, ws: true },
}

const entry = (path: string) => fileURLToPath(new URL(path, import.meta.url))

export default defineConfig({
  appType: 'mpa',
  plugins: [vue(), entryRewritePlugin()],
  // 預設只開放本機；要讓平板或手機連線時以「npm run dev -- --host」開啟。
  server: { proxy },
  preview: { proxy },
  build: {
    rolldownOptions: {
      input: {
        pos: entry('./pos/index.html'),
        kds: entry('./kds/index.html'),
        customer: entry('./customer/index.html'),
      },
    },
  },
})
