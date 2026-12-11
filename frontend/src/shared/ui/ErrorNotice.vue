<script setup lang="ts">
import type { Failure } from './failure'

defineProps<{ failure: Failure | null }>()
</script>

<template>
  <div v-if="failure" role="alert" class="notice">
    <p>{{ failure.message }}</p>
    <p v-if="failure.requestId" class="request-id">錯誤編號：{{ failure.requestId }}</p>
    <slot />
  </div>
</template>

<style scoped>
.notice {
  border: 2px solid #b00020;
  padding: 0 1rem;
  margin: 0.75rem 0;
}
.request-id {
  font-size: 0.85rem;
  user-select: all;
}
</style>
