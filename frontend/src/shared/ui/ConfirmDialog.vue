<script setup lang="ts">
/** 只要確認、不用輸入的操作（取消開桌、換桌）。 */
defineProps<{ title: string; message?: string; confirmLabel: string; busy: boolean }>()
const emit = defineEmits<{ cancel: []; confirm: [] }>()
</script>

<template>
  <div class="backdrop">
    <div class="dialog" role="alertdialog" aria-modal="true" :aria-label="title">
      <h3>{{ title }}</h3>
      <p v-if="message">{{ message }}</p>
      <div class="row">
        <button type="button" :disabled="busy" @click="emit('cancel')">返回</button>
        <button type="button" class="danger" :disabled="busy" @click="emit('confirm')">
          {{ busy ? '處理中…' : confirmLabel }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped src="./dialog.css"></style>
<style scoped>
.dialog {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  width: min(24rem, 92vw);
}
.row {
  display: flex;
  justify-content: space-between;
  gap: 0.75rem;
}
.danger {
  border-color: #b00020;
  color: #b00020;
}
</style>
