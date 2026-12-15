import { createMemoryHistory } from 'vue-router'
import { describe, expect, it } from 'vitest'
import { createDeviceApp } from '../shared/device/deviceApp'
import { POS_PAGES } from './routes'
import AdminPage from './admin/AdminPage.vue'
import AuditPage from './admin/AuditPage.vue'
import DevicesPage from './admin/DevicesPage.vue'
import EmployeesPage from './admin/EmployeesPage.vue'
import MenuAdminPage from './admin/MenuAdminPage.vue'
import ShiftsPage from './admin/ShiftsPage.vue'
import TableLayoutPage from './admin/TableLayoutPage.vue'
import BillsPage from './bills/BillsPage.vue'
import CheckoutPage from './checkout/CheckoutPage.vue'
import ClockPage from './clock/ClockPage.vue'
import OrderPage from './ordering/OrderPage.vue'
import PrintProblemsPage from './print/PrintProblemsPage.vue'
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
    ['/bills', BillsPage],
    ['/reports', ReportsPage],
    ['/admin', AdminPage],
    ['/admin/employees', EmployeesPage],
    ['/admin/shifts', ShiftsPage],
    ['/admin/audit', AuditPage],
    ['/admin/tables', TableLayoutPage],
    ['/admin/menu', MenuAdminPage],
    ['/admin/devices', DevicesPage],
    ['/print-problems', PrintProblemsPage],
  ])('%s 開得到對應畫面', (path, page) => {
    expect(router.resolve(path).matched[0]?.components?.default).toBe(page)
  })

  it.each(['/sessions/abc', '/sessions/d', '/sessions/1x/order'])('%s 不是有效的用餐紀錄路徑', (path) => {
    expect(router.resolve(path).matched[0]?.path).toBe('/:rest(.*)')
  })

  it.each([
    ['/admin', undefined],
    ['/admin/employees', 'EMPLOYEE_MANAGE'],
    ['/admin/shifts', 'EMPLOYEE_MANAGE'],
    ['/admin/audit', 'EMPLOYEE_MANAGE'],
    ['/admin/tables', 'TABLE_LAYOUT'],
    ['/admin/menu', undefined],
    ['/admin/devices', 'DEVICE_MANAGE'],
    ['/print-problems', undefined],
    ['/bills', undefined],
  ])('%s 需要的管理者解鎖功能：%s', (path, unlock) => {
    expect(router.resolve(path).meta.unlock).toBe(unlock)
  })

  it('取得路徑裡的用餐紀錄編號', () => {
    expect(router.resolve('/sessions/25/order').params.sessionId).toBe('25')
  })
})
