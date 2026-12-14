<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { groupHint } from '../ordering/selection'
import type { AdminOutcome } from './admin'
import {
  changedFields,
  imageProblem,
  moveId,
  parseLimits,
  parseMoney,
  parseText,
  STATIONS,
  type AdminCategory,
  type AdminGroup,
  type AdminItem,
  type AdminModifier,
  type GroupFields,
  type ItemUpdate,
  type MenuAdminFlow,
  type ModifierFields,
  type Station,
} from './menu'

const props = defineProps<{ flow: MenuAdminFlow; category: AdminCategory; item: AdminItem }>()
const emit = defineEmits<{ close: [] }>()

const state = computed(() => props.flow.state.value)
const notice = ref('')
/** 按過一次「刪除」、等待確認的項目。 */
const confirmKey = ref<string | null>(null)
/** 正在編輯或新增的項目：group-編號、modifier-編號、new-group、new-modifier-群組編號。 */
const editKey = ref<string | null>(null)
const imageMessage = ref('')

async function run(action: () => Promise<AdminOutcome>, message = '已儲存'): Promise<boolean> {
  notice.value = ''
  confirmKey.value = null
  const done = (await action()) === 'done'
  if (done) notice.value = message
  return done
}

// ---- 基本資料 ----
const basic = reactive({ name: '', price: '', station: 'K1' as Station })
// 伺服器上的值變了才重設表單，重新載入但沒變時保留正在輸入的內容
watch(
  () => JSON.stringify([props.item.id, props.item.name, props.item.price, props.item.station]),
  () => Object.assign(basic, { name: props.item.name, price: String(props.item.price), station: props.item.station }),
  { immediate: true },
)
const basicParsed = computed(() => {
  const name = parseText(basic.name, 80)
  if (name === null) return { ok: false as const, message: '名稱要 1～80 字' }
  const price = parseMoney(basic.price)
  if (price === null) return { ok: false as const, message: '價格要 0～9,999,999 的整數' }
  return { ok: true as const, value: { name, price, station: basic.station } }
})
const basicChanges = computed(() =>
  basicParsed.value.ok ? changedFields<ItemUpdate>(props.item, basicParsed.value.value) : null,
)

async function saveBasic() {
  const changes = basicChanges.value
  if (changes) await run(() => props.flow.updateItem(props.item.id, changes), '已儲存品項資料')
}

// ---- 圖片 ----
async function onImage(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  imageMessage.value = imageProblem(file) ?? ''
  if (!imageMessage.value) await run(() => props.flow.uploadImage(props.item.id, file), '已更新圖片')
}

// ---- 選項群組與選項 ----
const groupForm = reactive({ name: '', min: '0', max: '1', allowDuplicate: false })
const modifierForm = reactive({ name: '', price: '0' })

const groupParsed = computed(() => {
  const name = parseText(groupForm.name, 50)
  if (name === null) return { ok: false as const, message: '名稱要 1～50 字' }
  const limits = parseLimits(groupForm.min, groupForm.max)
  if (!limits.ok) return limits
  return { ok: true as const, value: { name, ...limits.value, allowDuplicate: groupForm.allowDuplicate } }
})
const modifierParsed = computed(() => {
  const name = parseText(modifierForm.name, 50)
  if (name === null) return { ok: false as const, message: '名稱要 1～50 字' }
  const priceDelta = parseMoney(modifierForm.price)
  if (priceDelta === null) return { ok: false as const, message: '加價要 0～9,999,999 的整數' }
  return { ok: true as const, value: { name, priceDelta } }
})

function startGroup(group?: AdminGroup) {
  confirmKey.value = null
  editKey.value = group ? `group-${group.id}` : 'new-group'
  Object.assign(
    groupForm,
    group
      ? { name: group.name, min: String(group.minSelect), max: String(group.maxSelect), allowDuplicate: group.allowDuplicate }
      : { name: '', min: '0', max: '1', allowDuplicate: false },
  )
}

