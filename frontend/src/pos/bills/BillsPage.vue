<script setup lang="ts">
import { computed, inject, onMounted, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import PinActionDialog from '../../shared/pin/PinActionDialog.vue'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import ReprintButton from '../print/ReprintButton.vue'
import { billTime, CHECKOUT_STATUS_LABELS, createBillsFlow, newestFirst, type CheckoutSummary } from './bills'

const router = useRouter()
const flow = createBillsFlow(inject(DEVICE_APP)!.client)
const state = computed(() => flow.state.value)
const rows = computed(() => newestFirst(state.value.list?.checkouts ?? []))

/** 空白＝今天營業日（由伺服器決定）。 */
const date = ref('')
const search = () => void flow.load(date.value || null)
function showToday() {
  date.value = ''
  void flow.load(null)
}

// 作廢：二次確認 → PIN＋理由
const confirming = shallowRef<CheckoutSummary | null>(null)
const voiding = shallowRef<CheckoutSummary | null>(null)

function answerYes() {
  voiding.value = confirming.value
  confirming.value = null
}

async function confirmPin(pin: string, reason: string) {
  const target = voiding.value
  if (!target) return
  const outcome = await flow.voidBill(target, pin, reason)
  if (outcome === 'pin-rejected' || outcome === 'busy') return
  voiding.value = null
}

onMounted(() => void flow.load(null))
</script>

<template>
  <h1>今日帳單</h1>
  <p class="hint">離開付款完成畫面後，可在這裡看收據、重印收據；今天營業日已完成的帳單可以作廢。</p>
  <form class="row" @submit.prevent="search">
    <label>營業日 <input v-model="date" type="date" /></label>
    <button type="submit" :disabled="state.loading">查詢</button>
    <button type="button" :disabled="state.loading" @click="showToday">今天</button>
  </form>

  <p v-if="state.notice" role="status" class="notice">
    {{ state.notice }}
    <button v-if="state.voided" type="button" @click="router.push(`/sessions/${state.voided.sessionId}`)">
      回用餐詳情重新結帳
    </button>
  </p>
  <ErrorNotice :failure="voiding ? null : state.failure">
    <p><button type="button" :disabled="state.loading" @click="search">重新整理</button></p>
  </ErrorNotice>

  <template v-if="state.list">
    <p>營業日 {{ state.list.businessDate }}，共 {{ state.list.checkouts.length }} 張帳單</p>
    <p v-if="!rows.length">這個營業日沒有帳單</p>
  </template>

  <div v-if="rows.length" class="table-wrap">
    <table>
      <thead>
        <tr>
          <th>帳單</th>
          <th>桌號</th>
          <th>狀態</th>
          <th class="money">總額</th>
          <th>時間</th>
          <th></th>
        </tr>
      </thead>
      <tbody>
        <template v-for="item in rows" :key="item.id">
          <tr>
            <td>#{{ item.billNo }}</td>
            <td>{{ item.tableNo }}</td>
            <td><span class="tag" :class="item.status.toLowerCase()">{{ CHECKOUT_STATUS_LABELS[item.status] }}</span></td>
            <td class="money">${{ item.total }}</td>
            <td>{{ billTime(item) }}</td>
            <td>
              <div class="actions">
                <button type="button" :disabled="state.busyId !== null" @click="flow.showReceipt(item)">
                  {{ state.receipt?.id === item.id ? '收起收據' : '收據預覽' }}
                </button>
                <ReprintButton v-if="item.status === 'COMPLETED'" kind="receipt" :id="item.id" />
                <button v-if="item.voidable" type="button" :disabled="state.busyId !== null" @click="confirming = item">
                  作廢
                </button>
                <RouterLink v-if="item.status === 'IN_PROGRESS'" :to="`/sessions/${item.sessionId}/checkout`">
                  前往結帳
                </RouterLink>
              </div>
            </td>
          </tr>
          <tr v-if="state.receipt?.id === item.id">
            <td colspan="6"><pre>{{ state.receipt.text }}</pre></td>
          </tr>
        </template>
      </tbody>
    </table>
  </div>

  <div v-if="confirming" class="backdrop">
    <div class="dialog">
      <p>確定要作廢帳單 #{{ confirming.billNo }}（{{ confirming.tableNo }}，${{ confirming.total }}）嗎？</p>
      <div class="row">
        <button type="button" @click="confirming = null">返回</button>
        <button type="button" class="primary" @click="answerYes">確定</button>
      </div>
    </div>
  </div>
  <PinActionDialog
    v-if="voiding"
    :title="`作廢帳單 #${voiding.billNo}`"
    need-reason
    :busy="state.busyId !== null"
    :failure="state.failure"
    @cancel="voiding = null"
    @confirm="confirmPin"
  />
</template>

<style scoped>
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
  margin: 0.75rem 0;
}
.hint {
  color: #555;
}
.notice {
  font-size: 1.2rem;
  font-weight: bold;
}
.table-wrap {
  overflow-x: auto;
}
table {
  border-collapse: collapse;
  min-width: min(40rem, 100%);
}
th,
td {
  padding: 0.4rem 0.75rem 0.4rem 0;
  border-bottom: 1px solid #ddd;
  text-align: left;
  vertical-align: middle;
}
.money {
  text-align: right;
}
.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  align-items: center;
}
.tag {
  border: 1px solid #555;
  border-radius: 0.5rem;
  padding: 0 0.5rem;
  white-space: nowrap;
}
.tag.voided,
.tag.abandoned {
  color: #777;
  border-color: #aaa;
}
.tag.in_progress {
  color: #8a5a00;
  border-color: #8a5a00;
}
pre {
  border: 1px dashed #555;
  padding: 1rem;
  width: fit-content;
}
.backdrop {
  position: fixed;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgb(0 0 0 / 0.4);
}
.dialog {
  padding: 1.25rem;
  background: #fff;
}
.primary {
  min-width: 8rem;
}
</style>
