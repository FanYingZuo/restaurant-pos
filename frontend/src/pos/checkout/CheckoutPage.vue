<script setup lang="ts">
import { computed, inject, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import PinActionDialog from '../../shared/pin/PinActionDialog.vue'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import ReprintButton from '../print/ReprintButton.vue'
import AmountPad from './AmountPad.vue'
import { ITEM_STATUS_LABELS, type ActionOutcome } from '../sessions/detail'
import { createCheckoutFlow, parseAmount, PAYMENT_STATUS_LABELS, type Payment } from './checkout'

const router = useRouter()
const sessionId = Number(useRoute().params.sessionId)
const flow = createCheckoutFlow(inject(DEVICE_APP)!.client, sessionId)

const state = computed(() => flow.state.value)
const bill = computed(() => state.value.bill)
const session = computed(() => state.value.session)

const method = ref('CASH')
const received = ref('')
// 帳單金額變動後清掉輸入，避免沿用舊金額再收一次
watch(
  () => `${bill.value?.id}-${bill.value?.paid}`,
  () => (received.value = ''),
)

async function pay() {
  const amount = parseAmount(received.value)
  if (amount !== null) await flow.pay(method.value, amount)
}

// 二次確認
const confirming = ref<{ message: string; yes: () => void } | null>(null)

interface PinAction {
  title: string
  run: (pin: string, reason: string) => Promise<ActionOutcome>
  after?: () => void
}
const pinAction = ref<PinAction | null>(null)

async function confirmPin(pin: string, reason: string) {
  const action = pinAction.value
  if (!action) return
  const outcome = await action.run(pin, reason)
  if (outcome === 'pin-rejected' || outcome === 'busy') return
  pinAction.value = null
  if (outcome === 'done') action.after?.()
}

function askRefund(payment: Payment) {
  pinAction.value = {
    title: `退回付款 $${payment.appliedAmount}`,
    run: (pin, reason) => flow.refund(payment.id, pin, reason),
  }
}

function askAbandon() {
  confirming.value = { message: '確定要放棄這次結帳嗎？', yes: () => void flow.abandon() }
}

function askVoid() {
  confirming.value = {
    message: `確定要作廢帳單 #${bill.value?.billNo} 嗎？`,
    yes: () => (pinAction.value = { title: '作廢帳單', run: flow.voidBill }),
  }
}

function askCloseWithoutPayment() {
  pinAction.value = {
    title: '結束不收費',
    run: flow.closeWithoutPayment,
    after: () => void router.replace('/'),
  }
}

function answerYes() {
  const yes = confirming.value?.yes
  confirming.value = null
  yes?.()
}

onMounted(flow.load)
</script>

<template>
  <section>
    <p>
      <RouterLink v-if="bill?.status === 'COMPLETED'" to="/">← 回桌位</RouterLink>
      <RouterLink v-else :to="`/sessions/${sessionId}`">← 回用餐詳情</RouterLink>
    </p>
    <h2>結帳<span v-if="bill">：帳單 #{{ bill.billNo }}</span></h2>
    <p v-if="state.notice" role="status" class="notice">{{ state.notice }}</p>
    <ErrorNotice :failure="pinAction ? null : state.failure">
      <p><button type="button" :disabled="state.busy" @click="flow.load">重新載入</button></p>
    </ErrorNotice>

    <template v-if="!bill">
      <template v-if="session?.status === 'OPEN'">
        <p>開始結帳後會暫停點餐與修改。</p>
        <p><button type="button" class="primary" :disabled="state.busy" @click="flow.start">開始結帳</button></p>
        <p v-if="session.pendingRecheckout">
          <button type="button" :disabled="state.busy" @click="askCloseWithoutPayment">結束不收費</button>
        </p>
      </template>
      <p v-else-if="session">此用餐紀錄已不在使用中。</p>
    </template>

    <template v-else>
      <table>
        <tbody>
          <tr v-for="line in bill.lines" :key="line.orderItemId">
            <td>
              {{ line.quantity }} × {{ line.name }}
              <span v-if="line.itemStatus !== 'DONE'" class="tag">{{ ITEM_STATUS_LABELS[line.itemStatus] }}</span>
              <div v-for="m in line.modifiers" :key="m.modifierId">＋ {{ m.name }} ×{{ m.quantity }}</div>
            </td>
            <td class="money">${{ line.lineTotal }}</td>
          </tr>
          <tr><td>小計</td><td class="money">${{ bill.subtotal }}</td></tr>
          <tr v-for="charge in bill.charges" :key="charge.name">
            <td>{{ charge.name }}（{{ Math.round(charge.rate * 10000) / 100 }}%）</td>
            <td class="money">${{ charge.amount }}</td>
          </tr>
          <tr v-if="bill.discount"><td>折扣</td><td class="money">-${{ bill.discount }}</td></tr>
          <tr class="total"><td>總計</td><td class="money">${{ bill.total }}</td></tr>
          <tr><td>已付</td><td class="money">${{ bill.paid }}</td></tr>
          <tr><td>找零</td><td class="money">${{ bill.change }}</td></tr>
          <tr v-if="bill.status === 'IN_PROGRESS'" class="total">
            <td>未付</td><td class="money">${{ bill.unpaid }}</td>
          </tr>
        </tbody>
      </table>

      <template v-if="bill.payments.length">
        <h3>付款紀錄</h3>
        <ul>
          <li v-for="payment in bill.payments" :key="payment.id">
            實收 ${{ payment.receivedAmount }}，入帳 ${{ payment.appliedAmount }}，找零 ${{ payment.changeAmount }}
            <span class="tag">{{ PAYMENT_STATUS_LABELS[payment.status] }}</span>
            <button
              v-if="bill.status === 'IN_PROGRESS' && payment.status === 'SUCCESS'"
              type="button"
              :disabled="state.busy"
              @click="askRefund(payment)"
            >
              退回
            </button>
          </li>
        </ul>
      </template>

      <template v-if="bill.status === 'IN_PROGRESS'">
        <h3>收款</h3>
        <div class="row">
          <label v-for="m in state.methods" :key="m.code">
            <input v-model="method" type="radio" :value="m.code" /> {{ m.name }}
          </label>
        </div>
        <div class="row">
          <button v-for="amount in bill.quickAmounts" :key="amount" type="button" @click="received = String(amount)">
            ${{ amount }}
          </button>
        </div>
        <form class="row" @submit.prevent="pay">
          <!-- inputmode="none"：平板點輸入框不跳系統鍵盤，用下面的數字鍵盤；實體鍵盤仍可打字（卡 16.5） -->
          <label>實收 <input v-model="received" inputmode="none" size="8" class="amount" /></label>
          <button type="submit" class="primary" :disabled="state.busy || parseAmount(received) === null">
            {{ state.busy ? '處理中…' : '付款' }}
          </button>
        </form>
        <AmountPad v-model="received" :disabled="state.busy" />
        <p><button type="button" :disabled="state.busy" @click="askAbandon">放棄結帳</button></p>
      </template>

      <div class="row">
        <button type="button" :disabled="state.busy" @click="flow.showReceipt">收據預覽</button>
      </div>
      <pre v-if="state.receipt">{{ state.receipt }}</pre>

      <template v-if="bill.status === 'COMPLETED'">
        <ReprintButton kind="receipt" :id="bill.id" />
        <p>離開此頁後，可在頁首「今日帳單」找回這張帳單（收據、重印收據、當天作廢）。</p>
        <p><button type="button" :disabled="state.busy" @click="askVoid">作廢帳單</button></p>
      </template>
      <p v-if="bill.status === 'VOIDED'">
        <button type="button" @click="router.replace(`/sessions/${sessionId}`)">回用餐詳情重新結帳</button>
      </p>
    </template>

    <div v-if="confirming" class="backdrop">
      <div class="dialog">
        <p>{{ confirming.message }}</p>
        <div class="row">
          <button type="button" @click="confirming = null">返回</button>
          <button type="button" class="primary" @click="answerYes">確定</button>
        </div>
      </div>
    </div>
    <PinActionDialog
      v-if="pinAction"
      :title="pinAction.title"
      need-reason
      :busy="state.busy"
      :failure="state.failure"
      @cancel="pinAction = null"
      @confirm="confirmPin"
    />
  </section>
</template>

<style scoped src="../../shared/ui/dialog.css"></style>
<style scoped>
table {
  border-collapse: collapse;
  min-width: min(28rem, 100%);
}
td {
  padding: 0.3rem 0.75rem 0.3rem 0;
  border-bottom: 1px solid #ddd;
}
.money {
  text-align: right;
}
.total {
  font-size: 1.4rem;
  font-weight: bold;
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
  margin: 0.5rem 0;
}
.amount {
  font-size: 1.5rem;
  padding: 0.4rem;
}
.primary {
  min-width: 10rem;
  min-height: 3.5rem;
  font-size: 1.3rem;
}
.tag {
  border: 1px solid #555;
  border-radius: 0.5rem;
  padding: 0 0.5rem;
}
.notice {
  font-size: 1.3rem;
  font-weight: bold;
}
pre {
  border: 1px dashed #555;
  padding: 1rem;
  width: fit-content;
}
</style>
