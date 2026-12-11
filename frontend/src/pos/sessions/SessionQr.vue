<script setup lang="ts">
import { inject, onMounted, onUnmounted, ref } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import { toFailure, type Failure } from '../../shared/ui/failure'

const props = defineProps<{ sessionId: number }>()
const client = inject(DEVICE_APP)!.client

const imageUrl = ref('')
const failure = ref<Failure | null>(null)
let gone = false

// 圖片需要帶裝置憑證，img 標籤做不到，所以抓回來再顯示
async function load() {
  failure.value = null
  try {
    const blob = await client.requestBlob(`/api/pos/sessions/${props.sessionId}/qr`)
    if (!gone) imageUrl.value = URL.createObjectURL(blob)
  } catch (error) {
    failure.value = toFailure(error)
  }
}

onMounted(load)
onUnmounted(() => {
  gone = true
  if (imageUrl.value) URL.revokeObjectURL(imageUrl.value)
})
</script>

<template>
  <ErrorNotice :failure="failure">
    <p><button type="button" @click="load">重試</button></p>
  </ErrorNotice>
  <img v-if="imageUrl" :src="imageUrl" alt="顧客點餐 QR" />
  <p v-else-if="!failure" role="status">QR 載入中…</p>
</template>

<style scoped>
img {
  width: min(20rem, 100%);
}
</style>
