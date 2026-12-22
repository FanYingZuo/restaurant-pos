<script setup lang="ts">
import { computed, inject, nextTick, onMounted, ref, useTemplateRef } from 'vue'
import { useRouter } from 'vue-router'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ConfirmDialog from '../../shared/ui/ConfirmDialog.vue'
import { createDragSort, sortIdAt } from '../../shared/ui/dragSort'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { SessionSummary, TableView } from '../types'
import {
  boardSize,
  canMoveTo,
  clampScale,
  fitScale,
  isDrag,
  loadBoard,
  loadSubtotals,
  moveSession,
  openTable,
  parseGuestCount,
  pinchScale,
} from './tables'

const client = inject(DEVICE_APP)!.client
const router = useRouter()

const tables = ref<TableView[]>([])
const pending = ref<SessionSummary[]>([])
const subtotals = ref<Record<number, number>>({})
const loading = ref(true)
const loadFailure = ref<Failure | null>(null)

const scale = ref(1)
const viewport = useTemplateRef<HTMLDivElement>('viewport')
const size = computed(() => boardSize(tables.value))
let fitted = false

const choosing = ref<TableView | null>(null)
const guests = ref('2')
const opening = ref(false)
const openFailure = ref<Failure | null>(null)

async function load() {
  loading.value = true
  loadFailure.value = null
  try {
    const board = await loadBoard(client)
    tables.value = board.tables
    pending.value = board.pending
    await nextTick()
    if (!fitted && viewport.value && board.tables.length) {
      scale.value = fitScale(viewport.value.clientWidth, size.value.width)
      fitted = true
    }
    subtotals.value = await loadSubtotals(client, board.tables)
  } catch (error) {
    loadFailure.value = toFailure(error)
  } finally {
    loading.value = false
  }
}

function select(table: TableView) {
  if (suppressClick) {
    suppressClick = false // 拖曳放開後瀏覽器仍會送出 click，不要因此進入用餐詳情
    return
  }
  openFailure.value = null
  if (table.session) {
    void router.push(`/sessions/${table.session.id}`)
  } else {
    choosing.value = table
    guests.value = '2'
  }
}

async function confirmOpen() {
  const table = choosing.value
  const count = parseGuestCount(guests.value)
  if (!table || count === null || opening.value) return
  opening.value = true
  const result = await openTable(client, table.id, count)
  opening.value = false
  if (result.ok) {
    void router.push({ path: `/sessions/${result.sessionId}`, query: { qr: '1' } })
    return
  }
  openFailure.value = result.failure
  if (result.reload) {
    choosing.value = null
    await load()
  }
}

function step(delta: number) {
  const count = (parseGuestCount(guests.value) ?? 1) + delta
  guests.value = String(Math.min(99, Math.max(1, count)))
}

// 兩指縮放
const pointers = new Map<number, { x: number; y: number }>()
let pinch: { distance: number; scale: number } | null = null

const distance = () => {
  const [a, b] = [...pointers.values()]
  return Math.hypot(a.x - b.x, a.y - b.y)
}

function pointerDown(event: PointerEvent) {
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY })
  if (pointers.size === 2) pinch = { distance: distance(), scale: scale.value }
}

function pointerMove(event: PointerEvent) {
  if (!pointers.has(event.pointerId)) return
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY })
  if (pinch && pointers.size === 2) scale.value = pinchScale(pinch.scale, pinch.distance, distance())
}

function pointerUp(event: PointerEvent) {
  pointers.delete(event.pointerId)
  if (pointers.size < 2) pinch = null
}

