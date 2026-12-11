<script setup lang="ts">
import { computed, ref } from 'vue'
import ErrorNotice from '../ui/ErrorNotice.vue'
import type { Failure } from '../ui/failure'
import PinPad from './PinPad.vue'

/** 需要 PIN 的操作（可另外要求理由）。取消、結帳等畫面共用。 */
const props = defineProps<{
  title: string
  needReason?: boolean
  busy: boolean
  failure: Failure | null
}>()
const emit = defineEmits<{ cancel: []; confirm: [pin: string, reason: string] }>()

const reason = ref('')
const ready = computed(() => !props.needReason || reason.value.trim().length > 0)
</script>

<template>
  <div class="backdrop">
    <div class="dialog">
      <h3>{{ title }}</h3>
      <label v-if="needReason">理由（必填）<textarea v-model="reason" maxlength="255" rows="2" /></label>
      <ErrorNotice :failure="failure" />
      <template v-if="ready">
        <p>請輸入你的 PIN</p>
        <PinPad :busy="busy" @submit="(pin) => emit('confirm', pin, reason)" />
      </template>
      <p v-else>填寫理由後輸入 PIN</p>
      <button type="button" :disabled="busy" @click="emit('cancel')">返回</button>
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
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 0.5rem;
  max-height: 94vh;
  overflow: auto;
  padding: 1.25rem;
  background: #fff;
}
textarea {
  display: block;
  width: 100%;
  font-size: 1.1rem;
}
</style>
