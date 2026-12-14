<script setup lang="ts">
import { computed, inject, onMounted, ref, shallowRef } from 'vue'
import ItemDialog from '../pos/ordering/ItemDialog.vue'
import type { ItemInput } from '../pos/ordering/selection'
import ErrorNotice from '../shared/ui/ErrorNotice.vue'
import CartPanel from './CartPanel.vue'
import CustomerMenu from './CustomerMenu.vue'
import OrdersView from './OrdersView.vue'
import { asMenuItem, createCart, createCustomerMenuFlow, orderItems, type CustomerMenuItem } from './cart'
import { CUSTOMER_APP } from './context'
import { createOrdersFlow } from './orders'
import { createSessionFlow, sessionNotice } from './session'
import { createSubmitFlow, followUpFor, resultText, type CustomerSubmitResult } from './submit'

const app = inject(CUSTOMER_APP)!
const sessionFlow = app.sessionId !== null && app.hasToken ? createSessionFlow(app.client, app.sessionId) : null
const menuFlow = createCustomerMenuFlow(app.client)
const cart = createCart()
const cartLines = cart.lines

/** 送單被拒後：重新驗證用餐狀態、重新載入菜單，或標示連結失效。 */
function followUp(error: unknown) {
  const next = followUpFor(error)
  if (next === 'invalid') sessionFlow?.markInvalid(error)
  else if (next === 'session') void sessionFlow?.verify()
  else if (next === 'menu') void menuFlow.load()
}
const submitFlow =
  app.sessionId !== null && app.hasToken ? createSubmitFlow(app.client, app.sessionId, followUp) : null
const submitState = computed(() => submitFlow?.state.value ?? null)
const orderNote = ref('')
const submitted = ref('')

const ordersFlow =
  app.sessionId !== null && app.hasToken
    ? createOrdersFlow(app.client, app.sessionId, (error) => sessionFlow?.markInvalid(error))
    : null
const ordersState = computed(() => ordersFlow?.state.value ?? null)
const view = ref<'menu' | 'orders'>('menu')

function showOrders() {
  view.value = 'orders'
  void ordersFlow?.load()
}

const sessionState = computed(() => sessionFlow?.state.value ?? null)
const session = computed(() => sessionState.value?.session ?? null)
const notice = computed(() => (session.value ? sessionNotice(session.value) : null))
const canOrder = computed(() => session.value?.canOrder === true)
const menuState = menuFlow.state
/** 有結果不明的送單時購物車內容鎖住，不能再加入，重送成功後才清空。 */
const pendingSend = computed(() => submitState.value?.pending != null)
const canAdd = computed(() => canOrder.value && !pendingSend.value)

const choosing = shallowRef<CustomerMenuItem | null>(null)
const dialogItem = computed(() => (choosing.value ? asMenuItem(choosing.value) : null))
const cartOpen = ref(false)
const added = ref('')
const addProblem = ref('')

function add(input: ItemInput) {
  const item = choosing.value
  if (!item) return
  choosing.value = null
  const problem = cart.add(item, input)
  addProblem.value = problem ?? ''
  added.value = problem ? '' : `已加入「${item.name}」`
}

function openCart() {
  added.value = ''
  addProblem.value = ''
  submitted.value = ''
  cartOpen.value = true
}

function afterSubmit(result: CustomerSubmitResult | null) {
  if (!result) return
  cart.clear()
  orderNote.value = ''
  cartOpen.value = false
  submitted.value = resultText(result)
  void ordersFlow?.load()
}

async function submitOrder() {
  if (submitFlow) afterSubmit(await submitFlow.submit(orderItems(cart.lines.value), orderNote.value))
}

async function retryOrder() {
  if (submitFlow) afterSubmit(await submitFlow.retry())
}

onMounted(async () => {
  if (!sessionFlow) return
  void menuFlow.load()
  void ordersFlow?.load()
  await sessionFlow.verify()
  // 不能點餐（過期、結帳中、已結束）時先顯示本桌訂單
  if (session.value && !session.value.canOrder) view.value = 'orders'
})
</script>

