<script setup lang="ts">
import { inject, ref } from 'vue'
import { DEVICE_APP } from './deviceApp'
import { createPairing, type PairingResult } from './pairing'

const device = inject(DEVICE_APP)!
const pairing = createPairing({ client: device.client, storage: device.storage })

const code = ref('')
const sending = ref(false)
const failure = ref<Extract<PairingResult, { ok: false }> | null>(null)

async function submit() {
  if (sending.value) return
  sending.value = true
  failure.value = null
  const result = await pairing.submit(code.value)
  if (result?.ok) {
    // POS 與廚房是不同的入口頁，用整頁導向
    window.location.replace(result.destination)
    return
  }
  failure.value = result
  sending.value = false
}
</script>

<template>
  <main>
    <h1>{{ device.title }}：裝置配對</h1>
    <form @submit.prevent="submit">
      <label for="pairing-code">配對碼（8 位英數字）</label>
      <input
        id="pairing-code"
        v-model="code"
        autocomplete="off"
        autocapitalize="characters"
        spellcheck="false"
        :disabled="sending"
      />
      <button type="submit" :disabled="sending">{{ sending ? '配對中…' : '配對' }}</button>
    </form>
    <div v-if="failure" role="alert">
      <p>{{ failure.message }}</p>
      <p v-if="failure.requestId">錯誤編號：{{ failure.requestId }}</p>
    </div>
  </main>
</template>

<style scoped>
form {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  max-width: 20rem;
}
input,
button {
  font-size: 1.25rem;
  padding: 0.75rem;
}
input {
  text-transform: uppercase;
}
</style>
