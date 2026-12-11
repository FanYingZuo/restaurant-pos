<script setup lang="ts">
import { computed, inject, onUnmounted } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import PinPad from '../../shared/pin/PinPad.vue'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import {
  ACTION_LABELS,
  createClockFlow,
  formatMinutes,
  formatTime,
  SHIFT_LABELS,
  WARNING_LABELS,
  type ClockAction,
} from './clock'

const flow = createClockFlow(inject(DEVICE_APP)!.client)
const state = computed(() => flow.state.value)
const actions: ClockAction[] = ['CLOCK_IN', 'CLOCK_OUT']

onUnmounted(flow.reset)
</script>

<template>
  <section>
    <h2>打卡</h2>
    <ErrorNotice :failure="state.failure" />

    <template v-if="!state.result">
      <p>請輸入你的 PIN（只查詢，不會直接打卡）</p>
      <PinPad :busy="state.busy" submit-label="查詢" @submit="flow.lookup" />
    </template>

    <template v-else>
      <h3>{{ state.result.employeeName }}</h3>
      <p v-if="state.done" role="status" class="done">{{ ACTION_LABELS[state.done] }}打卡完成</p>
      <ul v-if="state.result.warnings.length" class="warnings">
        <li v-for="warning in state.result.warnings" :key="warning">⚠ {{ WARNING_LABELS[warning] }}</li>
      </ul>

      <div class="actions">
        <button
          v-for="action in actions"
          :key="action"
          type="button"
          :class="['punch', { next: state.result.nextAction === action }]"
          :disabled="state.busy"
          @click="flow.punch(action)"
        >
          {{ action === 'CLOCK_IN' ? '☀' : '☾' }} {{ ACTION_LABELS[action] }}
        </button>
      </div>

      <h4>今日班次（累計 {{ formatMinutes(state.result.todayTotalMinutes) }}）</h4>
      <p v-if="!state.result.todayShifts.length">今天還沒有班次</p>
      <table v-else>
        <thead>
          <tr><th>上班</th><th>下班</th><th>工時</th><th>狀態</th></tr>
        </thead>
        <tbody>
          <tr v-for="shift in state.result.todayShifts" :key="shift.shiftId">
            <td>{{ formatTime(shift.clockInAt) }}</td>
            <td>{{ formatTime(shift.clockOutAt) }}</td>
            <td>{{ shift.minutes === null ? '—' : formatMinutes(shift.minutes) }}</td>
            <td>{{ SHIFT_LABELS[shift.state] }}<span v-if="shift.corrected">（已更正）</span></td>
          </tr>
        </tbody>
      </table>
      <p><button type="button" :disabled="state.busy" @click="flow.reset">完成，換下一位</button></p>
    </template>
  </section>
</template>

<style scoped>
.actions {
  display: flex;
  gap: 1rem;
}
.punch {
  flex: 1;
  max-width: 14rem;
  min-height: 6rem;
  font-size: 1.75rem;
  background: #ddd;
  color: #555;
}
.punch.next {
  background: #ffd54f;
  color: #000;
  border: 3px solid #000;
}
.done {
  font-size: 1.25rem;
  font-weight: bold;
}
td,
th {
  padding: 0.4rem 1rem 0.4rem 0;
  text-align: left;
}
</style>
