<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { formatMinutes, formatTime, SHIFT_LABELS } from '../clock/clock'
import { createWorkHoursFlow, GROUP_LABELS, periodText, type GroupBy } from './reports'

const props = defineProps<{ businessDate: string | null }>()

const GROUPS: GroupBy[] = ['DAY', 'WEEK', 'MONTH']

const flow = createWorkHoursFlow(inject(DEVICE_APP)!.client)
const state = computed(() => flow.state.value)
const from = ref('')
const to = ref('')
const groupBy = ref<GroupBy>('DAY')
/** null：全部員工。 */
const employeeId = ref<number | null>(null)

// 預設為今天的營業日；已經選了日期就不覆蓋
watch(
  () => props.businessDate,
  (date) => {
    if (!date) return
    if (!from.value) from.value = date
    if (!to.value) to.value = date
  },
  { immediate: true },
)

const ready = computed(() => from.value !== '' && to.value !== '' && !state.value.busy)

function query() {
  if (!ready.value) return
  void flow.query({ from: from.value, to: to.value, groupBy: groupBy.value, employeeId: employeeId.value })
}
</script>

<template>
  <section>
    <div class="row">
      <label>起 <input v-model="from" type="date" /></label>
      <label>訖 <input v-model="to" type="date" /></label>
      <label>
        分組
        <select v-model="groupBy">
          <option v-for="group in GROUPS" :key="group" :value="group">{{ GROUP_LABELS[group] }}</option>
        </select>
      </label>
      <label>
        員工
        <select v-model="employeeId">
          <option :value="null">全部員工</option>
          <option v-for="employee in state.employees" :key="employee.id" :value="employee.id">
            {{ employee.name }}
          </option>
        </select>
      </label>
      <button type="button" :disabled="!ready" @click="query">查詢</button>
    </div>
    <p class="hint">員工選項取自上一次查詢「全部員工」的結果。</p>
    <ErrorNotice :failure="state.failure" />

    <template v-if="state.report">
      <p v-if="!state.report.groups.length">這段期間沒有完整班次。</p>
      <div v-for="group in state.report.groups" :key="group.periodStart">
        <h4>{{ periodText(group) }}</h4>
        <table>
          <thead>
            <tr><th>員工</th><th>工時</th><th>班次數</th><th></th></tr>
          </thead>
          <tbody>
            <tr v-for="row in group.rows" :key="row.employeeId">
              <td>{{ row.employeeName }}</td>
              <td class="num">{{ formatMinutes(row.minutes) }}</td>
              <td class="num">{{ row.shiftCount }}</td>
              <td>{{ row.includesCorrected ? '含已更正' : '' }}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <h4>異常清單（不計工時）</h4>
      <p v-if="!state.report.anomalies.length">沒有異常班次。</p>
      <div v-else class="scroll">
        <table>
          <thead>
            <tr><th>員工</th><th>營業日</th><th>狀態</th><th>上班</th><th>下班</th><th></th></tr>
          </thead>
          <tbody>
            <tr v-for="shift in state.report.anomalies" :key="shift.shiftId">
              <td>{{ shift.employeeName }}</td>
              <td>{{ shift.businessDate }}</td>
              <td>{{ SHIFT_LABELS[shift.state] }}</td>
              <td>{{ formatTime(shift.clockInAt) }}</td>
              <td>{{ formatTime(shift.clockOutAt) }}</td>
              <td>{{ shift.corrected ? '已更正' : '' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </section>
</template>

<style scoped>
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
}
input,
select {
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
  white-space: nowrap;
}
th,
td {
  padding: 0.3rem 0.75rem 0.3rem 0;
  border-bottom: 1px solid #ddd;
  text-align: left;
}
.num {
  text-align: right;
}
</style>