// ---- 拖曳換桌（卡 16.7，待決 #37） ----
// 按住使用中、非結帳中的桌，移動超過 10 像素才開始拖曳（沒移動仍是點一下）；拖到空桌放開 → 確認後換桌。
const tableById = (id: number | null) => tables.value.find((t) => t.id === id) ?? null
const moveDrag = createDragSort({
  // 只把「可以換過去的空桌」當成目標
  hitTest: (x, y) => {
    const from = tableById(moveDrag.dragging.value)
    const to = tableById(sortIdAt(document.elementFromPoint(x, y), 'tables'))
    return from && to && canMoveTo(from, to) ? to.id : null
  },
  onDrop: (fromId, toId) => {
    const from = tableById(fromId)
    const to = tableById(toId)
    if (from && to) moving.value = { from, to }
  },
})
const draggingFrom = computed(() => tableById(moveDrag.dragging.value))
let press: { pointerId: number; tableId: number; x: number; y: number } | null = null
let suppressClick = false

const moving = ref<{ from: TableView; to: TableView } | null>(null)
const movingBusy = ref(false)
const moveFailure = ref<Failure | null>(null)

function tableDown(event: PointerEvent, table: TableView) {
  suppressClick = false
  // pointers 只有「其他」手指（看板的縮放處理在冒泡階段才加入這一指）
  if (event.button !== 0 || !table.session || table.session.checkoutInProgress || pointers.size > 0) return
  ;(event.currentTarget as Element).setPointerCapture(event.pointerId)
  press = { pointerId: event.pointerId, tableId: table.id, x: event.clientX, y: event.clientY }
}

function tableMove(event: PointerEvent) {
  if (!press || event.pointerId !== press.pointerId) return
  if (pointers.size > 1) {
    cancelMoveDrag() // 第二根手指放下：要縮放，不是換桌
    return
  }
  if (moveDrag.dragging.value === null) {
    if (!isDrag(press, { x: event.clientX, y: event.clientY })) return
    moveDrag.start(press.tableId)
  }
  moveDrag.move(event.clientX, event.clientY)
}

function tableUp(event: PointerEvent) {
  if (!press || event.pointerId !== press.pointerId) return
  if (moveDrag.dragging.value !== null) suppressClick = true
  press = null
  moveDrag.end()
}

function cancelMoveDrag() {
  press = null
  moveDrag.cancel()
}

async function confirmMove() {
  const target = moving.value
  if (!target?.from.session || movingBusy.value) return
  movingBusy.value = true
  const result = await moveSession(client, target.from.session.id, target.to.id)
  movingBusy.value = false
  moving.value = null
  moveFailure.value = result.ok ? null : result.failure
  await load()
}

onMounted(load)
</script>

