<script setup lang="ts">
import { computed, inject, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import ItemDialog from './ItemDialog.vue'
import { createOrderFlow, orderBlockedReason, type DraftItem } from './orderFlow'
import { selectionFrom, type ItemInput, type MenuItem } from './selection'

const sessionId = Number(useRoute().params.sessionId)
const flow = createOrderFlow(inject(DEVICE_APP)!.client, sessionId)
const state = computed(() => flow.state.value)

const categoryId = ref<number | null>(null)
const category = computed(
  () => state.value.categories.find((c) => c.id === categoryId.value) ?? state.value.categories[0],
)
const blocked = computed(() => (state.value.session ? orderBlockedReason(state.value.session) : null))
const locked = computed(() => state.value.busy || !state.value.session || blocked.value !== null)
const total = computed(() => state.value.items.reduce((sum, i) => sum + i.lineTotal, 0))
const orderNote = ref('')

const editing = ref<{ item: MenuItem; draft?: DraftItem } | null>(null)
const initial = computed(() => {
  const draft = editing.value?.draft
  return draft
    ? { selection: selectionFrom(editing.value!.item, draft.modifiers), quantity: draft.quantity, note: draft.note }
    : undefined
})

const menuItemOf = (id: number) => state.value.categories.flatMap((c) => c.items).find((i) => i.id === id)

function edit(draft: DraftItem) {
  const item = menuItemOf(draft.menuItemId)
  if (item) editing.value = { item, draft }
}

async function save(input: ItemInput) {
  const draft = editing.value?.draft
  const saved = draft ? await flow.replace(draft.id, input) : await flow.add(input)
  // 失敗時對話框關閉，錯誤顯示在頁面上
  if (saved || state.value.failure) editing.value = null
}

async function submit() {
  if (await flow.submit(orderNote.value)) orderNote.value = ''
}

onMounted(flow.load)
</script>

<template>
  <section>
    <p><RouterLink :to="`/sessions/${sessionId}`">← 回用餐詳情</RouterLink></p>
    <h2 v-if="state.session">點餐：{{ state.session.tableNo }}　帳單 #{{ state.session.billNo }}</h2>
    <p v-if="blocked" role="status"><strong>{{ blocked }}</strong></p>
    <p v-if="state.notice" role="status" class="success">{{ state.notice }}</p>
    <ErrorNotice :failure="state.failure">
      <p><button type="button" :disabled="state.busy" @click="flow.load">重新載入</button></p>
    </ErrorNotice>

    <div class="columns">
      <div>
        <div class="categories">
          <button
            v-for="c in state.categories"
            :key="c.id"
            type="button"
            :class="{ chosen: c.id === category?.id }"
            @click="categoryId = c.id"
          >
            {{ c.name }}
          </button>
        </div>
        <p v-if="!state.busy && !state.categories.length">菜單還沒有上架的分類。</p>
        <div class="items">
          <button
            v-for="item in category?.items"
            :key="item.id"
            type="button"
            :disabled="locked || !item.sellable"
            @click="editing = { item }"
          >
            <img v-if="item.imageKey" :src="`/api/customer/images/${item.imageKey}`" alt="" />
            <strong>{{ item.name }}</strong>
            <span>${{ item.price }}</span>
            <span v-if="!item.sellable">{{ item.soldOut ? '售完' : '暫停供應' }}</span>
          </button>
        </div>
      </div>

      <aside>
        <h3>草稿（尚未送出）</h3>
        <p v-if="!state.items.length">還沒有品項</p>
        <ul>
          <li v-for="draft in state.items" :key="draft.id">
            <div>
              <strong>{{ draft.quantity }} × {{ draft.name }}</strong>　${{ draft.lineTotal }}
            </div>
            <div v-for="m in draft.modifiers" :key="m.modifierId">＋ {{ m.name }} ×{{ m.quantity }}</div>
            <div v-if="draft.note">備註：{{ draft.note }}</div>
            <button type="button" :disabled="locked || !menuItemOf(draft.menuItemId)?.sellable" @click="edit(draft)">
              修改
            </button>
            <button type="button" :disabled="locked" @click="flow.remove(draft.id)">刪除</button>
          </li>
        </ul>
        <p>草稿合計 ${{ total }}</p>
        <label>訂單備註<textarea v-model="orderNote" maxlength="255" rows="2" /></label>
        <button type="button" class="submit" :disabled="locked || !state.items.length" @click="submit">
          {{ state.busy ? '處理中…' : '送出訂單' }}
        </button>
      </aside>
    </div>

    <ItemDialog
      v-if="editing"
      :item="editing.item"
      :initial="initial"
      :busy="state.busy"
      @cancel="editing = null"
      @save="save"
    />
  </section>
</template>

<style scoped>
.columns {
  display: grid;
  grid-template-columns: 3fr 2fr;
  gap: 1.5rem;
}
@media (max-width: 700px) {
  .columns {
    grid-template-columns: 1fr;
  }
}
.categories {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  margin-bottom: 0.75rem;
}
.chosen {
  background: #ffd54f;
  border: 2px solid #000;
}
.items {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(9rem, 1fr));
  gap: 0.75rem;
}
.items button {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-height: 6rem;
}
.items img {
  width: 100%;
  aspect-ratio: 4 / 3;
  object-fit: cover;
}
li {
  margin-bottom: 0.75rem;
}
textarea {
  display: block;
  width: 100%;
  font-size: 1.1rem;
}
.submit {
  width: 100%;
  margin-top: 0.75rem;
  min-height: 4rem;
  font-size: 1.4rem;
}
.success {
  font-size: 1.2rem;
  font-weight: bold;
}
</style>
