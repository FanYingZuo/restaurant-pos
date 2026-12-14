import type { RouteRecordRaw } from 'vue-router'
import CheckoutPage from './checkout/CheckoutPage.vue'
import ClockPage from './clock/ClockPage.vue'
import OrderPage from './ordering/OrderPage.vue'
import ReportsPage from './reports/ReportsPage.vue'
import SessionPage from './sessions/SessionPage.vue'

/** 首頁與配對頁以外的 POS 頁面。 */
export const POS_PAGES: RouteRecordRaw[] = [
  { path: '/clock', component: ClockPage },
  { path: '/sessions/:sessionId(\\d+)', component: SessionPage },
  { path: '/sessions/:sessionId(\\d+)/order', component: OrderPage },
  { path: '/sessions/:sessionId(\\d+)/checkout', component: CheckoutPage },
  { path: '/reports', component: ReportsPage },
]