function startModifier(group: AdminGroup, modifier?: AdminModifier) {
  confirmKey.value = null
  editKey.value = modifier ? `modifier-${modifier.id}` : `new-modifier-${group.id}`
  Object.assign(modifierForm, modifier ? { name: modifier.name, price: String(modifier.priceDelta) } : { name: '', price: '0' })
}

async function saveGroup(group?: AdminGroup) {
  if (!groupParsed.value.ok) return
  const fields: GroupFields = groupParsed.value.value
  const changes = group ? changedFields<GroupFields>(group, fields) : fields
  const done =
    changes === null ||
    (await run(() => (group ? props.flow.updateGroup(group.id, changes) : props.flow.createGroup(props.item.id, fields))))
  if (done) editKey.value = null
}

async function saveModifier(group: AdminGroup, modifier?: AdminModifier) {
  if (!modifierParsed.value.ok) return
  const fields: ModifierFields = modifierParsed.value.value
  const changes = modifier ? changedFields<ModifierFields>(modifier, fields) : fields
  const done =
    changes === null ||
    (await run(() =>
      modifier ? props.flow.updateModifier(modifier.id, changes) : props.flow.createModifier(group.id, fields),
    ))
  if (done) editKey.value = null
}

function moveGroup(id: number, delta: -1 | 1) {
  const ids = moveId(props.item.modifierGroups.map((group) => group.id), id, delta)
  if (ids) void run(() => props.flow.reorderGroups(props.item.id, ids), '已調整順序')
}

function moveModifier(group: AdminGroup, id: number, delta: -1 | 1) {
  const ids = moveId(group.modifiers.map((modifier) => modifier.id), id, delta)
  if (ids) void run(() => props.flow.reorderModifiers(group.id, ids), '已調整順序')
}
</script>

