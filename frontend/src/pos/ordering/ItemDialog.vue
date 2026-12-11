<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  groupHint,
  itemProblems,
  setModifierQuantity,
  toItemInput,
  toggleModifier,
  type ItemInput,
  type MenuItem,
  type ModifierGroup,
  type Selection,
} from './selection'

const props = defineProps<{
  item: MenuItem
  busy: boolean
  initial?: { selection: Selection; quantity: number; note: string }
}>()
const emit = defineEmits<{ cancel: []; save: [input: ItemInput] }>()

const selection = ref<Selection>({ ...(props.initial?.selection ?? {}) })
const quantity = ref(props.initial?.quantity ?? 1)
const note = ref(props.initial?.note ?? '')
const problems = computed(() => itemProblems(props.item, selection.value, quantity.value, note.value))

function toggle(group: ModifierGroup, id: number) {
  selection.value = toggleModifier(group, selection.value, id)
}

function change(group: ModifierGroup, id: number, delta: number) {
  selection.value = setModifierQuantity(group, selection.value, id, (selection.value[id] ?? 0) + delta)
}

function save() {
  if (!problems.value.length && !props.busy) {
    emit('save', toItemInput(props.item.id, selection.value, quantity.value, note.value))
  }
}
</script>

<template>
  <div class="backdrop">
    <form class="dialog" @submit.prevent="save">
      <h3>{{ item.name }}　${{ item.price }}</h3>

      <fieldset v-for="group in item.modifierGroups" :key="group.id">
        <legend>{{ group.name }}（{{ groupHint(group) }}）</legend>
        <div v-for="modifier in group.modifiers" :key="modifier.id" class="row">
          <button
            type="button"
            :class="{ chosen: selection[modifier.id] }"
            :aria-pressed="!!selection[modifier.id]"
            @click="toggle(group, modifier.id)"
          >
            {{ selection[modifier.id] ? '✓ ' : '' }}{{ modifier.name
            }}<span v-if="modifier.priceDelta">　+${{ modifier.priceDelta }}</span>
          </button>
          <template v-if="group.allowDuplicate && selection[modifier.id]">
            <button type="button" :aria-label="`${modifier.name}減一`" @click="change(group, modifier.id, -1)">－</button>
            <span>{{ selection[modifier.id] }}</span>
            <button type="button" :aria-label="`${modifier.name}加一`" @click="change(group, modifier.id, 1)">＋</button>
          </template>
        </div>
      </fieldset>

      <div class="row">
        <span>數量</span>
        <button type="button" aria-label="數量減一" :disabled="quantity <= 1" @click="quantity--">－</button>
        <strong>{{ quantity }}</strong>
        <button type="button" aria-label="數量加一" :disabled="quantity >= 99" @click="quantity++">＋</button>
      </div>
      <label>備註<textarea v-model="note" maxlength="255" rows="2" /></label>

      <ul v-if="problems.length" class="problems">
        <li v-for="problem in problems" :key="problem">{{ problem }}</li>
      </ul>
      <div class="row">
        <button type="button" @click="emit('cancel')">取消</button>
        <button type="submit" :disabled="busy || problems.length > 0">{{ initial ? '儲存修改' : '加入' }}</button>
      </div>
    </form>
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
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  width: min(30rem, 92vw);
  max-height: 90vh;
  overflow: auto;
  padding: 1.25rem;
  background: #fff;
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
  margin: 0.25rem 0;
}
.chosen {
  background: #ffd54f;
  border: 2px solid #000;
}
textarea {
  display: block;
  width: 100%;
  font-size: 1.1rem;
}
.problems {
  color: #b00020;
}
</style>
