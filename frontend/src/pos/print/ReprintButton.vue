<script setup lang="ts">
import { computed, inject } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { createReprinter } from './print'

const props = defineProps<{ kind: 'qr' | 'receipt'; id: number }>()
const reprinter = createReprinter(inject(DEVICE_APP)!.client)
const state = computed(() => reprinter.state.value)
const label = computed(() => (props.kind === 'qr' ? '重印 QR' : '重印收據'))
</script>

<template>
  <div class="reprint">
    <div class="row">
      <button type="button" :disabled="state.busy" @click="reprinter.run(kind, id)">
        {{ state.busy ? '送出中…' : label }}
      </button>
      <span v-if="state.notice" role="status" class="hint">{{ state.notice }}</span>
    </div>
    <ErrorNotice :failure="state.failure" />
  </div>
</template>

<style scoped>
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
  margin: 0.5rem 0;
}
.hint {
  color: #1b5e20;
}
</style>
