<script setup lang="ts">
import { computed, inject, nextTick, onMounted, ref, useTemplateRef } from 'vue'
import { useRouter } from 'vue-router'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { SessionSummary, TableView } from '../types'
import {
  boardSize,
  clampScale,
  fitScale,
  loadBoard,
  loadSubtotals,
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
    <p v-if="loading && !tables.length" role="status">載入中…</p>
    <p v-else-if="!tables.length && !loadFailure">目前沒有桌位。</p>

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
            :class="['table', table.shape.toLowerCase(), { busy: table.inUse }]"
            :style="{
              left: `${table.x}px`,
              top: `${table.y}px`,
              width: `${table.width}px`,
              height: `${table.height}px`,
            }"
            @click="select(table)"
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
.backdrop {
  position: fixed;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgb(0 0 0 / 0.4);
}
.dialog {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  padding: 1.5rem;
  background: #fff;
}
.dialog input {
  width: 4rem;
  font-size: 1.5rem;
  text-align: center;
}
</style>
