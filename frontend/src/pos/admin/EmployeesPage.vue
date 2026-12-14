<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import PinPad from '../../shared/pin/PinPad.vue'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import UnlockGate from '../../shared/unlock/UnlockGate.vue'
import { formatDateTime } from '../reports/reports'
import EmployeeAdminNav from './EmployeeAdminNav.vue'
import {
  createEmployeesFlow,
  createPinConfirmation,
  employeeChanges,
  ROLE_LABELS,
  validName,
  type Employee,
  type EmployeeRole,
} from './employees'

const { unlock } = inject(DEVICE_APP)!
const flow = createEmployeesFlow(unlock)
const state = computed(() => flow.state.value)
const ROLES: EmployeeRole[] = ['STAFF', 'MANAGER']

// 解鎖後（含解鎖失效又重新解鎖）載入列表
watch(
  () => unlock.isUnlocked('EMPLOYEE_MANAGE'),
  (unlocked) => {
    if (unlocked) void flow.load()
  },
  { immediate: true },
)

type Mode =
  | { kind: 'none' }
  | { kind: 'create' }
  | { kind: 'edit'; employee: Employee }
  | { kind: 'pin'; employee: Employee }
  | { kind: 'deactivate'; employee: Employee }

const mode = ref<Mode>({ kind: 'none' })
const name = ref('')
const role = ref<EmployeeRole>('STAFF')
const pinConfirmation = createPinConfirmation()
const confirming = pinConfirmation.confirming
const pinMessage = ref('')
const notice = ref('')

const nameReady = computed(() => validName(name.value) !== null)
const changes = computed(() =>
  mode.value.kind === 'edit' ? employeeChanges(mode.value.employee, { name: name.value, role: role.value }) : null,
)

function open(next: Mode) {
  mode.value = next
  pinConfirmation.reset()
  pinMessage.value = ''
  flow.clear()
  if (next.kind !== 'none') notice.value = ''
  if (next.kind === 'create') {
    name.value = ''
    role.value = 'STAFF'
  } else if (next.kind === 'edit') {
    name.value = next.employee.name
    role.value = next.employee.role
  }
}

function finish(message: string) {
  notice.value = message
  mode.value = { kind: 'none' }
}

/** 新 PIN 輸入兩次相同才送出；PIN 只在這個函式裡，不放進任何畫面狀態。 */
async function onPin(pin: string) {
  const result = pinConfirmation.enter(pin)
  if (result.kind === 'first') {
    pinMessage.value = ''
    return
  }
  if (result.kind === 'mismatch') {
    pinMessage.value = '兩次輸入的 PIN 不同，請重新輸入'
    return
  }
  pinMessage.value = ''
  const current = mode.value
  if (current.kind === 'create') {
    const validated = validName(name.value)
    if (validated === null) return
    if ((await flow.create({ name: validated, role: role.value }, result.pin)) === 'done') {
      finish(`已新增員工 ${validated}`)
    }
  } else if (current.kind === 'pin') {
    if ((await flow.changePin(current.employee.id, result.pin)) === 'done') {
      finish(`已更換 ${current.employee.name} 的 PIN`)
    }
  }
}

async function saveEdit() {
  const current = mode.value
  if (current.kind !== 'edit' || changes.value === null) return
  if ((await flow.update(current.employee.id, changes.value)) === 'done') finish('已更新員工資料')
}

async function confirmDeactivate() {
  const current = mode.value
  if (current.kind !== 'deactivate') return
  if ((await flow.deactivate(current.employee.id)) === 'done') finish(`已停用 ${current.employee.name}`)
}
</script>