<template>
  <div class="backdrop">
    <div class="dialog" role="dialog" aria-modal="true" :aria-label="`編輯品項 ${item.name}`">
      <div class="row head">
        <h3>{{ category.name }}／{{ item.name }}</h3>
        <button type="button" @click="emit('close')">關閉</button>
      </div>
      <ErrorNotice :failure="state.failure" />
      <p v-if="notice" role="status" class="done">{{ notice }}</p>

      <section>
        <h4>基本資料</h4>
        <div class="row">
          <label>名稱 <input v-model="basic.name" maxlength="80" /></label>
          <label>價格 <input v-model="basic.price" class="number" inputmode="numeric" /></label>
          <label>
            站別
            <select v-model="basic.station">
              <option v-for="station in STATIONS" :key="station" :value="station">{{ station }}</option>
            </select>
          </label>
          <button type="button" class="primary" :disabled="state.busy || !basicChanges" @click="saveBasic">儲存</button>
        </div>
        <p v-if="!basicParsed.ok" class="warning">{{ basicParsed.message }}</p>
        <p class="hint">改名或改價只影響之後的點餐，已送出的訂單不變。</p>
      </section>

      <section>
        <h4>圖片</h4>
        <img v-if="item.imageKey" class="photo" :src="`/api/customer/images/${item.imageKey}`" alt="" />
        <p v-else class="hint">尚未設定圖片。</p>
        <div class="row">
          <label class="file">
            {{ item.imageKey ? '更換圖片' : '上傳圖片' }}
            <input type="file" accept="image/jpeg,image/png" :disabled="state.busy" @change="onImage" />
          </label>
          <template v-if="item.imageKey">
            <button v-if="confirmKey !== 'image'" type="button" :disabled="state.busy" @click="confirmKey = 'image'">
              刪除圖片
            </button>
            <button
              v-else
              type="button"
              class="danger"
              :disabled="state.busy"
              @click="run(() => flow.deleteImage(item.id), '已刪除圖片')"
            >
              確定刪除圖片
            </button>
          </template>
        </div>
        <p class="hint">JPEG 或 PNG，2 MB 以下，長寬不超過 4000 像素。</p>
        <p v-if="imageMessage" class="warning">{{ imageMessage }}</p>
      </section>

      <section>
        <h4>選項群組</h4>
        <p v-if="!item.modifierGroups.length" class="hint">沒有選項群組。</p>
        <div v-for="(group, groupIndex) in item.modifierGroups" :key="group.id" class="group">
          <div v-if="editKey === `group-${group.id}`" class="row">
            <label>名稱 <input v-model="groupForm.name" maxlength="50" /></label>
            <label>最少 <input v-model="groupForm.min" class="number" inputmode="numeric" /></label>
            <label>最多 <input v-model="groupForm.max" class="number" inputmode="numeric" /></label>
            <label><input v-model="groupForm.allowDuplicate" type="checkbox" /> 同一選項可選多份</label>
            <button type="button" class="primary" :disabled="state.busy || !groupParsed.ok" @click="saveGroup(group)">
              儲存
            </button>
            <button type="button" :disabled="state.busy" @click="editKey = null">取消</button>
            <p v-if="!groupParsed.ok" class="warning">{{ groupParsed.message }}</p>
          </div>
          <div v-else class="row">
            <strong>{{ group.name }}</strong>
            <span>{{ groupHint(group) }}{{ group.allowDuplicate ? '，同一選項可選多份' : '' }}</span>
            <button
              type="button"
              :aria-label="`上移 ${group.name}`"
              :disabled="state.busy || groupIndex === 0"
              @click="moveGroup(group.id, -1)"
            >
              ↑
            </button>
            <button
              type="button"
              :aria-label="`下移 ${group.name}`"
              :disabled="state.busy || groupIndex === item.modifierGroups.length - 1"
              @click="moveGroup(group.id, 1)"
            >
              ↓
            </button>
            <button type="button" :disabled="state.busy" @click="startGroup(group)">編輯</button>
            <button
              v-if="confirmKey !== `group-${group.id}`"
              type="button"
              :disabled="state.busy"
              @click="confirmKey = `group-${group.id}`"
            >
              刪除
            </button>
            <button
              v-else
              type="button"
              class="danger"
              :disabled="state.busy"
              @click="run(() => flow.deleteGroup(group.id), `已刪除選項群組 ${group.name}`)"
            >
              確定刪除群組與選項
            </button>
          </div>
          <p v-if="group.modifiers.length < group.minSelect" class="warning">
            選項少於最少可選（{{ group.minSelect }}），這個品項目前不能點。
          </p>

          <ul class="modifiers">
            <li v-for="(modifier, modifierIndex) in group.modifiers" :key="modifier.id" class="row">
              <template v-if="editKey === `modifier-${modifier.id}`">
                <label>名稱 <input v-model="modifierForm.name" maxlength="50" /></label>
                <label>加價 <input v-model="modifierForm.price" class="number" inputmode="numeric" /></label>
                <button
                  type="button"
                  class="primary"
                  :disabled="state.busy || !modifierParsed.ok"
                  @click="saveModifier(group, modifier)"
                >
                  儲存
                </button>
                <button type="button" :disabled="state.busy" @click="editKey = null">取消</button>
                <span v-if="!modifierParsed.ok" class="warning">{{ modifierParsed.message }}</span>
              </template>
              <template v-else>
                <span class="name">{{ modifier.name }}</span>
                <span>{{ modifier.priceDelta ? `+$${modifier.priceDelta}` : '不加價' }}</span>
                <button
                  type="button"
                  :aria-label="`上移 ${modifier.name}`"
                  :disabled="state.busy || modifierIndex === 0"
                  @click="moveModifier(group, modifier.id, -1)"
                >
                  ↑
                </button>
                <button
                  type="button"
                  :aria-label="`下移 ${modifier.name}`"
                  :disabled="state.busy || modifierIndex === group.modifiers.length - 1"
                  @click="moveModifier(group, modifier.id, 1)"
                >
                  ↓
                </button>
                <button type="button" :disabled="state.busy" @click="startModifier(group, modifier)">編輯</button>
                <button
                  v-if="confirmKey !== `modifier-${modifier.id}`"
                  type="button"
                  :disabled="state.busy"
                  @click="confirmKey = `modifier-${modifier.id}`"
                >
                  刪除
                </button>
                <button
                  v-else
                  type="button"
                  class="danger"
                  :disabled="state.busy"
                  @click="run(() => flow.deleteModifier(modifier.id), `已刪除選項 ${modifier.name}`)"
                >
                  確定刪除
                </button>
              </template>
            </li>
            <li v-if="editKey === `new-modifier-${group.id}`" class="row">
              <label>名稱 <input v-model="modifierForm.name" maxlength="50" /></label>
              <label>加價 <input v-model="modifierForm.price" class="number" inputmode="numeric" /></label>
              <button type="button" class="primary" :disabled="state.busy || !modifierParsed.ok" @click="saveModifier(group)">
                新增
              </button>
              <button type="button" :disabled="state.busy" @click="editKey = null">取消</button>
              <span v-if="!modifierParsed.ok && modifierForm.name" class="warning">{{ modifierParsed.message }}</span>
            </li>
            <li v-else>
              <button type="button" :disabled="state.busy" @click="startModifier(group)">＋ 新增選項</button>
            </li>
          </ul>
        </div>

        <div v-if="editKey === 'new-group'" class="row group">
          <label>名稱 <input v-model="groupForm.name" maxlength="50" /></label>
          <label>最少 <input v-model="groupForm.min" class="number" inputmode="numeric" /></label>
          <label>最多 <input v-model="groupForm.max" class="number" inputmode="numeric" /></label>
          <label><input v-model="groupForm.allowDuplicate" type="checkbox" /> 同一選項可選多份</label>
          <button type="button" class="primary" :disabled="state.busy || !groupParsed.ok" @click="saveGroup()">新增</button>
          <button type="button" :disabled="state.busy" @click="editKey = null">取消</button>
          <p v-if="!groupParsed.ok && groupForm.name" class="warning">{{ groupParsed.message }}</p>
        </div>
        <button v-else type="button" :disabled="state.busy" @click="startGroup()">＋ 新增選項群組</button>
        <p class="hint">最少為 0 表示可不選；最少大於 0 時，選項數量要達到最少可選，品項才能點。</p>
      </section>
    </div>
  </div>
