<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import UnlockGate from '../../shared/unlock/UnlockGate.vue'
import { formatMinutes, formatTime, SHIFT_LABELS } from '../clock/clock'
import type { ShiftRecord } from '../reports/reports'
import { isoToTaipeiInput, taipeiInputToIso } from './admin'
import EmployeeAdminNav from './EmployeeAdminNav.vue'
import { createEmployeesFlow } from './employees'
import { createShiftsFlow, HISTORY_DAYS, shiftChanges, type NewShift } from './shifts'

const { unlock } = inject(DEVICE_APP)!
const flow = createShiftsFlow(unlock)
const employeesFlow = createEmployeesFlow(unlock)
const state = computed(() => flow.state.value)
const employees = computed(() => employeesFlow.state.value.employees)

const employeeId = ref<number | null>(null)
const days = ref<number>(7)

function query() {
  void flow.load({ employeeId: employeeId.value, days: days.value })
}

// 解鎖後（含解鎖失效又重新解鎖）載入員工與打卡歷史
watch(
  () => unlock.isUnlocked('EMPLOYEE_MANAGE'),
  (unlocked) => {
    if (!unlocked) return
    void employeesFlow.load()
    query()
  },
  { immediate: true },
)

type Mode = { kind: 'none' } | { kind: 'correct'; shift: ShiftRecord } | { kind: 'create' }

const mode = ref<Mode>({ kind: 'none' })
const clockIn = ref('')
const clockOut = ref('')
const reason = ref('')
const newEmployeeId = ref<number | null>(null)
const notice = ref('')

const changes = computed(() =>
  mode.value.kind === 'correct'
    ? shiftChanges(mode.value.shift, { clockIn: clockIn.value, clockOut: clockOut.value })
    : null,
)
const newShift = computed<NewShift | null>(() => {
  const clockInAt = taipeiInputToIso(clockIn.value)
  const clockOutAt = taipeiInputToIso(clockOut.value)
  return newEmployeeId.value !== null && clockInAt && clockOutAt
    ? { employeeId: newEmployeeId.value, clockInAt, clockOutAt }
    : null
})
const ready = computed(
  () => reason.value.trim().length > 0 && (mode.value.kind === 'correct' ? changes.value : newShift.value) !== null,
)

function open(next: Mode) {
  mode.value = next
  flow.clear()
  reason.value = ''
  if (next.kind !== 'none') notice.value = ''
  if (next.kind === 'correct') {
    clockIn.value = isoToTaipeiInput(next.shift.clockInAt)
    clockOut.value = isoToTaipeiInput(next.shift.clockOutAt)
  } else if (next.kind === 'create') {
    clockIn.value = ''
    clockOut.value = ''
    newEmployeeId.value = employeeId.value
  }
}

async function save() {
  const current = mode.value
  let outcome
  if (current.kind === 'correct' && changes.value) {
    outcome = await flow.correct(current.shift.shiftId, changes.value, reason.value)
  } else if (current.kind === 'create' && newShift.value) {
    outcome = await flow.create(newShift.value, reason.value)
  }
  if (outcome === 'done') {
    notice.value = current.kind === 'create' ? '已新增班次' : '已更正班次'
    mode.value = { kind: 'none' }
  }
}

const nameOf = (id: number) => employees.value.find((employee) => employee.id === id)?.name ?? `#${id}`
</script>

