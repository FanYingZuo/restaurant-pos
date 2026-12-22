<script setup lang="ts">
import { computed, inject, onMounted, reactive, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { moveIdTo, useDragSort } from '../../shared/ui/dragSort'
import type { AdminOutcome } from './admin'
import {
  createMenuAdminFlow,
  moveId,
  parseMoney,
  parseText,
  STATIONS,
  unsellableReasons,
  type AdminCategory,
  type AdminItem,
  type Station,
} from './menu'
import MenuItemEditor from './MenuItemEditor.vue'

// 菜單管理只要裝置憑證（P8-5），不需要管理者解鎖
const { client } = inject(DEVICE_APP)!
const flow = createMenuAdminFlow(client)
const state = computed(() => flow.state.value)
const categories = computed(() => state.value.categories ?? [])

const notice = ref('')
/** 按過一次「刪除」、等待確認的項目。 */
const confirmKey = ref<string | null>(null)

async function run(action: () => Promise<AdminOutcome>, message = '已儲存'): Promise<boolean> {
  notice.value = ''
  confirmKey.value = null
  const done = (await action()) === 'done'
  if (done) notice.value = message
  return done
}

onMounted(() => void flow.load())

// ---- 分類 ----
const selectedId = ref<number | null>(null)
const selected = computed(() => categories.value.find((category) => category.id === selectedId.value) ?? null)
// 第一次載入或選到的分類被刪除時，改選第一個分類
watch(categories, (list) => {
  if (!list.some((category) => category.id === selectedId.value)) selectedId.value = list[0]?.id ?? null
})

function select(id: number) {
  selectedId.value = id
  confirmKey.value = null
  notice.value = ''
  flow.clear()
}

const newCategory = reactive({ name: '', active: true })
const newCategoryName = computed(() => parseText(newCategory.name, 50))

async function addCategory() {
  const name = newCategoryName.value
  if (name === null) return
  if (await run(() => flow.createCategory(name, newCategory.active), `已新增分類 ${name}`)) {
    newCategory.name = ''
    // 新分類排在最後；同名時選最後一個（剛建立的）
    selectedId.value = [...categories.value].reverse().find((category) => category.name === name)?.id ?? selectedId.value
  }
}

const categoryName = ref('')
watch(
  () => (selected.value ? `${selected.value.id}:${selected.value.name}` : ''),
  () => (categoryName.value = selected.value?.name ?? ''),
  { immediate: true },
)
const rename = computed(() => {
  const name = parseText(categoryName.value, 50)
  return selected.value && name !== null && name !== selected.value.name ? name : null
})

async function saveName(category: AdminCategory) {
  const name = rename.value
  if (name !== null) await run(() => flow.updateCategory(category.id, { name }))
}

const toggleCategory = (category: AdminCategory) =>
  run(
    () => flow.updateCategory(category.id, { active: !category.active }),
    category.active ? `已下架分類 ${category.name}` : `已上架分類 ${category.name}`,
  )

const removeCategory = (category: AdminCategory) =>
  run(() => flow.deleteCategory(category.id), `已刪除分類 ${category.name}`)

function moveCategory(id: number, delta: -1 | 1) {
  const ids = moveId(categories.value.map((category) => category.id), id, delta)
  if (ids) void run(() => flow.reorderCategories(ids), '已調整分類順序')
}

// 拖曳排序（卡 16.6，待決 #35）：放開後送出整串新順序，與上移／下移用同一個 API
const categoryDrag = useDragSort('categories', (id, targetId) => {
  const ids = moveIdTo(categories.value.map((category) => category.id), id, targetId)
  if (ids) void run(() => flow.reorderCategories(ids), '已調整分類順序')
})

/** 拖曳中的項目變淡；指到的目標加底色（指回自己不算）。 */
const dragClass = (drag: ReturnType<typeof useDragSort>, id: number) => ({
  dragging: drag.dragging === id,
  over: drag.dragging !== null && drag.dragging !== id && drag.over === id,
})

// ---- 品項 ----
const newItem = reactive({ name: '', price: '', station: 'K1' as Station, active: false })
const newItemInput = computed(() => {
  const name = parseText(newItem.name, 80)
  const price = parseMoney(newItem.price)
  return name !== null && price !== null ? { name, price } : null
})

async function addItem(category: AdminCategory) {
  const input = newItemInput.value
  if (!input) return
  const created = await run(
    () => flow.createItem({ categoryId: category.id, ...input, station: newItem.station, active: newItem.active }),
    `已新增品項 ${input.name}`,
  )
  if (created) Object.assign(newItem, { name: '', price: '' })
}

function moveItem(category: AdminCategory, id: number, delta: -1 | 1) {
  const ids = moveId(category.items.map((item) => item.id), id, delta)
  if (ids) void run(() => flow.reorderItems(category.id, ids), '已調整品項順序')
}

const itemDrag = useDragSort('items', (id, targetId) => {
  const category = selected.value
  const ids = category && moveIdTo(category.items.map((item) => item.id), id, targetId)
  if (category && ids) void run(() => flow.reorderItems(category.id, ids), '已調整品項順序')
})

const statusText = (category: AdminCategory, item: AdminItem) => {
  const reasons = unsellableReasons(category, item)
  return reasons.length ? reasons.join('、') : '可點'
}

// ---- 品項編輯視窗：每次重新載入後從菜單樹取最新資料 ----
const editingItemId = ref<number | null>(null)
const editing = computed(() => {
  const item = selected.value?.items.find((entry) => entry.id === editingItemId.value)
  return selected.value && item ? { category: selected.value, item } : null
})

function openEditor(item: AdminItem) {
  editingItemId.value = item.id
  confirmKey.value = null
  notice.value = ''
  flow.clear()
}

function closeEditor() {
  editingItemId.value = null
  flow.clear()
}
</script>

<template>
  <section>
    <RouterLink to="/admin">← 管理</RouterLink>
    <h2>菜單管理</h2>
    <p class="hint">
      「今日售完」到營業日結束為止，隔天自動恢復。品項要先下架才能刪除；分類要先刪光品項才能刪除；分類下仍有上架品項時不能下架分類。
    </p>
    <ErrorNotice v-if="!editing" :failure="state.failure">
      <p v-if="state.categories === null"><button type="button" @click="flow.load()">重試</button></p>
    </ErrorNotice>
    <p v-if="notice && !editing" role="status" class="done">{{ notice }}</p>
    <p v-if="state.categories === null && !state.failure" role="status">載入中…</p>

    <div v-if="state.categories" class="columns">
      <aside>
        <h3>分類</h3>
        <ul class="categories">
          <li
            v-for="(category, index) in categories"
            :key="category.id"
            :class="{ current: category.id === selectedId, ...dragClass(categoryDrag, category.id) }"
            data-sort-list="categories"
            :data-sort-id="category.id"
          >
            <button
              type="button"
              class="handle"
              :aria-label="`拖曳排序 ${category.name}`"
              :disabled="state.busy"
              @pointerdown="categoryDrag.down($event, category.id)"
              @pointermove="categoryDrag.move"
              @pointerup="categoryDrag.up"
              @pointercancel="categoryDrag.cancel"
            >
              ≡
            </button>
            <button type="button" class="pick" @click="select(category.id)">
              {{ category.name }}
              <small>{{ category.active ? '' : '（下架）' }}{{ category.items.length }} 項</small>
            </button>
            <button
              type="button"
              :aria-label="`上移 ${category.name}`"
              :disabled="state.busy || index === 0"
              @click="moveCategory(category.id, -1)"
            >
              ↑
            </button>
            <button
              type="button"
              :aria-label="`下移 ${category.name}`"
              :disabled="state.busy || index === categories.length - 1"
              @click="moveCategory(category.id, 1)"
            >
              ↓
            </button>
          </li>
        </ul>
        <form class="add" @submit.prevent="addCategory">
          <input v-model="newCategory.name" maxlength="50" placeholder="新分類名稱" aria-label="新分類名稱" />
          <label><input v-model="newCategory.active" type="checkbox" /> 上架</label>
          <button type="submit" :disabled="state.busy || newCategoryName === null">新增分類</button>
        </form>
      </aside>

      <div v-if="selected" class="detail">
        <div class="row">
          <input v-model="categoryName" maxlength="50" aria-label="分類名稱" />
          <button type="button" :disabled="state.busy || rename === null" @click="saveName(selected)">儲存名稱</button>
          <button type="button" :disabled="state.busy" @click="toggleCategory(selected)">
            {{ selected.active ? '下架分類' : '上架分類' }}
          </button>
          <template v-if="selected.items.length === 0">
            <button
              v-if="confirmKey !== `category-${selected.id}`"
              type="button"
              :disabled="state.busy"
              @click="confirmKey = `category-${selected.id}`"
            >
              刪除分類
            </button>
            <button
              v-else
              type="button"
              class="danger"
              :disabled="state.busy"
              @click="removeCategory(selected)"
            >
              確定刪除分類 {{ selected.name }}
            </button>
          </template>
        </div>

        <p v-if="!selected.items.length" class="hint">這個分類還沒有品項。</p>
        <div v-else class="scroll">
          <table>
            <thead>
              <tr><th>順序</th><th>圖片</th><th>名稱</th><th>價格</th><th>站別</th><th>狀態</th><th></th></tr>
            </thead>
            <tbody>
              <tr
                v-for="(item, index) in selected.items"
                :key="item.id"
                :class="{ off: !item.sellable, ...dragClass(itemDrag, item.id) }"
                data-sort-list="items"
                :data-sort-id="item.id"
              >
                <td class="nowrap">
                  <button
                    type="button"
                    class="handle"
                    :aria-label="`拖曳排序 ${item.name}`"
                    :disabled="state.busy"
                    @pointerdown="itemDrag.down($event, item.id)"
                    @pointermove="itemDrag.move"
                    @pointerup="itemDrag.up"
                    @pointercancel="itemDrag.cancel"
                  >
                    ≡
                  </button>
                  <button
                    type="button"
                    :aria-label="`上移 ${item.name}`"
                    :disabled="state.busy || index === 0"
                    @click="moveItem(selected!, item.id, -1)"
                  >
                    ↑
                  </button>
                  <button
                    type="button"
                    :aria-label="`下移 ${item.name}`"
                    :disabled="state.busy || index === selected.items.length - 1"
                    @click="moveItem(selected!, item.id, 1)"
                  >
                    ↓
                  </button>
                </td>
                <td>
                  <img v-if="item.imageKey" class="thumb" :src="`/api/customer/images/${item.imageKey}`" alt="" />
                </td>
                <td>{{ item.name }}<small v-if="item.modifierGroups.length">（{{ item.modifierGroups.length }} 個選項群組）</small></td>
                <td>${{ item.price }}</td>
                <td>{{ item.station }}</td>
                <td :class="{ warning: !item.sellable }">{{ statusText(selected, item) }}</td>
                <td>
                  <div class="actions">
                    <button
                      type="button"
                      :disabled="state.busy"
                      @click="run(() => flow.setSoldOut(item.id, !item.soldOut), item.soldOut ? `已恢復供應 ${item.name}` : `已設為今日售完 ${item.name}`)"
                    >
                      {{ item.soldOut ? '恢復供應' : '今日售完' }}
                    </button>
                    <button
                      type="button"
                      :disabled="state.busy"
                      @click="run(() => flow.updateItem(item.id, { active: !item.active }), item.active ? `已下架 ${item.name}` : `已上架 ${item.name}`)"
                    >
                      {{ item.active ? '下架' : '上架' }}
                    </button>
                    <button type="button" :disabled="state.busy" @click="openEditor(item)">編輯</button>
                    <template v-if="!item.active">
                      <button
                        v-if="confirmKey !== `item-${item.id}`"
                        type="button"
                        :disabled="state.busy"
                        @click="confirmKey = `item-${item.id}`"
                      >
                        刪除
                      </button>
                      <button
                        v-else
                        type="button"
                        class="danger"
                        :disabled="state.busy"
                        @click="run(() => flow.deleteItem(item.id), `已刪除品項 ${item.name}`)"
                      >
                        確定刪除
                      </button>
                    </template>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <form class="add" @submit.prevent="addItem(selected)">
          <input v-model="newItem.name" maxlength="80" placeholder="新品項名稱" aria-label="新品項名稱" />
          <input v-model="newItem.price" class="number" inputmode="numeric" placeholder="價格" aria-label="價格" />
          <select v-model="newItem.station" aria-label="站別">
            <option v-for="station in STATIONS" :key="station" :value="station">{{ station }}</option>
          </select>
          <label><input v-model="newItem.active" type="checkbox" /> 建立後立即上架</label>
          <button type="submit" :disabled="state.busy || newItemInput === null">新增品項</button>
        </form>
        <p class="hint">價格為 0～9,999,999 的整數。新品項預設下架，可先設定選項與圖片再上架。</p>
      </div>
      <p v-else class="hint">還沒有分類，請先新增分類。</p>
    </div>

    <MenuItemEditor
      v-if="editing"
      :flow="flow"
      :category="editing.category"
      :item="editing.item"
      @close="closeEditor"
    />
  </section>
</template>

<style scoped>
.hint {
  color: #555;
}
.done {
  font-weight: bold;
}
.warning {
  color: #b00020;
}
.columns {
  display: flex;
  flex-wrap: wrap;
  gap: 1.5rem;
  align-items: flex-start;
}
aside {
  flex: 0 1 18rem;
}
.detail {
  flex: 1 1 32rem;
  min-width: 0;
}
.categories {
  list-style: none;
  padding: 0;
}
.categories li {
  display: flex;
  gap: 0.3rem;
  margin-bottom: 0.3rem;
}
.categories .pick {
  flex: 1;
  text-align: left;
}
.categories li.current .pick {
  font-weight: bold;
  outline: 2px solid #1565c0;
}
.row,
.add {
  display: flex;
  flex-wrap: wrap;
  gap: 0.6rem;
  align-items: center;
  margin: 0.5rem 0;
}
.scroll {
  overflow-x: auto;
}
table {
  border-collapse: collapse;
}
th,
td {
  padding: 0.35rem 0.6rem 0.35rem 0;
  border-bottom: 1px solid #ddd;
  text-align: left;
}
tr.off td {
  color: #777;
}
/* 拖曳排序（卡 16.6）：把手不讓瀏覽器拿去捲動或選字 */
.handle {
  cursor: grab;
  touch-action: none;
  user-select: none;
}
.dragging {
  opacity: 0.5;
}
li.over,
tr.over td {
  background: #e3f2fd;
}
.nowrap {
  white-space: nowrap;
}
.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
}
.thumb {
  width: 3rem;
  height: 3rem;
  object-fit: cover;
}
input,
select {
  font-size: 1.05rem;
  padding: 0.25rem;
}
.number {
  width: 6rem;
}
.danger {
  border-color: #b00020;
  color: #b00020;
}
</style>
