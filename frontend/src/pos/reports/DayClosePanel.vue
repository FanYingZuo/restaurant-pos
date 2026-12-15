<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import PinActionDialog from '../../shared/pin/PinActionDialog.vue'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { createDayCloseFlow, differenceText, formatDateTime, parseCash, type DayCloseInput } from './reports'

const props = defineProps<{ businessDate: string | null }>()

const flow = createDayCloseFlow(inject(DEVICE_APP)!.client)
const state = computed(() => flow.state.value)
const date = ref('')
const reserveFund = ref('')
const countedCash = ref('')
/** PIN 對話框是否開著。 */
const asking = ref(false)

// 預設為今天的營業日；已經選了日期就不覆蓋
watch(
  () => props.businessDate,
  (value) => {
    if (value && !date.value) date.value = value
  },
  { immediate: true },
)

/** 目前的輸入；有欄位不合格式時為 null。 */
const input = computed<DayCloseInput | null>(() => {
  const fund = parseCash(reserveFund.value)
  const counted = parseCash(countedCash.value)
  return date.value && fund !== null && counted !== null
    ? { date: date.value, reserveFund: fund, countedCash: counted }
    : null
})
/** 試算結果對應目前的輸入時才能存檔。 */
const current = computed(() => flow.isCurrent(input.value))

function preview() {
  if (input.value && !state.value.busy) void flow.preview(input.value)
}

async function confirmPin(pin: string) {
  if (!input.value) return
  const outcome = await flow.save(input.value, pin)
  if (outcome === 'pin-rejected' || outcome === 'busy') return
  asking.value = false
}
</script>

<template>
  <section>
    <div class="row">
      <label>營業日 <input v-model="date" type="date" /></label>
      <label>備用金 <input v-model="reserveFund" class="amount" inputmode="numeric" /></label>
      <label>實點現金 <input v-model="countedCash" class="amount" inputmode="numeric" /></label>
      <button type="button" :disabled="!input || state.busy" @click="preview">試算</button>
    </div>
    <p v-if="!input" class="hint">選擇營業日，並輸入 0 以上的整數金額後試算。</p>
    <ErrorNotice v-if="!asking" :failure="state.failure" />

    <template v-if="state.preview">
      <table v-if="current">
        <tbody>
          <tr><td>營業日</td><td>{{ state.preview.view.businessDate }}</td></tr>
          <tr><td>備用金</td><td class="num">${{ state.preview.view.reserveFund }}</td></tr>
          <tr><td>現金入帳</td><td class="num">${{ state.preview.view.cashReceived }}</td></tr>
          <tr><td>預期現金</td><td class="num">${{ state.preview.view.expectedCash }}</td></tr>
          <tr><td>實點現金</td><td class="num">${{ state.preview.view.countedCash }}</td></tr>
          <tr class="total"><td>差額</td><td class="num">{{ differenceText(state.preview.view.difference) }}</td></tr>
        </tbody>
      </table>
      <p v-else class="warning">輸入已變更，請重新試算後再存檔。</p>
      <button type="button" class="primary" :disabled="!current || state.busy" @click="asking = true">
        存檔（需要 PIN）
      </button>
    </template>

    <p v-if="state.record" role="status" class="done">
      已存檔：{{ state.record.businessDate }} 的日結（紀錄編號 {{ state.record.id }}，差額
      {{ differenceText(state.record.difference) }}），存檔時間 {{ formatDateTime(state.record.closedAt) }}，經手人
      {{ state.record.employeeName }}。
      同一天可存多筆，以最新一筆為準。
    </p>

    <PinActionDialog
      v-if="asking"
      :title="`日結存檔 ${input?.date ?? ''}`"
      :busy="state.busy"
      :failure="state.failure"
      @cancel="asking = false"
      @confirm="confirmPin"
    />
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
.amount {
  width: 8rem;
  font-size: 1.4rem;
}
.hint {
  color: #555;
}
table {
  border-collapse: collapse;
  min-width: min(24rem, 100%);
  margin: 0.75rem 0;
}
td {
  padding: 0.3rem 0.75rem 0.3rem 0;
  border-bottom: 1px solid #ddd;
}
.num {
  text-align: right;
}
.total {
  font-size: 1.3rem;
  font-weight: bold;
}
.warning {
  color: #b00020;
  font-weight: bold;
}
.primary {
  min-width: 10rem;
  min-height: 3.5rem;
  font-size: 1.3rem;
}
.done {
  font-size: 1.1rem;
  font-weight: bold;
}
</style>