</template>

<style scoped>
.backdrop {
  position: fixed;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgb(0 0 0 / 0.4);
}
.dialog {
  width: min(52rem, 95vw);
  max-height: 92vh;
  overflow-y: auto;
  padding: 1.25rem;
  background: #fff;
}
.head h3 {
  margin-right: auto;
}
section {
  margin-top: 1rem;
  padding-top: 0.5rem;
  border-top: 1px solid #ddd;
}
h4 {
  margin: 0 0 0.5rem;
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.6rem;
  align-items: center;
}
.group {
  margin: 0.5rem 0;
  padding: 0.5rem;
  border: 1px solid #ddd;
}
.modifiers {
  list-style: none;
  margin: 0.5rem 0 0;
  padding-left: 1rem;
}
.modifiers li {
  padding: 0.25rem 0;
}
.name {
  min-width: 6rem;
}
.photo {
  max-width: 12rem;
  max-height: 9rem;
  object-fit: cover;
}
.file input {
  display: block;
}
input,
select {
  font-size: 1.05rem;
  padding: 0.25rem;
}
.number {
  width: 5.5rem;
}
.primary {
  min-width: 5rem;
}
.danger {
  border-color: #b00020;
  color: #b00020;
}
.done {
  font-weight: bold;
}
.hint {
  color: #555;
}
.warning {
  color: #b00020;
  font-weight: bold;
}
</style>
