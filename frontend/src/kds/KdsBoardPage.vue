<script setup lang="ts">
import { computed, inject, onUnmounted, ref, shallowRef, watch } from 'vue'
import { DEVICE_APP } from '../shared/device/deviceApp'
import ErrorNotice from '../shared/ui/ErrorNotice.vue'
import { createKdsBoardFlow, loadStation, saveStation, STATIONS, STATUS_LABELS, timeText, type Station } from './board'
import { createKdsRealtime, socketUrl, type RealtimeStatus } from './realtime'

const device = inject(DEVICE_APP)!
const deviceName = device.store.load()?.name ?? ''

/** 平板開啟時選擇站別並記住（K1 畫面清單）。 */
const station = ref<Station | null>(loadStation(device.storage))
const flow = shallowRef<ReturnType<typeof createKdsBoardFlow> | null>(null)
const connection = ref<RealtimeStatus>('connecting')
let realtime: ReturnType<typeof createKdsRealtime> | null = null

/** 換站別：停掉舊站的流程與連線，載入新站並連上 /topic/kds/{站別}（K2 即時更新）。 */
function stopCurrent() {
  realtime?.stop()
  realtime = null
  flow.value?.dispose()
  flow.value = null
}

watch(
  station,
  (value) => {
    stopCurrent()
    if (!value) return
    const current = createKdsBoardFlow(device.client, value)
    flow.value = current
    void current.load()
    realtime = createKdsRealtime({
      url: socketUrl(window.location),
      host: window.location.host,
      station: value,
      token: () => device.store.load()?.deviceToken ?? null,
      onMessage: (message) => current.receive(message),
      onReload: () => void current.load(),
      // 被拒時以 REST 確認：憑證失效會由 API 用戶端轉回配對頁
      onRejected: () => void current.load(),
      onStatus: (status) => (connection.value = status),
    })
    realtime.start()
  },
  { immediate: true },
)

function choose(value: Station) {
  saveStation(device.storage, value)
  station.value = value
}

const state = computed(() => flow.value?.state.value ?? null)
const items = computed(() => state.value?.board.items ?? [])
const pendingCount = computed(() => items.value.filter((item) => item.status === 'PENDING').length)
const cookingCount = computed(() => items.value.filter((item) => item.status === 'IN_PROGRESS').length)
const busy = (orderItemId: number) => state.value?.pending.includes(orderItemId) ?? false
const modifierText = (name: string, quantity: number) => (quantity > 1 ? `${name}×${quantity}` : name)

const CONNECTION_TEXT: Record<RealtimeStatus, string> = {
  connecting: '連線中…',
  connected: '即時更新中',
  disconnected: '即時連線中斷，重新連線中（仍每 60 秒自動更新）',
}

onUnmounted(stopCurrent)
</script>

