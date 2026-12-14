<script setup lang="ts">
import { computed, inject, nextTick, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import UnlockGate from '../../shared/unlock/UnlockGate.vue'
import { boardSize, clampScale, fitScale, pinchScale } from '../tables/tables'
import type { TableView } from '../types'
import {
  createLayoutFlow,
  equalSides,
  moveTo,
  newTablePosition,
  parseTableForm,
  resizeTo,
  SHAPE_LABELS,
  tableChanges,
  type TableForm,
  type TableShape,
} from './layout'

const { unlock } = inject(DEVICE_APP)!
const flow = createLayoutFlow(unlock)
const state = computed(() => flow.state.value)
const SHAPES: TableShape[] = ['SQUARE', 'ROUND', 'RECTANGLE']
/** 版面右方與下方多留的空間，讓桌位可以往外拖。 */
const MARGIN = 200

const viewport = ref<HTMLElement | null>(null)
const scale = ref(1)
let fitted = false

// 解鎖後（含解鎖失效又重新解鎖）載入；第一次載入時縮放到放得下
watch(
  () => unlock.isUnlocked('TABLE_LAYOUT'),
  async (unlocked) => {
    if (!unlocked) return
    await flow.load()
    if (!fitted && viewport.value) {
      fitted = true
      await nextTick()
      if (viewport.value) scale.value = fitScale(viewport.value.clientWidth, boardSize(state.value.tables).width)
    }
  },
  { immediate: true },
)

// ---- 拖曳中的暫時位置與大小（放開後才送出） ----
interface Preview {
  id: number
  x: number
  y: number
  width: number
  height: number
}
const preview = ref<Preview | null>(null)
const tables = computed(() =>
  state.value.tables.map((table) => (preview.value?.id === table.id ? { ...table, ...preview.value } : table)),
)
const size = computed(() => {
  const content = boardSize(tables.value)
  return { width: content.width + MARGIN, height: content.height + MARGIN }
})

// ---- 選取與表單 ----
const selectedId = ref<number | null>(null)
const creating = ref(false)
const confirmDelete = ref(false)
const notice = ref('')
const selected = computed(() => state.value.tables.find((table) => table.id === selectedId.value) ?? null)
const emptyForm = (): TableForm => ({ tableNo: '', capacity: '4', shape: 'SQUARE', width: '80', height: '80', area: '' })
const toForm = (table: TableView): TableForm => ({
  tableNo: table.tableNo,
  capacity: String(table.capacity),
  shape: table.shape,
  width: String(table.width),
  height: String(table.height),
  area: table.area,
})
const form = ref<TableForm>(emptyForm())
const parsed = computed(() => parseTableForm(form.value))
const formChanges = computed(() =>
  selected.value && parsed.value.ok ? tableChanges(selected.value, parsed.value.value) : null,
)

// 選到的桌位或它在伺服器上的資料變了，表單就重設；只是重新載入、資料沒變則保留正在輸入的內容
watch(
  () => (selected.value ? JSON.stringify(selected.value) : null),
  () => {
    if (selected.value && !creating.value) form.value = toForm(selected.value)
  },
)

function select(table: TableView | null) {
  selectedId.value = table?.id ?? null
  creating.value = false
  confirmDelete.value = false
  flow.clear()
  if (table) form.value = toForm(table)
}

function startCreate() {
  select(null)
  creating.value = true
  notice.value = ''
  form.value = emptyForm()
}

async function save() {
  const result = parsed.value
  if (!result.ok) return
  notice.value = ''
  if (creating.value) {
    const fields = { ...result.value, ...newTablePosition(state.value.tables) }
    if ((await flow.create(fields)) === 'done') {
      notice.value = `已新增桌位 ${fields.tableNo}，可拖曳到想要的位置`
      select(state.value.tables.find((table) => table.tableNo === fields.tableNo) ?? null)
    }
  } else if (selected.value && formChanges.value) {
    if ((await flow.update(selected.value.id, formChanges.value)) === 'done') notice.value = '已儲存'
  }
}

async function remove() {
  const table = selected.value
  if (!table) return
  if ((await flow.remove(table.id)) === 'done') {
    notice.value = `已刪除桌位 ${table.tableNo}`
    select(null)
  }
  confirmDelete.value = false
}

// ---- 拖曳移動、拖曳右下角縮放、兩指縮放畫面 ----
interface Gesture {
  kind: 'move' | 'resize'
  table: TableView
  pointerId: number
  startX: number
  startY: number
  moved: boolean
}
let gesture: Gesture | null = null
const pointers = new Map<number, { x: number; y: number }>()
let pinch: { distance: number; scale: number } | null = null

const distance = () => {
  const [a, b] = [...pointers.values()]
  return Math.hypot(a.x - b.x, a.y - b.y)
}

/** 桌位上按下：選取；不是使用中就開始拖曳（按在右下角方塊上則是縮放）。 */
function pressTable(table: TableView, event: PointerEvent) {
  if (selectedId.value !== table.id || creating.value) select(table)
  // 已有其他手指按著時交給兩指縮放（同一個指標的殘留紀錄不算）
  const others = [...pointers.keys()].some((id) => id !== event.pointerId)
  if (table.inUse || state.value.busy || others) return
  const kind = (event.target as HTMLElement).dataset.handle ? 'resize' : 'move'
  gesture = { kind, table, pointerId: event.pointerId, startX: event.clientX, startY: event.clientY, moved: false }
  ;(event.currentTarget as HTMLElement).setPointerCapture?.(event.pointerId)
}

function pointerDown(event: PointerEvent) {
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY })
  if (pointers.size === 2) {
    gesture = null
    preview.value = null
    pinch = { distance: distance(), scale: scale.value }
  }
}

