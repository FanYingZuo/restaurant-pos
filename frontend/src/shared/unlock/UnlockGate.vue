<script setup lang="ts">
import { inject, ref } from 'vue'
import type { UnlockFunction } from '../api/client'
import { ApiError } from '../api/errors'
import { DEVICE_APP } from '../device/deviceApp'
import PinPad from '../pin/PinPad.vue'
import { pinErrorMessage } from '../pin/pinInput'

const props = defineProps<{ need: UnlockFunction }>()
const unlock = inject(DEVICE_APP)!.unlock

const busy = ref(false)
const failure = ref<{ message: string; requestId: string } | null>(null)

async function submit(pin: string) {
  busy.value = true
  failure.value = null
  try {
    await unlock.unlock(props.need, pin)
  } catch (error) {
    failure.value =
      error instanceof ApiError
        ? { message: pinErrorMessage(error), requestId: error.requestId }
        : { message: '解鎖失敗', requestId: '' }
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <slot v-if="unlock.isUnlocked(need)" />
  <section v-else>
    <h2>請輸入管理者 PIN</h2>
    <PinPad :busy="busy" submit-label="解鎖" @submit="submit" />
    <div v-if="failure" role="alert">
      <p>{{ failure.message }}</p>
      <p v-if="failure.requestId">錯誤編號：{{ failure.requestId }}</p>
    </div>
  </section>
</template>