<template>
  <UnlockGate need="EMPLOYEE_MANAGE">
    <section>
      <EmployeeAdminNav />
      <h2>員工管理</h2>
      <ErrorNotice v-if="mode.kind === 'none'" :failure="state.failure" />
      <p v-if="notice" role="status" class="done">{{ notice }}</p>
      <button type="button" class="primary" :disabled="state.busy" @click="open({ kind: 'create' })">新增員工</button>

      <div class="scroll">
        <table>
          <thead>
            <tr><th>姓名</th><th>角色</th><th>狀態</th><th>建立時間</th><th></th></tr>
          </thead>
          <tbody>
            <tr v-for="employee in state.employees" :key="employee.id" :class="{ inactive: !employee.active }">
              <td>{{ employee.name }}</td>
              <td>{{ ROLE_LABELS[employee.role] }}</td>
              <td>{{ employee.active ? '在職' : '已停用' }}</td>
              <td>{{ formatDateTime(employee.createdAt) }}</td>
              <td>
                <div v-if="employee.active" class="actions">
                  <button type="button" :disabled="state.busy" @click="open({ kind: 'edit', employee })">
                    改名／角色
                  </button>
                  <button type="button" :disabled="state.busy" @click="open({ kind: 'pin', employee })">換 PIN</button>
                  <button type="button" :disabled="state.busy" @click="open({ kind: 'deactivate', employee })">
                    停用
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="mode.kind !== 'none'" class="backdrop">
        <div class="dialog" role="dialog" aria-modal="true">
          <template v-if="mode.kind === 'create' || mode.kind === 'edit'">
            <h3>{{ mode.kind === 'create' ? '新增員工' : `修改 ${mode.employee.name}` }}</h3>
            <label>姓名 <input v-model="name" maxlength="50" /></label>
            <label>
              角色
              <select v-model="role">
                <option v-for="item in ROLES" :key="item" :value="item">{{ ROLE_LABELS[item] }}</option>
              </select>
            </label>
          </template>

          <template v-if="mode.kind === 'create' || mode.kind === 'pin'">
            <h3 v-if="mode.kind === 'pin'">更換 {{ mode.employee.name }} 的 PIN</h3>
            <template v-if="mode.kind === 'pin' || nameReady">
              <p>{{ confirming ? '請再輸入一次相同的 PIN' : '請輸入新的 PIN（4～6 位數字）' }}</p>
              <p v-if="pinMessage" class="warning">{{ pinMessage }}</p>
              <PinPad :busy="state.busy" :submit-label="confirming ? '確認' : '下一步'" @submit="onPin" />
            </template>
            <p v-else class="hint">請先填寫姓名（1～50 字），再設定 PIN。</p>
          </template>

          <template v-if="mode.kind === 'deactivate'">
            <h3>停用 {{ mode.employee.name }}？</h3>
            <p>停用後這位員工無法再用 PIN 打卡或操作，過去的紀錄會保留。</p>
          </template>

          <ErrorNotice :failure="state.failure" />
          <div class="row">
            <button
              v-if="mode.kind === 'edit'"
              type="button"
              class="primary"
              :disabled="changes === null || state.busy"
              @click="saveEdit"
            >
              儲存
            </button>
            <button
              v-if="mode.kind === 'deactivate'"
              type="button"
              class="primary danger"
              :disabled="state.busy"
              @click="confirmDeactivate"
            >
              確定停用
            </button>
            <button type="button" :disabled="state.busy" @click="open({ kind: 'none' })">取消</button>
          </div>
        </div>
      </div>
    </section>
  </UnlockGate>
</template>

<style scoped>
.scroll {
  overflow-x: auto;
  margin-top: 0.75rem;
}
table {
  border-collapse: collapse;
  white-space: nowrap;
}
th,
td {
  padding: 0.4rem 0.75rem 0.4rem 0;
  border-bottom: 1px solid #ddd;
  text-align: left;
}
.inactive {
  color: #888;
}
.actions {
  display: flex;
  gap: 0.5rem;
}
.primary {
  min-width: 8rem;
}
.danger {
  border-color: #b00020;
  color: #b00020;
}
.done {
  font-weight: bold;
}
.hint {
  color: #555;
}
.warning {
  color: #b00020;
  font-weight: bold;
}
label {
  display: block;
  margin: 0.5rem 0;
}
input,
select {
  font-size: 1.1rem;
  padding: 0.3rem;
}
.row {
  display: flex;
  gap: 0.75rem;
  margin-top: 0.75rem;
}
.backdrop {
  position: fixed;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgb(0 0 0 / 0.4);
}
.dialog {
  max-height: 90vh;
  overflow-y: auto;
  padding: 1.25rem;
  background: #fff;
}
</style>
