import { createMemoryHistory } from 'vue-router'
import { describe, expect, it } from 'vitest'
import { createDeviceApp } from '../shared/device/deviceApp'
import { POS_PAGES } from './routes'
import CheckoutPage from './checkout/CheckoutPage.vue'
import ClockPage from './clock/ClockPage.vue'
import OrderPage from './ordering/OrderPage.vue'
import ReportsPage from './reports/ReportsPage.vue'
import SessionPage from './sessions/SessionPage.vue'

const Empty = { render: () => null }
const { router } = createDeviceApp('pos', {
  storage: { getItem: () => null, setItem: () => {}, removeItem: () => {} },
  history: createMemoryHistory(),
  homePage: Empty,
  pairPage: Empty,
  pages: POS_PAGES,
})

describe('POS 頁面路徑', () => {
  it.each([
    ['/clock', ClockPage],
    ['/sessions/1', SessionPage],
    ['/sessions/25/order', OrderPage],
    ['/sessions/308/checkout', CheckoutPage],
    ['/reports', ReportsPage],
  ])('%s 開得到對應畫面', (path, page) => {
    expect(router.resolve(path).matched[0]?.components?.default).toBe(page)
  })

  it.each(['/sessions/abc', '/sessions/d', '/sessions/1x/order'])('%s 不是有效的用餐紀錄路徑', (path) => {
    expect(router.resolve(path).matched[0]?.path).toBe('/:rest(.*)')
  })

  it('取得路徑裡的用餐紀錄編號', () => {
    expect(router.resolve('/sessions/25/order').params.sessionId).toBe('25')
  })
})
