<script setup lang="ts">
import { computed, inject, onUnmounted, ref, watch } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import UnlockGate from '../../shared/unlock/UnlockGate.vue'
import { formatDateTime } from '../reports/reports'
import {
  countdownText,
  createDevicesFlow,
  DEVICE_TYPE_LABELS,
  DEVICE_TYPES,
  deviceStatus,
  remainingSeconds,
  type Device,
  type DeviceType,
} from './devices'
import { parseText } from './menu'

const { unlock, store } = inject(DEVICE_APP)!
const flow = createDevicesFlow(unlock)
const state = computed(() => flow.state.value)
/** 這台平板自己的裝置編號：不顯示撤銷按鈕（伺服器也會拒絕）。 */
const selfId = store.load()?.deviceId ?? null

// 解鎖後（含解鎖失效又重新解鎖）載入
watch(
  () => unlock.isUnlocked('DEVICE_MANAGE'),
  (unlocked) => {
    if (unlocked) void flow.load()
  },
  { immediate: true },
)

const notice = ref('')
const confirmKey = ref<string | null>(null)
const revoking = ref<Device | null>(null)

// ---- 新增裝置 ----
const name = ref('')
const deviceType = ref<DeviceType>('POS')
const validName = computed(() => parseText(name.value, 100))

async function create() {
  const deviceName = validName.value
  if (deviceName === null) return
  notice.value = ''
  confirmKey.value = null
  if ((await flow.create(deviceName, deviceType.value)) === 'done') name.value = ''
}

async function regenerate(device: Device) {
  notice.value = ''
  confirmKey.value = null
  await flow.regenerate(device.id)
}

async function confirmRevoke() {
  const device = revoking.value
  if (!device) return
  if ((await flow.revoke(device.id)) === 'done') {
    notice.value = `已撤銷 ${device.name}`
    revoking.value = null
  }
}

function openRevoke(device: Device) {
  flow.clear()
  notice.value = ''
  confirmKey.value = null
  revoking.value = device
}

// ---- 配對碼倒數：到期即丟棄；離開頁面也丟棄 ----
const now = ref(Date.now())
const timer = setInterval(() => (now.value = Date.now()), 1000)
const remaining = computed(() => (state.value.pairing ? remainingSeconds(state.value.pairing.expiresAt, now.value) : 0))
watch(remaining, (seconds) => {
  const pairing = state.value.pairing
  if (pairing && seconds === 0) {
    flow.dismissPairing()
    notice.value = `${pairing.deviceName} 的配對碼已過期，需要時請重新產生`
  }
})
onUnmounted(() => {
  clearInterval(timer)
  flow.dismissPairing()
})
</script>

