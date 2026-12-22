<script setup lang="ts">
import { ref } from 'vue'
import { CANCEL_REASONS, type CancelReason } from './detail'

/** 取消品項、整單：點選理由後確認，不需要 PIN（取消開桌不用理由，用 ConfirmDialog）。 */
defineProps<{ title: string; busy: boolean }>()
const emit = defineEmits<{ cancel: []; confirm: [reason: CancelReason] }>()

const chosen = ref<CancelReason | null>(null)
</script>

<template>
  <div class="backdrop">
    <div class="dialog">
      <h3>{{ title }}</h3>
      <p>請選擇理由</p>
      <button
        v-for="reason in CANCEL_REASONS"
        :key="reason"
        type="button"
        :class="{ chosen: chosen === reason }"
        :aria-pressed="chosen === reason"
        @click="chosen = reason"
      >
        {{ chosen === reason ? '✓ ' : '' }}{{ reason }}
      </button>
      <div class="row">
        <button type="button" :disabled="busy" @click="emit('cancel')">返回</button>
        <button type="button" :disabled="busy || chosen === null" @click="chosen && emit('confirm', chosen)">
          {{ busy ? '處理中…' : '確認取消' }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped src="../../shared/ui/dialog.css"></style>
<style scoped>
.dialog {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  width: min(24rem, 92vw);
  max-height: 94vh;
  overflow: auto;
}
.row {
  display: flex;
  justify-content: space-between;
  gap: 0.75rem;
}
.chosen {
  background: #ffd54f;
  border: 2px solid #000;
}
</style>