<template>
  <main>
    <section v-if="station === null" class="choose">
      <h1>廚房 KDS</h1>
      <p>請選擇這台平板負責的站別（之後可在上方切換）：</p>
      <div class="row">
        <button v-for="item in STATIONS" :key="item" type="button" class="big" @click="choose(item)">{{ item }}</button>
      </div>
      <p class="hint">裝置名稱：{{ deviceName }}</p>
    </section>

    <template v-else-if="flow && state">
      <header class="toolbar">
        <h1>廚房 {{ station }}</h1>
        <div class="stations" role="group" aria-label="切換站別">
          <button
            v-for="item in STATIONS"
            :key="item"
            type="button"
            :class="{ current: item === station }"
            :aria-pressed="item === station"
            @click="choose(item)"
          >
            {{ item }}
          </button>
        </div>
        <span class="counts">待處理 {{ pendingCount }}・製作中 {{ cookingCount }}</span>
        <span :class="['connection', connection]" role="status">{{ CONNECTION_TEXT[connection] }}</span>
        <button type="button" :disabled="state.loading" @click="flow.load()">重新整理</button>
        <span class="hint">{{ deviceName }}</span>
      </header>

      <ErrorNotice :failure="state.loadFailure">
        <p>畫面顯示的是上次成功載入的清單。<button type="button" @click="flow.load()">重試</button></p>
      </ErrorNotice>
      <ErrorNotice :failure="state.failure">
        <p><button type="button" @click="flow.clearFailure()">知道了</button></p>
      </ErrorNotice>

      <p v-if="!state.loaded && state.loading" role="status">載入中…</p>
      <p v-else-if="state.loaded && !items.length" class="empty">目前沒有待處理的品項。</p>

      <ol class="cards">
        <li v-for="item in items" :key="item.orderItemId" :class="['card', item.status.toLowerCase()]">
          <div class="head">
            <strong class="table">桌 {{ item.tableNo }}</strong>
            <span>第 {{ item.batchNo }} 批</span>
            <span>{{ timeText(item.submittedAt) }}</span>
            <span class="status">{{ STATUS_LABELS[item.status] }}</span>
          </div>
          <p class="name">{{ item.name }} <span class="quantity">×{{ item.quantity }}</span></p>
          <p v-if="item.modifiers.length" class="modifiers">
            {{ item.modifiers.map((modifier) => modifierText(modifier.name, modifier.quantity)).join('、') }}
          </p>
          <p v-if="item.note" class="note">備註：{{ item.note }}</p>
          <p v-if="item.orderNote" class="order-note">整單備註：{{ item.orderNote }}</p>
          <div class="actions">
            <button
              v-if="item.status === 'PENDING'"
              type="button"
              :disabled="busy(item.orderItemId)"
              @click="flow.start(item.orderItemId)"
            >
              開始製作
            </button>
            <button
              type="button"
              class="done"
              :disabled="busy(item.orderItemId)"
              @click="flow.complete(item.orderItemId)"
            >
              完成
            </button>
          </div>
        </li>
      </ol>
    </template>
  </main>
</template>

<style scoped>
main {
  padding: 0.75rem;
  font-size: 1.1rem;
}
.choose {
  text-align: center;
}
.row {
  display: flex;
  justify-content: center;
  gap: 2rem;
}
.big {
  min-width: 10rem;
  padding: 2rem;
  font-size: 2.5rem;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 1rem;
  align-items: center;
}
.toolbar h1 {
  margin: 0;
}
.stations {
  display: flex;
  gap: 0.25rem;
}
.stations button {
  min-width: 4rem;
  padding: 0.5rem 1rem;
  font-size: 1.2rem;
}
.stations .current {
  font-weight: bold;
  outline: 3px solid #1565c0;
}
.counts {
  font-weight: bold;
}
.connection.connected {
  color: #2e7d32;
}
.connection.disconnected {
  color: #b00020;
  font-weight: bold;
}
.hint {
  color: #555;
}
.empty {
  margin-top: 2rem;
  font-size: 1.4rem;
  text-align: center;
}
.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(16rem, 1fr));
  gap: 0.75rem;
  list-style: none;
  margin: 0.75rem 0 0;
  padding: 0;
}
.card {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  padding: 0.75rem;
  border: 2px solid #333;
  background: #fff;
}
.card.in_progress {
  border-color: #e65100;
  background: #fff3e0;
}
.head {
  display: flex;
  flex-wrap: wrap;
  gap: 0.6rem;
  align-items: baseline;
}
.table {
  font-size: 1.5rem;
}
.status {
  margin-left: auto;
  font-weight: bold;
}
.in_progress .status {
  color: #e65100;
}
.card p {
  margin: 0;
}
.name {
  font-size: 1.5rem;
  font-weight: bold;
}
.quantity {
  color: #b00020;
}
.note,
.order-note {
  color: #b00020;
  font-weight: bold;
}
.actions {
  display: flex;
  gap: 0.5rem;
  margin-top: auto;
  padding-top: 0.5rem;
}
.actions button {
  flex: 1;
  padding: 0.9rem 0.5rem;
  font-size: 1.2rem;
}
.actions .done {
  font-weight: bold;
}
</style>
