<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { appendDigit, isCompletePin, PIN_MAX_LENGTH } from './pinInput'

const props = defineProps<{ busy?: boolean; submitLabel?: string }>()
const emit = defineEmits<{ submit: [pin: string] }>()

/** 機密：只在記憶體，畫面只顯示圓點，送出後立即清除。 */
const pin = ref('')
const ready = computed(() => isCompletePin(pin.value) && !props.busy)

function press(key: string) {
  if (!props.busy) pin.value = appendDigit(pin.value, key)
}

function backspace() {
  pin.value = pin.value.slice(0, -1)
}

function submit() {
  if (!ready.value) return
  const value = pin.value
  pin.value = ''
  emit('submit', value)
}

function onKeydown(event: KeyboardEvent) {
  if (event.target instanceof HTMLInputElement || event.target instanceof HTMLTextAreaElement) return
  if (event.key === 'Backspace') backspace()
  else if (event.key === 'Enter') {
    event.preventDefault()
    submit()
  } else press(event.key)
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onUnmounted(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <div class="pin-pad">
    <p class="dots" :aria-label="`已輸入 ${pin.length} 位`">
      <span v-for="i in PIN_MAX_LENGTH" :key="i">{{ i <= pin.length ? '●' : '○' }}</span>
    </p>
    <div class="keys">
      <button v-for="n in 9" :key="n" type="button" :disabled="busy" @click="press(String(n))">{{ n }}</button>
      <button type="button" :disabled="busy || !pin" @click="backspace">刪除</button>
      <button type="button" :disabled="busy" @click="press('0')">0</button>
      <button type="button" class="primary" :disabled="!ready" @click="submit">{{ submitLabel ?? '確定' }}</button>
    </div>
  </div>
</template>

<style scoped>
.pin-pad {
  width: 18rem;
}
.dots {
  display: flex;
  justify-content: center;
  gap: 0.5rem;
  font-size: 1.5rem;
}
.keys {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 0.5rem;
}
.keys button {
  min-height: 4rem;
  font-size: 1.5rem;
}
</style>
