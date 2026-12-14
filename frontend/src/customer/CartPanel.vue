<script setup lang="ts">
import { computed } from 'vue'
import ErrorNotice from '../shared/ui/ErrorNotice.vue'
import type { Failure } from '../shared/ui/failure'
import { cartProblems, lineProblem, MAX_QUANTITY, type Cart, type CartLine, type CustomerCategory } from './cart'

const props = defineProps<{
  cart: Cart
  categories: CustomerCategory[]
  canOrder: boolean
  busy: boolean
  /** 有結果不明的送單：內容鎖住，只能原樣重送。 */
  pending: boolean
  failure: Failure | null
}>()
const note = defineModel<string>('note', { required: true })
const emit = defineEmits<{ close: []; submit: []; retry: [] }>()

const lines = computed(() => props.cart.lines.value)
const problems = computed(() => cartProblems(lines.value))
const locked = computed(() => props.busy || props.pending)
const blocked = computed(
  () =>
    !props.canOrder ||
    locked.value ||
    problems.value.length > 0 ||
    lines.value.some((line) => lineProblem(line, props.categories) !== null),
)

const modifierText = (line: CartLine) =>
  line.modifiers.map((m) => (m.quantity > 1 ? `${m.name}×${m.quantity}` : m.name)).join('、')
</script>

<template>
  <div class="backdrop" @click.self="!busy && emit('close')">
    <section class="panel" role="dialog" aria-modal="true" aria-label="購物車">
      <header>
        <h2>購物車</h2>
        <button type="button" :disabled="busy" @click="emit('close')">繼續點餐</button>
      </header>
      <p class="hint">購物車只存在這支手機；送出後同桌的人才看得到。價格僅供參考，實際金額以結帳為準。</p>

      <ul class="lines">
        <li v-for="line in lines" :key="line.key">
          <div class="line-head">
            <strong>{{ line.name }}</strong>
            <span class="hint">單價約 ${{ line.unitPrice }}</span>
          </div>
          <p v-if="line.modifiers.length" class="detail">{{ modifierText(line) }}</p>
          <p v-if="line.note" class="detail">備註：{{ line.note }}</p>
          <p v-if="lineProblem(line, categories)" role="alert" class="problem">{{ lineProblem(line, categories) }}</p>
          <div class="row">
            <button
              type="button"
              :aria-label="`${line.name}減一`"
              :disabled="locked || line.quantity <= 1"
              @click="cart.setQuantity(line.key, line.quantity - 1)"
            >
              －
            </button>
            <strong>{{ line.quantity }}</strong>
            <button
              type="button"
              :aria-label="`${line.name}加一`"
              :disabled="locked || line.quantity >= MAX_QUANTITY"
              @click="cart.setQuantity(line.key, line.quantity + 1)"
            >
              ＋
            </button>
            <button type="button" class="remove" :disabled="locked" @click="cart.remove(line.key)">刪除</button>
          </div>
        </li>
      </ul>

      <ul v-if="problems.length" class="problems">
        <li v-for="problem in problems" :key="problem">{{ problem }}</li>
      </ul>

      <label class="note">
        訂單備註（選填）
        <textarea v-model="note" maxlength="255" rows="2" :disabled="locked" />
      </label>

      <ErrorNotice :failure="failure" />
      <p v-if="!canOrder && !pending" class="problem">目前無法點餐，請看頁面上方的說明</p>

      <div class="actions">
        <button v-if="pending" type="button" class="primary" :disabled="busy" @click="emit('retry')">
          {{ busy ? '送出中…' : '重新送出' }}
        </button>
        <button v-else type="button" class="primary" :disabled="blocked" @click="emit('submit')">
          {{ busy ? '送出中…' : '送出訂單' }}
        </button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.backdrop {
  position: fixed;
  inset: 0;
  z-index: 2;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: rgb(0 0 0 / 0.4);
}
.panel {
  width: min(40rem, 100vw);
  max-height: 90vh;
  overflow: auto;
  padding: 1rem;
  background: #fff;
  border-radius: 0.75rem 0.75rem 0 0;
}
header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
h2 {
  margin: 0;
}
.lines {
  margin: 0;
  padding: 0;
  list-style: none;
}
.lines li {
  padding: 0.75rem 0;
  border-bottom: 1px solid #ddd;
}
.line-head {
  display: flex;
  justify-content: space-between;
  gap: 0.5rem;
}
.detail {
  margin: 0.25rem 0;
  color: #333;
}
.row {
  display: flex;
  gap: 0.75rem;
  align-items: center;
  margin-top: 0.5rem;
}
.remove {
  margin-left: auto;
}
.note {
  display: block;
  margin-top: 0.75rem;
}
textarea {
  display: block;
  width: 100%;
  box-sizing: border-box;
  font-size: 1rem;
}
.actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 0.75rem;
}
.primary {
  min-width: 10rem;
  background: #1565c0;
  color: #fff;
  border: none;
  border-radius: 0.4rem;
  font-weight: bold;
}
.primary:disabled {
  background: #9e9e9e;
}
.hint {
  color: #555;
}
.problem,
.problems {
  color: #b00020;
  font-weight: bold;
}
</style>