<template>
  <UnlockGate need="DEVICE_MANAGE">
    <section>
      <RouterLink to="/admin">← 管理</RouterLink>
      <h2>裝置管理</h2>
      <ErrorNotice v-if="!revoking" :failure="state.failure" />
      <p v-if="notice" role="status" class="done">{{ notice }}</p>

      <div v-if="state.pairing" class="pairing" role="status">
        <p>請在 <strong>{{ state.pairing.deviceName }}</strong> 的配對頁輸入這組配對碼：</p>
        <p class="code">{{ state.pairing.code }}</p>
        <p>剩餘 {{ countdownText(remaining) }}（到期時間 {{ formatDateTime(state.pairing.expiresAt) }}）</p>
        <p class="hint">配對碼只顯示這一次，關閉後無法再查看；過期或關閉後可再「重新產生配對碼」。</p>
        <button type="button" @click="flow.dismissPairing()">關閉配對碼</button>
      </div>

      <form class="row" @submit.prevent="create">
        <label>名稱 <input v-model="name" maxlength="100" placeholder="例如 櫃台 POS" /></label>
        <label>
          類型
          <select v-model="deviceType">
            <option v-for="type in DEVICE_TYPES" :key="type" :value="type">{{ DEVICE_TYPE_LABELS[type] }}</option>
          </select>
        </label>
        <button type="submit" class="primary" :disabled="state.busy || validName === null">建立並產生配對碼</button>
      </form>

      <div class="scroll">
        <table>
          <thead>
            <tr><th>名稱</th><th>類型</th><th>狀態</th><th>建立時間</th><th>最後使用</th><th>撤銷時間</th><th></th></tr>
          </thead>
          <tbody>
            <tr v-for="device in state.devices" :key="device.id" :class="{ revoked: device.revokedAt }">
              <td>{{ device.name }}<strong v-if="device.id === selfId">（本機）</strong></td>
              <td>{{ DEVICE_TYPE_LABELS[device.deviceType] }}</td>
              <td>{{ deviceStatus(device) }}</td>
              <td>{{ formatDateTime(device.createdAt) }}</td>
              <td>{{ device.lastUsedAt ? formatDateTime(device.lastUsedAt) : '—' }}</td>
              <td>{{ device.revokedAt ? formatDateTime(device.revokedAt) : '' }}</td>
              <td>
                <div v-if="!device.revokedAt" class="actions">
                  <template v-if="device.paired && device.id !== selfId">
                    <button
                      v-if="confirmKey !== `regenerate-${device.id}`"
                      type="button"
                      :disabled="state.busy"
                      @click="confirmKey = `regenerate-${device.id}`"
                    >
                      重新產生配對碼
                    </button>
                    <span v-else class="confirm">
                      用新配對碼配對後，原本這台平板會無法使用（換平板時使用）。
                      <button type="button" class="danger" :disabled="state.busy" @click="regenerate(device)">
                        確定產生
                      </button>
                      <button type="button" @click="confirmKey = null">取消</button>
                    </span>
                  </template>
                  <button
                    v-else-if="!device.paired"
                    type="button"
                    :disabled="state.busy"
                    @click="regenerate(device)"
                  >
                    重新產生配對碼
                  </button>
                  <button
                    v-if="device.id !== selfId"
                    type="button"
                    class="danger"
                    :disabled="state.busy"
                    @click="openRevoke(device)"
                  >
                    撤銷
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="revoking" class="backdrop">
        <div class="dialog" role="dialog" aria-modal="true">
          <h3>撤銷 {{ revoking.name }}？</h3>
          <p>撤銷後這台{{ DEVICE_TYPE_LABELS[revoking.deviceType] }}立即無法使用，連線中的畫面也會斷線。</p>
          <p>撤銷後不能恢復；要再使用，需建立新的裝置並重新配對。</p>
          <ErrorNotice :failure="state.failure" />
          <div class="row">
            <button type="button" class="danger primary" :disabled="state.busy" @click="confirmRevoke">確定撤銷</button>
            <button type="button" :disabled="state.busy" @click="revoking = null">取消</button>
          </div>
        </div>
      </div>
    </section>
  </UnlockGate>
</template>

<style scoped>
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
  margin: 0.75rem 0;
}
.pairing {
  margin: 0.75rem 0;
  padding: 1rem;
  border: 3px solid #1565c0;
}
.code {
  margin: 0.5rem 0;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 2.5rem;
  font-weight: bold;
  letter-spacing: 0.3rem;
}
.scroll {
  overflow-x: auto;
}
table {
  border-collapse: collapse;
  white-space: nowrap;
}
th,
td {
  padding: 0.4rem 0.75rem 0.4rem 0;
  border-bottom: 1px solid #ddd;
  text-align: left;
}
.revoked td {
  color: #888;
}
.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  align-items: center;
}
.confirm {
  white-space: normal;
}
input,
select {
  font-size: 1.1rem;
  padding: 0.3rem;
}
.primary {
  min-width: 8rem;
}
.danger {
  border-color: #b00020;
  color: #b00020;
}
.done {
  font-weight: bold;
}
.hint {
  color: #555;
}
.backdrop {
  position: fixed;
  inset: 0;
  display: grid;
  place-items: center;
  background: rgb(0 0 0 / 0.4);
}
.dialog {
  max-width: 32rem;
  padding: 1.25rem;
  background: #fff;
}
</style>
