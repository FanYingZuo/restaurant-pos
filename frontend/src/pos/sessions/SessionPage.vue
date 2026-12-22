<script setup lang="ts">
import { computed, inject, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { formatTime } from '../clock/clock'
import ItemDialog from '../ordering/ItemDialog.vue'
import { selectionFrom, type ItemInput, type MenuItem } from '../ordering/selection'
import ReprintButton from '../print/ReprintButton.vue'
import { parseGuestCount } from '../tables/tables'
import {
  canCancelOrder,
  canCancelSession,
  canChangeItem,
  changeBlockedReason,
  createDetailFlow,
  ITEM_STATUS_LABELS,
  ORDER_STATUS_LABELS,
  SOURCE_LABELS,
  type ActionOutcome,
  type CancelReason,
  type Order,
  type OrderItem,
} from './detail'
import ReasonDialog from './ReasonDialog.vue'
import ConfirmDialog from '../../shared/ui/ConfirmDialog.vue'
import SessionQr from './SessionQr.vue'

const route = useRoute()
const router = useRouter()
const sessionId = Number(route.params.sessionId)
const flow = createDetailFlow(inject(DEVICE_APP)!.client, sessionId)

const state = computed(() => flow.state.value)
const detail = computed(() => state.value.detail)
const session = computed(() => detail.value?.session)
const blocked = computed(() => (session.value ? changeBlockedReason(session.value) : null))
const locked = computed(() => state.value.busy || blocked.value !== null)
const showQr = ref(route.query.qr === '1')

// 需要選理由的取消操作
interface CancelAction {
  title: string
  run: (reason: CancelReason) => Promise<ActionOutcome>
}
const cancelAction = ref<CancelAction | null>(null)

async function confirmCancel(reason: CancelReason) {
  const action = cancelAction.value
  if (!action) return
  const outcome = await action.run(reason)
  if (outcome === 'busy') return
  cancelAction.value = null
}

function askCancelItem(item: OrderItem) {
  cancelAction.value = {
    title: `取消品項：${item.quantity} × ${item.name}`,
    run: (reason) => flow.cancelItem(item.id, reason),
  }
}

function askCancelOrder(order: Order) {
  cancelAction.value = {
    title: `取消整單：第 ${order.batchNo} 批`,
    run: (reason) => flow.cancelOrder(order.id, reason),
  }
}

// 取消開桌只要確認、不用理由（卡 16.3，待決 #36）
const confirmingCancelSession = ref(false)

async function cancelSession() {
  const outcome = await flow.cancelSession()
  if (outcome === 'busy') return
  confirmingCancelSession.value = false
  if (outcome === 'done') void router.replace('/')
}

// 修改已送出品項
const menuItemOf = (id: number): MenuItem | undefined =>
  state.value.categories.flatMap((c) => c.items).find((i) => i.id === id)
const editing = ref<{ item: MenuItem; target: OrderItem } | null>(null)
const editInitial = computed(() => {
  if (!editing.value) return undefined
  const { item, target } = editing.value
  return { selection: selectionFrom(item, target.modifiers), quantity: target.quantity, note: target.note }
})

function edit(target: OrderItem) {
  const item = menuItemOf(target.menuItemId)
  if (item) editing.value = { item, target }
}

async function saveItem(input: ItemInput) {
  if (!editing.value) return
  if ((await flow.modifyItem(editing.value.target, input)) !== 'busy') editing.value = null
}

const noteOf = ref<{ order: Order; text: string } | null>(null)
async function saveNote() {
  if (!noteOf.value) return
  if ((await flow.updateNote(noteOf.value.order, noteOf.value.text)) !== 'busy') noteOf.value = null
}

const guests = ref<string | null>(null)
async function saveGuests() {
  const count = guests.value === null ? null : parseGuestCount(guests.value)
  if (count !== null && (await flow.setGuestCount(count)) !== 'busy') guests.value = null
}

onMounted(flow.load)
</script>

<template>
  <section>
    <p><RouterLink to="/">← 回桌位</RouterLink></p>
    <ErrorNotice :failure="state.failure">
      <p><button type="button" :disabled="state.busy" @click="flow.load">重新載入</button></p>
    </ErrorNotice>
    <p v-if="!detail && state.busy" role="status">載入中…</p>

    <template v-if="detail && session">
      <h2>{{ session.tableNo }}　帳單 #{{ session.billNo }}</h2>
      <p>開桌 {{ formatTime(session.openedAt) }}</p>
      <p v-if="blocked" role="status"><strong>{{ blocked }}</strong></p>

      <div class="row">
        <template v-if="guests === null">
          <span>人數 {{ session.guestCount }}</span>
          <button type="button" :disabled="locked" @click="guests = String(session.guestCount)">修改人數</button>
        </template>
        <form v-else class="row" @submit.prevent="saveGuests">
          <label>人數 <input v-model="guests" inputmode="numeric" size="3" /></label>
          <button type="submit" :disabled="locked || parseGuestCount(guests) === null">儲存</button>
          <button type="button" @click="guests = null">取消</button>
        </form>
      </div>
      <div class="row">
        <span>服務費：{{ session.serviceChargeEnabled ? '開啟' : '關閉' }}</span>
        <button type="button" :disabled="locked" @click="flow.setServiceCharge(!session.serviceChargeEnabled)">
          {{ session.serviceChargeEnabled ? '關閉服務費' : '開啟服務費' }}
        </button>
      </div>

      <template v-if="session.status === 'OPEN'">
        <div class="row">
          <span v-if="session.qrExpired">QR 已過期，顧客仍可查看，但不能送新單</span>
          <span v-else>QR 有效到 {{ formatTime(session.qrExpiresAt) }}</span>
          <button type="button" @click="showQr = !showQr">{{ showQr ? '隱藏 QR' : '顯示 QR' }}</button>
        </div>
        <ReprintButton kind="qr" :id="sessionId" />
        <SessionQr v-if="showQr" :session-id="sessionId" />
      </template>

      <p>
        <button type="button" class="primary" :disabled="locked" @click="router.push(`/sessions/${sessionId}/order`)">
          點餐
        </button>
        <button
          v-if="session.status === 'OPEN'"
          type="button"
          class="primary checkout"
          :disabled="state.busy"
          @click="router.push(`/sessions/${sessionId}/checkout`)"
        >
          {{ session.checkoutInProgress ? '繼續結帳' : '結帳' }}
        </button>
      </p>

      <template v-if="detail.draft?.items.length">
        <h3>草稿（尚未送出，不算在小計）</h3>
        <ul>
          <li v-for="draft in detail.draft.items" :key="draft.id">{{ draft.quantity }} × {{ draft.name }}</li>
        </ul>
      </template>

      <h3>訂單</h3>
      <p v-if="!detail.orders.length">還沒有送出的訂單</p>
      <article v-for="order in detail.orders" :key="order.id">
        <header class="row">
          <strong>第 {{ order.batchNo }} 批</strong>
          <span>{{ SOURCE_LABELS[order.source] }}　{{ formatTime(order.submittedAt) }}</span>
          <span class="tag">{{ ORDER_STATUS_LABELS[order.status] }}</span>
        </header>

        <div v-if="noteOf?.order.id === order.id" class="row">
          <input v-model="noteOf!.text" maxlength="255" aria-label="訂單備註" />
          <button type="button" :disabled="locked" @click="saveNote">儲存備註</button>
          <button type="button" @click="noteOf = null">取消</button>
        </div>
        <div v-else class="row">
          <span>訂單備註：{{ order.note || '無' }}</span>
          <button
            v-if="order.status !== 'CANCELLED'"
            type="button"
            :disabled="locked"
            @click="noteOf = { order, text: order.note }"
          >
            改備註
          </button>
        </div>

        <ul>
          <li v-for="item in order.items" :key="item.id" :class="{ cancelled: item.status === 'CANCELLED' }">
            <div>
              <strong>{{ item.quantity }} × {{ item.name }}</strong>　${{ item.lineTotal }}
              <span class="tag">{{ ITEM_STATUS_LABELS[item.status] }}</span>
            </div>
            <div v-for="m in item.modifiers" :key="m.modifierId">＋ {{ m.name }} ×{{ m.quantity }}</div>
            <div v-if="item.note">備註：{{ item.note }}</div>
            <div v-if="item.cancelReason">取消理由：{{ item.cancelReason }}</div>
            <div v-if="canChangeItem(item)" class="row">
              <button type="button" :disabled="locked || !menuItemOf(item.menuItemId)" @click="edit(item)">
                修改
              </button>
              <button type="button" :disabled="locked" @click="askCancelItem(item)">取消品項</button>
            </div>
          </li>
        </ul>
        <button v-if="canCancelOrder(order)" type="button" :disabled="locked" @click="askCancelOrder(order)">
          取消整單
        </button>
      </article>

      <h3>小計 ${{ detail.subtotal }}</h3>
      <p>小計不含草稿與服務費。</p>

      <p v-if="session.status === 'OPEN' && canCancelSession(detail.orders)">
        <button type="button" :disabled="locked" @click="confirmingCancelSession = true">取消開桌</button>
      </p>
    </template>

    <ItemDialog
      v-if="editing"
      :item="editing.item"
      :initial="editInitial"
      :busy="state.busy"
      @cancel="editing = null"
      @save="saveItem"
    />
    <ReasonDialog
      v-if="cancelAction"
      :title="cancelAction.title"
      :busy="state.busy"
      @cancel="cancelAction = null"
      @confirm="confirmCancel"
    />
    <ConfirmDialog
      v-if="confirmingCancelSession"
      title="取消開桌"
      message="草稿會一併刪除，桌位回到空桌。"
      confirm-label="確認取消開桌"
      :busy="state.busy"
      @cancel="confirmingCancelSession = false"
      @confirm="cancelSession"
    />
  </section>
</template>

<style scoped>
.checkout {
  margin-left: 1rem;
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
  margin: 0.4rem 0;
}
article {
  border: 1px solid #999;
  padding: 0.5rem 1rem 1rem;
  margin-bottom: 1rem;
}
li {
  margin-bottom: 0.75rem;
}
.tag {
  border: 1px solid #555;
  border-radius: 0.5rem;
  padding: 0 0.5rem;
}
.cancelled {
  color: #777;
  text-decoration: line-through;
}
input {
  font-size: 1.1rem;
  padding: 0.4rem;
}
.primary {
  min-height: 4rem;
  min-width: 12rem;
  font-size: 1.4rem;
}
</style>
