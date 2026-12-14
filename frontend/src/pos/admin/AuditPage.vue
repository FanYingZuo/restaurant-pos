<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import UnlockGate from '../../shared/unlock/UnlockGate.vue'
import { formatDateTime } from '../reports/reports'
import { createAuditFlow, type AuditLogEntry } from './audit'
import EmployeeAdminNav from './EmployeeAdminNav.vue'
import { createEmployeesFlow } from './employees'

const { unlock } = inject(DEVICE_APP)!
const flow = createAuditFlow(unlock)
const employeesFlow = createEmployeesFlow(unlock)
const state = computed(() => flow.state.value)
const page = computed(() => state.value.page)
const names = computed(() => new Map(employeesFlow.state.value.employees.map((e) => [e.id, e.name])))

const from = ref('')
const to = ref('')
const action = ref('')

function search() {
  void flow.loadLatest({ from: from.value, to: to.value, action: action.value })
}

// 解鎖後（含解鎖失效又重新解鎖）載入；員工名稱用來顯示操作者
watch(
  () => unlock.isUnlocked('EMPLOYEE_MANAGE'),
  (unlocked) => {
    if (!unlocked) return
    void employeesFlow.load()
    search()
  },
  { immediate: true },
)

const target = (entry: AuditLogEntry) => [entry.targetType, entry.targetId].filter(Boolean).join(' #')
const employee = (entry: AuditLogEntry) =>
  entry.employeeId === null ? '' : (names.value.get(entry.employeeId) ?? `#${entry.employeeId}`)
const lastPage = computed(() => Math.max((page.value?.totalPages ?? 1) - 1, 0))
</script>

<template>
  <UnlockGate need="EMPLOYEE_MANAGE">
    <section>
      <EmployeeAdminNav />
      <h2>稽核紀錄</h2>
      <div class="row">
        <label>起 <input v-model="from" type="date" /></label>
        <label>訖 <input v-model="to" type="date" /></label>
        <label>動作代碼 <input v-model="action" maxlength="64" placeholder="例如 SHIFT_CORRECTED" /></label>
        <button type="button" :disabled="state.busy" @click="search">查詢</button>
      </div>
      <p class="hint">日期以營業日計，可只填一邊或都不填；結果依時間排列，先顯示最新的一頁。</p>
      <ErrorNotice :failure="state.failure" />

      <template v-if="page">
        <p v-if="page.totalElements === 0">沒有符合的紀錄。</p>
        <template v-else>
          <div class="scroll">
            <table>
              <thead>
                <tr>
                  <th>時間</th><th>營業日</th><th>動作</th><th>對象</th><th>前值</th><th>後值</th>
                  <th>操作者</th><th>裝置</th><th>理由</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="entry in page.content" :key="entry.id">
                  <td class="nowrap">{{ formatDateTime(entry.occurredAt) }}</td>
                  <td class="nowrap">{{ entry.businessDate }}</td>
                  <td class="nowrap">{{ entry.action }}</td>
                  <td class="nowrap">{{ target(entry) }}</td>
                  <td class="value">{{ entry.beforeValue ?? '' }}</td>
                  <td class="value">{{ entry.afterValue ?? '' }}</td>
                  <td class="nowrap">{{ employee(entry) }}</td>
                  <td class="nowrap">{{ entry.deviceId === null ? '' : `#${entry.deviceId}` }}</td>
                  <td class="value">{{ entry.reason ?? '' }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <div class="row pager">
            <button type="button" :disabled="state.busy || page.page === 0" @click="flow.goTo(0)">第一頁</button>
            <button type="button" :disabled="state.busy || page.page === 0" @click="flow.goTo(page.page - 1)">
              上一頁
            </button>
            <span>第 {{ page.page + 1 }}／{{ page.totalPages }} 頁，共 {{ page.totalElements }} 筆</span>
            <button type="button" :disabled="state.busy || page.page >= lastPage" @click="flow.goTo(page.page + 1)">
              下一頁
            </button>
            <button type="button" :disabled="state.busy || page.page >= lastPage" @click="flow.goTo(lastPage)">
              最後一頁
            </button>
          </div>
        </template>
      </template>
    </section>
  </UnlockGate>
</template>

<style scoped>
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
}
.pager {
  margin: 0.75rem 0;
}
input {
  font-size: 1.1rem;
  padding: 0.3rem;
}
.hint {
  color: #555;
}
.scroll {
  overflow-x: auto;
}
table {
  border-collapse: collapse;
}
th,
td {
  padding: 0.4rem 0.75rem 0.4rem 0;
  border-bottom: 1px solid #ddd;
  text-align: left;
  vertical-align: top;
}
.nowrap {
  white-space: nowrap;
}
.value {
  min-width: 8rem;
  max-width: 18rem;
  word-break: break-all;
}
</style>
