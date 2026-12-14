<script setup lang="ts">
import { computed, inject, onMounted, shallowRef } from 'vue'
import { DEVICE_APP } from '../../shared/device/deviceApp'
import ErrorNotice from '../../shared/ui/ErrorNotice.vue'
import {
  createPrintProblemsFlow,
  jobTime,
  problemText,
  relatedText,
  SOURCE_LABELS,
  targetLabel,
  TYPE_LABELS,
  type PrintJobSummary,
} from './print'

const flow = createPrintProblemsFlow(inject(DEVICE_APP)!.client)
const state = computed(() => flow.state.value)
const confirming = shallowRef<PrintJobSummary | null>(null)

/** 還在等待的工作之後仍可能印出，重印前先確認。 */
function ask(job: PrintJobSummary) {
  if (job.status === 'PENDING') confirming.value = job
  else void flow.reprint(job)
}

function confirmReprint() {
  const job = confirming.value
  confirming.value = null
  if (job) void flow.reprint(job)
}

onMounted(() => void flow.load())
</script>

<template>
  <h1>列印問題</h1>
  <p class="hint">列出列印失敗、以及等待超過 30 秒還沒印出的單據（不顯示單據內容）。重印會建立一筆內容相同的新工作，原工作保留。</p>
  <div class="row">
    <button type="button" :disabled="state.loading" @click="flow.refresh()">
      {{ state.loading ? '更新中…' : '重新整理' }}
    </button>
  </div>
  <p v-if="state.notice" role="status" class="notice">{{ state.notice }}</p>
  <ErrorNotice :failure="state.failure" />
  <p v-if="state.loaded && !state.jobs.length">目前沒有列印問題</p>

  <div v-if="state.jobs.length" class="table-wrap">
    <table>
      <thead>
        <tr>
          <th>建立時間</th>
          <th>單據</th>
          <th>出單機</th>
          <th>狀況</th>
          <th>最後錯誤</th>
          <th>相關</th>
          <th></th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="job in state.jobs" :key="job.id" :class="{ failed: job.status === 'FAILED' }">
          <td>{{ jobTime(job.createdAt) }}</td>
          <td>
            {{ TYPE_LABELS[job.type] }}
            <span v-if="job.source === 'REPRINT'" class="hint">（{{ SOURCE_LABELS.REPRINT }}）</span>
          </td>
          <td>{{ targetLabel(job.target) }}</td>
          <td>{{ problemText(job) }}</td>
          <td>{{ job.lastError ?? '—' }}</td>
          <td>{{ relatedText(job) }}</td>
          <td>
            <div class="actions">
              <button type="button" :disabled="state.busyId !== null" @click="ask(job)">
                {{ state.busyId === job.id ? '重印中…' : '重印' }}
              </button>
              <span v-if="state.reprinted[job.id]" class="hint">已重印（新工作 #{{ state.reprinted[job.id] }}）</span>
            </div>
          </td>
        </tr>
      </tbody>
    </table>
  </div>

  <div v-if="confirming" class="backdrop">
    <div class="dialog" role="dialog" aria-modal="true">
      <p>
        這張{{ TYPE_LABELS[confirming.type] }}還在等待列印，之後仍可能自動印出；現在重印可能會印出兩張。確定要重印嗎？
      </p>
      <div class="row">
        <button type="button" @click="confirming = null">返回</button>
        <button type="button" class="primary" @click="confirmReprint">確定重印</button>
      </div>
    </div>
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
.table-wrap {
  overflow-x: auto;
}
table {
  border-collapse: collapse;
  width: 100%;
}
th,
td {
  padding: 0.5rem;
  border-bottom: 1px solid #ddd;
  text-align: left;
  vertical-align: top;
}
.failed td {
  background: #ffebee;
}
.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  align-items: center;
}
.notice {
  color: #1b5e20;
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
  width: min(30rem, 92vw);
  padding: 1.25rem;
  background: #fff;
}
.primary {
  background: #1565c0;
  color: #fff;
  border: none;
}
</style>
