import type { RouteRecordRaw } from 'vue-router'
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

/** 首頁與配對頁以外的 POS 頁面。 */
export const POS_PAGES: RouteRecordRaw[] = [
  { path: '/clock', component: ClockPage },
  { path: '/sessions/:sessionId(\\d+)', component: SessionPage },
  { path: '/sessions/:sessionId(\\d+)/order', component: OrderPage },
  { path: '/sessions/:sessionId(\\d+)/checkout', component: CheckoutPage },
  { path: '/bills', component: BillsPage },
  { path: '/reports', component: ReportsPage },
  { path: '/admin', component: AdminPage },
  { path: '/admin/employees', component: EmployeesPage, meta: { unlock: 'EMPLOYEE_MANAGE' } },
  { path: '/admin/shifts', component: ShiftsPage, meta: { unlock: 'EMPLOYEE_MANAGE' } },
  { path: '/admin/audit', component: AuditPage, meta: { unlock: 'EMPLOYEE_MANAGE' } },
  { path: '/admin/tables', component: TableLayoutPage, meta: { unlock: 'TABLE_LAYOUT' } },
  { path: '/admin/menu', component: MenuAdminPage },
  { path: '/admin/devices', component: DevicesPage, meta: { unlock: 'DEVICE_MANAGE' } },
  { path: '/print-problems', component: PrintProblemsPage },
]