function pointerMove(event: PointerEvent) {
  if (!pointers.has(event.pointerId)) return
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY })
  if (pinch && pointers.size === 2) {
    scale.value = pinchScale(pinch.scale, pinch.distance, distance())
    return
  }
  const current = gesture
  if (!current || current.pointerId !== event.pointerId) return
  const dx = event.clientX - current.startX
  const dy = event.clientY - current.startY
  // 小於 5 像素視為點一下，不算拖曳
  if (!current.moved && Math.hypot(dx, dy) < 5) return
  current.moved = true
  const table = current.table
  preview.value =
    current.kind === 'move'
      ? { id: table.id, ...moveTo(table, dx, dy, scale.value), width: table.width, height: table.height }
      : { id: table.id, x: table.x, y: table.y, ...resizeTo(table.shape, table, dx, dy, scale.value) }
}

async function pointerUp(event: PointerEvent) {
  pointers.delete(event.pointerId)
  if (pointers.size < 2) pinch = null
  const current = gesture
  if (!current || current.pointerId !== event.pointerId) return
  gesture = null
  const moved = preview.value
  const changes =
    current.moved && moved
      ? tableChanges(current.table, { x: moved.x, y: moved.y, width: moved.width, height: moved.height })
      : null
  if (changes) {
    notice.value = ''
    await flow.update(current.table.id, changes)
  }
  // 成功後伺服器資料已是新位置；失敗時已重新載入還原
  preview.value = null
}
</script>

