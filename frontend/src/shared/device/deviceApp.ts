import type { Component, InjectionKey } from 'vue'
import { createRouter, type RouteRecordRaw, type RouterHistory } from 'vue-router'
import { createApiClient, type ApiClient, type ApiClientOptions, type UnlockFunction } from '../api/client'
import { ApiError } from '../api/errors'
import { createUnlockSession } from '../unlock/unlockSession'
import { createDeviceStore, type DeviceAppName, type KeyValueStorage } from './deviceStore'

export type { DeviceAppName }

declare module 'vue-router' {
  interface RouteMeta {
    /** 管控頁面需要的解鎖功能。 */
    unlock?: UnlockFunction
  }
}

const APP_SETTINGS = {
  pos: { title: 'POS 平板', checkPath: '/api/pos/payment-methods' },
  kds: { title: '廚房 KDS', checkPath: '/api/kds/stations/K1/items' },
}

export interface DeviceAppOptions {
  storage: KeyValueStorage
  history: RouterHistory
  homePage: Component
  pairPage: Component
  /** 首頁與配對頁以外的頁面。 */
  pages?: RouteRecordRaw[]
  fetch?: ApiClientOptions['fetch']
}

/** POS 與廚房共用的骨架：憑證儲存、API 用戶端、首頁與配對頁路由。 */
export function createDeviceApp(app: DeviceAppName, options: DeviceAppOptions) {
  const { storage } = options
  const store = createDeviceStore(app, storage)
  const unlock = createUnlockSession(() => client)

  const router = createRouter({
    history: options.history,
    routes: [
      { path: '/', component: options.homePage },
      { path: '/pair', component: options.pairPage },
      ...(options.pages ?? []),
      { path: '/:rest(.*)', redirect: '/' },
    ],
  })
  router.beforeEach((to) => {
    const paired = store.load() !== null
    if (!paired && to.path !== '/pair') return '/pair'
    if (paired && to.path === '/pair') return '/'
    return true
  })

  // 離開管控頁面（或換到另一個解鎖功能的頁面）即釋放
  router.afterEach((to, from) => {
    if (to.meta.unlock === undefined || to.meta.unlock !== from.meta.unlock) {
      unlock.release()
    }
  })

  const client: ApiClient = createApiClient({
    fetch: options.fetch,
    deviceToken: () => store.load()?.deviceToken ?? null,
    unlockToken: (fn) => unlock.tokenFor(fn),
    onDeviceTokenInvalid: () => {
      store.clear()
      void router.replace('/pair')
    },
  })

  return { ...APP_SETTINGS[app], store, storage, client, router, unlock }
}

export type DeviceApp = ReturnType<typeof createDeviceApp>

export const DEVICE_APP: InjectionKey<DeviceApp> = Symbol('deviceApp')

export type ConnectionResult = { ok: true } | { ok: false; message: string; requestId: string | null }

/** 讀一次資料確認後端連得上、憑證有效；讀到的內容不使用。 */
export async function checkConnection(device: DeviceApp): Promise<ConnectionResult> {
  try {
    await device.client.request('GET', device.checkPath)
    return { ok: true }
  } catch (error) {
    return error instanceof ApiError
      ? { ok: false, message: error.message, requestId: error.requestId }
      : { ok: false, message: '無法檢查連線', requestId: null }
  }
}
