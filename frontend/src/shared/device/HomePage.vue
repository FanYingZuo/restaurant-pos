<script setup lang="ts">
import { inject, onMounted, ref } from 'vue'
import { checkConnection, DEVICE_APP, type ConnectionResult } from './deviceApp'

const device = inject(DEVICE_APP)!
const deviceName = device.store.load()?.name ?? ''
/** null 表示檢查中。 */
const connection = ref<ConnectionResult | null>(null)

async function check() {
  connection.value = null
  connection.value = await checkConnection(device)
}

onMounted(check)
</script>

<template>
  <main>
    <h1>{{ device.title }}</h1>
    <p>裝置名稱：{{ deviceName }}</p>
    <p v-if="connection === null" role="status">連線檢查中…</p>
    <p v-else-if="connection.ok" role="status">連線成功</p>
    <div v-else role="alert">
      <p>{{ connection.message }}</p>
      <p v-if="connection.requestId">錯誤編號：{{ connection.requestId }}</p>
      <button type="button" @click="check">重試</button>
    </div>
  </main>
</template>

<style scoped>
button {
  font-size: 1.25rem;
  padding: 0.75rem 1.5rem;
}
</style>