<template>
  <section>
    <div class="toolbar">
      <h2>桌位</h2>
      <button type="button" :disabled="loading" @click="load">重新整理</button>
      <button type="button" aria-label="縮小" @click="scale = clampScale(scale / 1.2)">－</button>
      <button type="button" aria-label="放大" @click="scale = clampScale(scale * 1.2)">＋</button>
    </div>

    <ErrorNotice :failure="loadFailure">
      <p><button type="button" @click="load">重試</button></p>
    </ErrorNotice>
    <ErrorNotice :failure="openFailure" />
    <ErrorNotice :failure="moveFailure" />
    <p v-if="loading && !tables.length" role="status">載入中…</p>
    <p v-else-if="!tables.length && !loadFailure">目前沒有桌位。</p>
    <p v-else class="hint">換桌：按住使用中的桌，拖到空桌放開。</p>

    <div
      v-show="tables.length"
      ref="viewport"
      class="viewport"
      @pointerdown="pointerDown"
      @pointermove="pointerMove"
      @pointerup="pointerUp"
      @pointercancel="pointerUp"
      @pointerleave="pointerUp"
    >
      <div :style="{ width: `${size.width * scale}px`, height: `${size.height * scale}px` }">
        <div class="canvas" :style="{ transform: `scale(${scale})` }">
          <button
            v-for="table in tables"
            :key="table.id"
            type="button"
            :class="[
              'table',
              table.shape.toLowerCase(),
              {
                busy: table.inUse,
                movable: table.session && !table.session.checkoutInProgress,
                dragging: moveDrag.dragging.value === table.id,
                'drop-ok': draggingFrom !== null && canMoveTo(draggingFrom, table),
                'drop-target': moveDrag.over.value === table.id,
              },
            ]"
            data-sort-list="tables"
            :data-sort-id="table.id"
            :style="{
              left: `${table.x}px`,
              top: `${table.y}px`,
              width: `${table.width}px`,
              height: `${table.height}px`,
            }"
            @click="select(table)"
            @pointerdown="tableDown($event, table)"
            @pointermove="tableMove"
            @pointerup="tableUp"
            @pointercancel="cancelMoveDrag"
          >
            <strong>{{ table.tableNo }}</strong>
            <template v-if="table.session">
              <span>#{{ table.session.billNo }}</span>
              <span>{{ subtotals[table.session.id] === undefined ? '…' : `$${subtotals[table.session.id]}` }}</span>
              <span v-if="table.session.checkoutInProgress">結帳中</span>
            </template>
            <span v-else>空桌</span>
          </button>
        </div>
      </div>
    </div>

    <h3>待重新結帳（{{ pending.length }}）</h3>
    <ul>
      <li v-for="session in pending" :key="session.id">
        <button type="button" @click="router.push(`/sessions/${session.id}`)">
          {{ session.tableNo }}　帳單 #{{ session.billNo }}　{{ session.guestCount }} 人
        </button>
      </li>
    </ul>

    <ConfirmDialog
      v-if="moving"
      :title="`換桌：${moving.from.tableNo} → ${moving.to.tableNo}`"
      message="帳單號與已點的餐都會跟著換過去；有未完成餐點的廚房會收到換桌單。"
      confirm-label="確認換桌"
      :busy="movingBusy"
      @cancel="moving = null"
      @confirm="confirmMove"
    />

    <div v-if="choosing" class="backdrop">
      <form class="dialog" @submit.prevent="confirmOpen">
        <h3>開桌：{{ choosing.tableNo }}（可坐 {{ choosing.capacity }} 人）</h3>
        <label for="guest-count">用餐人數（1～99）</label>
        <div class="stepper">
          <button type="button" aria-label="減一人" @click="step(-1)">－</button>
          <input id="guest-count" v-model="guests" inputmode="numeric" />
          <button type="button" aria-label="加一人" @click="step(1)">＋</button>
        </div>
        <ErrorNotice :failure="openFailure" />
        <div class="stepper">
          <button type="button" :disabled="opening" @click="choosing = null">取消</button>
          <button type="submit" :disabled="opening || parseGuestCount(guests) === null">
            {{ opening ? '開桌中…' : '開桌' }}
          </button>
        </div>
      </form>
    </div>
  </section>
</template>

<style scoped src="../../shared/ui/dialog.css"></style>
<style scoped>
.toolbar,
.stepper {
  display: flex;
  gap: 0.75rem;
  align-items: center;
}
.toolbar h2 {
  margin-right: auto;
}
.viewport {
  overflow: auto;
  max-height: 65vh;
  border: 1px solid #999;
  touch-action: pan-x pan-y;
}
.canvas {
  position: relative;
  transform-origin: 0 0;
}
.table {
  position: absolute;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 0;
  padding: 0;
  overflow: hidden;
  border: 2px solid #555;
  background: #fff;
  font-size: 0.9rem;
}
.table.round {
  border-radius: 50%;
}
.table.busy {
  background: #ffd54f;
}
/* 拖曳換桌（卡 16.7）：手指按住使用中的桌可以拖，不讓瀏覽器拿去捲動 */
.table.movable {
  touch-action: none;
}
.table.dragging {
  opacity: 0.5;
}
.table.drop-ok {
  outline: 3px dashed #2e7d32;
}
.table.drop-target {
  outline: 3px solid #2e7d32;
  background: #c8e6c9;
}
.hint {
  color: #555;
  font-size: 0.9rem;
}
.dialog {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  /* 蓋過共用 dialog.css 的 1.25rem：本區塊排在它之後 */
  padding: 1.5rem;
}
.dialog input {
  width: 4rem;
  font-size: 1.5rem;
  text-align: center;
}
</style>