<template>
  <UnlockGate need="TABLE_LAYOUT">
    <section>
      <RouterLink to="/admin">← 管理</RouterLink>
      <div class="toolbar">
        <h2>桌位版面</h2>
        <button type="button" class="primary" :disabled="state.busy" @click="startCreate">新增桌位</button>
        <button type="button" aria-label="縮小" @click="scale = clampScale(scale / 1.2)">－</button>
        <button type="button" aria-label="放大" @click="scale = clampScale(scale * 1.2)">＋</button>
        <button type="button" :disabled="state.busy" @click="flow.load()">重新整理</button>
      </div>
      <p class="hint">
        拖曳桌位可移動位置，選取後拖曳右下角的方塊可調整大小，放開即儲存；兩指可縮放畫面。使用中的桌位不能修改或刪除。
      </p>
      <ErrorNotice :failure="state.failure" />
      <p v-if="notice" role="status" class="done">{{ notice }}</p>

      <div
        ref="viewport"
        class="viewport"
        @pointerdown="pointerDown"
        @pointermove="pointerMove"
        @pointerup="pointerUp"
        @pointercancel="pointerUp"
        @pointerleave="pointerUp"
      >
        <div :style="{ width: `${size.width * scale}px`, height: `${size.height * scale}px` }">
          <div
            class="canvas"
            :style="{ width: `${size.width}px`, height: `${size.height}px`, transform: `scale(${scale})` }"
            @click.self="select(null)"
          >
            <div
              v-for="table in tables"
              :key="table.id"
              role="button"
              tabindex="0"
              :aria-label="`桌位 ${table.tableNo}`"
              :class="['table', table.shape.toLowerCase(), { busy: table.inUse, selected: table.id === selectedId }]"
              :style="{
                left: `${table.x}px`,
                top: `${table.y}px`,
                width: `${table.width}px`,
                height: `${table.height}px`,
              }"
              @pointerdown="pressTable(table, $event)"
              @keydown.enter.prevent="select(table)"
              @keydown.space.prevent="select(table)"
            >
              <strong>{{ table.tableNo }}</strong>
              <span>{{ table.capacity }} 人</span>
              <span v-if="table.inUse">使用中</span>
              <span v-if="table.id === selectedId && !table.inUse" class="handle" data-handle="1" aria-hidden="true" />
            </div>
          </div>
        </div>
      </div>

      <div v-if="creating || selected" class="panel">
        <h3 v-if="creating">新增桌位</h3>
        <h3 v-else-if="selected">桌位 {{ selected.tableNo }}（{{ selected.x }}, {{ selected.y }}）</h3>
        <p v-if="selected?.inUse" class="warning">使用中，不能修改或刪除。</p>
        <fieldset :disabled="state.busy || !!selected?.inUse">
          <label>桌號 <input v-model="form.tableNo" maxlength="20" /></label>
          <label>人數 <input v-model="form.capacity" class="number" inputmode="numeric" /></label>
          <label>
            形狀
            <select v-model="form.shape">
              <option v-for="shape in SHAPES" :key="shape" :value="shape">{{ SHAPE_LABELS[shape] }}</option>
            </select>
          </label>
          <template v-if="equalSides(form.shape)">
            <label>大小 <input v-model="form.width" class="number" inputmode="numeric" /></label>
          </template>
          <template v-else>
            <label>寬 <input v-model="form.width" class="number" inputmode="numeric" /></label>
            <label>高 <input v-model="form.height" class="number" inputmode="numeric" /></label>
          </template>
          <label>區域 <input v-model="form.area" maxlength="32" placeholder="可留空" /></label>
        </fieldset>
        <p v-if="!parsed.ok" class="warning">{{ parsed.message }}</p>
        <div class="row">
          <button
            type="button"
            class="primary"
            :disabled="state.busy || !parsed.ok || (!creating && (!formChanges || !!selected?.inUse))"
            @click="save"
          >
            {{ creating ? '建立' : '儲存' }}
          </button>
          <template v-if="selected && !creating && !selected.inUse">
            <button v-if="!confirmDelete" type="button" :disabled="state.busy" @click="confirmDelete = true">
              刪除這張桌
            </button>
            <button v-else type="button" class="danger" :disabled="state.busy" @click="remove">
              確定刪除 {{ selected.tableNo }}
            </button>
          </template>
          <button type="button" :disabled="state.busy" @click="select(null)">關閉</button>
        </div>
      </div>
    </section>
  </UnlockGate>
</template>

<style scoped>
.toolbar,
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
}
.toolbar h2 {
  margin-right: auto;
}
.hint {
  color: #555;
}
.done {
  font-weight: bold;
}
.warning {
  color: #b00020;
  font-weight: bold;
}
.viewport {
  overflow: auto;
  max-height: 60vh;
  border: 1px solid #ccc;
  touch-action: pan-x pan-y;
}
.canvas {
  position: relative;
  transform-origin: 0 0;
  background-image: linear-gradient(#eee 1px, transparent 1px), linear-gradient(90deg, #eee 1px, transparent 1px);
  background-size: 20px 20px;
}
.table {
  position: absolute;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  border: 2px solid #333;
  background: #fff;
  user-select: none;
  touch-action: none;
  cursor: grab;
}
.table.round {
  border-radius: 50%;
}
.table.busy {
  background: #ffd54f;
  cursor: not-allowed;
}
.table.selected {
  outline: 3px solid #1565c0;
}
.handle {
  position: absolute;
  right: -10px;
  bottom: -10px;
  width: 20px;
  height: 20px;
  background: #1565c0;
  cursor: nwse-resize;
}
.panel {
  margin-top: 1rem;
  padding-top: 0.5rem;
  border-top: 1px solid #ccc;
}
fieldset {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  border: none;
  padding: 0;
}
input,
select {
  font-size: 1.1rem;
  padding: 0.3rem;
}
.number {
  width: 5rem;
}
.primary {
  min-width: 8rem;
}
.danger {
  border-color: #b00020;
  color: #b00020;
}
</style>
