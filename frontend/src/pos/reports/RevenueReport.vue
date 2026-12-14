<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { createLoader, revenuePath, type RevenueReport as RevenueData, type RevenueRow } from './reports'

const props = defineProps<{ businessDate: string | null }>()

const COLUMNS: { key: keyof RevenueRow; label: string; money?: boolean }[] = [
  { key: 'tableCount', label: '桌數' },
  { key: 'guestCount', label: '人數' },
  { key: 'revenue', label: '營業額', money: true },
  { key: 'subtotal', label: '小計', money: true },
  { key: 'serviceCharge', label: '服務費', money: true },
  { key: 'voidCount', label: '作廢' },
  { key: 'abandonCount', label: '放棄' },
  { key: 'refundCount', label: '退回付款' },
  { key: 'cancelledItemCount', label: '取消品項' },
]

const loader = createLoader<RevenueData>(inject(DEVICE_APP)!.client)
const state = computed(() => loader.state.value)
const from = ref('')
const to = ref('')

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
const cell = (row: RevenueRow, column: (typeof COLUMNS)[number]) =>
  column.money ? `$${row[column.key]}` : String(row[column.key])

function query() {
  if (ready.value) void loader.load(revenuePath(from.value, to.value))
}
</script>

<template>
  <section>
    <div class="row">
      <label>起 <input v-model="from" type="date" /></label>
      <label>訖 <input v-model="to" type="date" /></label>
      <button type="button" :disabled="!ready" @click="query">查詢</button>
    </div>
    <p class="hint">起訖都算在內，最多 92 天。</p>
    <ErrorNotice :failure="state.failure" />

    <div v-if="state.data" class="scroll">
      <table>
        <thead>
          <tr>
            <th>營業日</th>
            <th v-for="column in COLUMNS" :key="column.key">{{ column.label }}</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="day in state.data.days" :key="day.businessDate">
            <td>{{ day.businessDate }}</td>
            <td v-for="column in COLUMNS" :key="column.key" class="num">{{ cell(day, column) }}</td>
          </tr>
        </tbody>
        <tfoot>
          <tr class="total">
            <td>合計</td>
            <td v-for="column in COLUMNS" :key="column.key" class="num">{{ cell(state.data.total, column) }}</td>
          </tr>
        </tfoot>
      </table>
    </div>
  </section>
</template>

<style scoped>
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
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
.total {
  font-weight: bold;
}
</style>