<template>
  <main>
    <template v-if="app.sessionId === null">
      <h1>顧客點餐</h1>
      <p class="message">網址不正確，請掃描桌上的 QR Code。</p>
    </template>

    <template v-else-if="!app.hasToken">
      <h1>顧客點餐</h1>
      <p class="message">請重新掃描桌上的 QR Code。</p>
      <p class="hint">為了安全，連結只在掃描後的這個頁面有效；重新整理或另開分頁都需要重新掃描。</p>
    </template>

    <template v-else-if="sessionState">
      <p v-if="sessionState.invalid" role="alert" class="message invalid">連結無效，請洽服務人員</p>
      <template v-else>
        <header>
          <h1>{{ session ? `桌號 ${session.tableNo}` : '顧客點餐' }}</h1>
          <span v-if="session?.serviceChargeEnabled" class="hint">另收服務費</span>
        </header>
        <ErrorNotice :failure="sessionState.failure">
          <p><button type="button" @click="sessionFlow?.verify()">重試</button></p>
        </ErrorNotice>
        <p v-if="!session && sessionState.loading" role="status">載入中…</p>
        <div v-if="notice" role="status" class="notice">
          <p>{{ notice }}</p>
          <button type="button" :disabled="sessionState.loading" @click="sessionFlow?.verify()">重新確認狀態</button>
        </div>

        <nav class="tabs" aria-label="頁面">
          <button type="button" :class="{ active: view === 'menu' }" :aria-pressed="view === 'menu'" @click="view = 'menu'">
            點餐
          </button>
          <button type="button" :class="{ active: view === 'orders' }" :aria-pressed="view === 'orders'" @click="showOrders">
            本桌訂單
          </button>
        </nav>

        <template v-if="view === 'menu'">
          <ErrorNotice :failure="menuState.failure">
            <p><button type="button" @click="menuFlow.load()">重新載入菜單</button></p>
          </ErrorNotice>
          <p v-if="menuState.loading && !menuState.loaded" role="status">菜單載入中…</p>
          <p v-else-if="menuState.loaded && !menuState.categories.length" class="hint">目前沒有可點的品項</p>
          <CustomerMenu :categories="menuState.categories" :can-order="canAdd" @choose="choosing = $event" />
        </template>
        <OrdersView
          v-else-if="ordersState"
          :orders="ordersState.orders"
          :loading="ordersState.loading"
          :loaded="ordersState.loaded"
          :failure="ordersState.failure"
          @refresh="ordersFlow?.load()"
        />

        <div v-if="cartLines.length || addProblem || submitted" class="cart-bar">
          <span v-if="pendingSend" role="alert" class="problem">上次送單結果不明，請打開購物車按「重新送出」</span>
          <span v-else-if="addProblem" role="alert" class="problem">{{ addProblem }}</span>
          <span v-else-if="submitted" role="status" class="done">{{ submitted }}</span>
          <span v-else role="status">{{ added }}</span>
          <button v-if="cartLines.length" type="button" class="primary" @click="openCart">
            購物車（{{ cartLines.length }} 項）
          </button>
        </div>

        <CartPanel
          v-if="cartOpen && submitState"
          v-model:note="orderNote"
          :cart="cart"
          :categories="menuState.categories"
          :can-order="canOrder"
          :busy="submitState.busy"
          :pending="submitState.pending !== null"
          :failure="submitState.failure"
          @close="cartOpen = false"
          @submit="submitOrder"
          @retry="retryOrder"
        />
        <ItemDialog v-if="dialogItem" :item="dialogItem" :busy="false" @cancel="choosing = null" @save="add" />
      </template>
    </template>
  </main>
</template>

<style>
body {
  margin: 0;
  font-family: system-ui, 'Microsoft JhengHei', sans-serif;
}
button {
  min-height: 2.75rem;
  padding: 0.4rem 0.9rem;
  font-size: 1rem;
}
</style>

<style scoped>
main {
  max-width: 40rem;
  margin: 0 auto;
  padding: 0.75rem 0.75rem 5rem;
  font-size: 1.05rem;
}
header {
  display: flex;
  gap: 0.75rem;
  align-items: baseline;
}
h1 {
  margin: 0.25rem 0;
  font-size: 1.5rem;
}
.message {
  margin-top: 2rem;
  font-size: 1.3rem;
  text-align: center;
}
.invalid {
  color: #b00020;
  font-weight: bold;
}
.notice {
  padding: 0.6rem;
  border: 2px solid #e65100;
  background: #fff3e0;
  font-weight: bold;
}
.hint {
  color: #555;
}
.cart-bar {
  position: fixed;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 1;
  display: flex;
  gap: 0.75rem;
  align-items: center;
  justify-content: flex-end;
  padding: 0.6rem 0.75rem;
  background: #fff;
  border-top: 1px solid #ccc;
}
.cart-bar span {
  flex: 1;
}
.primary {
  background: #1565c0;
  color: #fff;
  border: none;
  border-radius: 0.4rem;
  font-weight: bold;
}
.problem {
  color: #b00020;
  font-weight: bold;
}
.done {
  color: #1b5e20;
  font-weight: bold;
}
.tabs {
  display: flex;
  gap: 0.5rem;
  margin: 0.5rem 0;
}
.tabs button {
  flex: 1;
  background: #eee;
  border: 1px solid #bbb;
  border-radius: 0.4rem;
}
.tabs .active {
  background: #1565c0;
  color: #fff;
  border-color: #1565c0;
  font-weight: bold;
}
</style>