<template>
  <UnlockGate need="EMPLOYEE_MANAGE">
    <section>
      <EmployeeAdminNav />
      <h2>出勤更正</h2>
      <div class="row">
        <label>
          員工
          <select v-model="employeeId">
            <option :value="null">全部員工</option>
            <option v-for="employee in employees" :key="employee.id" :value="employee.id">
              {{ employee.name }}{{ employee.active ? '' : '（已停用）' }}
            </option>
          </select>
        </label>
        <label>
          期間
          <select v-model="days">
            <option v-for="item in HISTORY_DAYS" :key="item" :value="item">最近 {{ item }} 個營業日</option>
          </select>
        </label>
        <button type="button" :disabled="state.busy" @click="query">查詢</button>
        <button type="button" class="primary" :disabled="state.busy" @click="open({ kind: 'create' })">
          新增完整班次
        </button>
      </div>
      <p class="hint">只能更正 31 天內的班次；不能更正自己的班次；每次更正都要填理由。</p>
      <ErrorNotice v-if="mode.kind === 'none'" :failure="state.failure" />
      <p v-if="notice" role="status" class="done">{{ notice }}</p>

      <template v-if="state.history">
        <p class="hint">
          {{ state.history.fromBusinessDate }}～{{ state.history.toBusinessDate }}，共
          {{ state.history.shifts.length }} 個班次（新到舊）
        </p>
        <div class="scroll">
          <table>
            <thead>
              <tr><th>員工</th><th>營業日</th><th>上班</th><th>下班</th><th>工時</th><th>狀態</th><th></th><th></th></tr>
            </thead>
            <tbody>
              <tr v-for="shift in state.history.shifts" :key="shift.shiftId">
                <td>{{ shift.employeeName }}</td>
                <td>{{ shift.businessDate }}</td>
                <td>{{ formatTime(shift.clockInAt) }}</td>
                <td>{{ formatTime(shift.clockOutAt) }}</td>
                <td>{{ shift.minutes === null ? '—' : formatMinutes(shift.minutes) }}</td>
                <td :class="{ warning: shift.state === 'MISSING_CLOCK_IN' || shift.state === 'MISSING_CLOCK_OUT' }">
                  {{ SHIFT_LABELS[shift.state] }}
                </td>
                <td>{{ shift.corrected ? '已更正' : '' }}</td>
                <td>
                  <button type="button" :disabled="state.busy" @click="open({ kind: 'correct', shift })">更正</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </template>

      <div v-if="mode.kind !== 'none'" class="backdrop">
        <div class="dialog" role="dialog" aria-modal="true">
          <h3 v-if="mode.kind === 'correct'">
            更正 {{ mode.shift.employeeName }} {{ mode.shift.businessDate }} 的班次（{{ SHIFT_LABELS[mode.shift.state] }}）
          </h3>
          <h3 v-else>新增完整班次</h3>
          <label v-if="mode.kind === 'create'">
            員工
            <select v-model="newEmployeeId">
              <option :value="null" disabled>請選擇員工</option>
              <option v-for="employee in employees" :key="employee.id" :value="employee.id">
                {{ employee.name }}{{ employee.active ? '' : '（已停用）' }}
              </option>
            </select>
          </label>
          <label>上班時間 <input v-model="clockIn" type="datetime-local" /></label>
          <label>下班時間 <input v-model="clockOut" type="datetime-local" /></label>
          <p v-if="mode.kind === 'correct'" class="hint">
            只會送出有改的時間；已有的時間不能清空。時間以台灣時間輸入。
          </p>
          <p v-else class="hint">
            {{ newEmployeeId === null ? '' : nameOf(newEmployeeId) }} 的上下班時間（台灣時間），下班要晚於上班且不晚於現在。
          </p>
          <label>理由（必填）<textarea v-model="reason" maxlength="255" rows="2" /></label>
          <ErrorNotice :failure="state.failure" />
          <div class="row">
            <button type="button" class="primary" :disabled="!ready || state.busy" @click="save">送出</button>
            <button type="button" :disabled="state.busy" @click="open({ kind: 'none' })">取消</button>
          </div>
        </div>
      </div>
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
.scroll {
  overflow-x: auto;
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
.warning {
  color: #b00020;
  font-weight: bold;
}
.hint {
  color: #555;
}
.done {
  font-weight: bold;
}
.primary {
  min-width: 8rem;
}
label {
  display: block;
  margin: 0.5rem 0;
}
.row label {
  margin: 0;
}
input,
select,
textarea {
  font-size: 1.1rem;
  padding: 0.3rem;
}
textarea {
  display: block;
  width: min(30rem, 80vw);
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
