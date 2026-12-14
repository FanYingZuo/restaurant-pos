<script setup lang="ts">
import ErrorNotice from '../shared/ui/ErrorNotice.vue'
import type { Failure } from '../shared/ui/failure'
import { ITEM_STATUS_LABELS, modifierText, orderTime, type CustomerOrder } from './orders'

defineProps<{ orders: CustomerOrder[]; loading: boolean; loaded: boolean; failure: Failure | null }>()
const emit = defineEmits<{ refresh: [] }>()
</script>

<template>
  <div class="toolbar">
    <span class="hint">同桌每支手機看到的都一樣，也包含服務人員幫忙點的單。</span>
    <button type="button" :disabled="loading" @click="emit('refresh')">{{ loading ? '更新中…' : '重新整理' }}</button>
  </div>
  <ErrorNotice :failure="failure" />
  <p v-if="!loaded && loading" role="status">載入中…</p>
  <p v-else-if="loaded && !orders.length" class="hint">本桌還沒有送出的訂單</p>

  <article v-for="order in orders" :key="order.batchNo" class="order">
    <h2>
      第 {{ order.batchNo }} 批<span class="time">{{ orderTime(order.submittedAt) }}</span>
    </h2>
    <p v-if="order.note" class="detail">訂單備註：{{ order.note }}</p>
    <ul>
      <li v-for="(item, index) in order.items" :key="index" :class="{ cancelled: item.status === 'CANCELLED' }">
        <div class="item-head">
          <span class="name">{{ item.name }} ×{{ item.quantity }}</span>
          <span :class="['status', item.status]">{{ ITEM_STATUS_LABELS[item.status] }}</span>
        </div>
        <p v-if="item.modifiers.length" class="detail">{{ modifierText(item.modifiers) }}</p>
        <p v-if="item.note" class="detail">備註：{{ item.note }}</p>
      </li>
    </ul>
  </article>
</template>

<style scoped>
.toolbar {
  display: flex;
  gap: 0.75rem;
  align-items: center;
  justify-content: space-between;
  margin: 0.5rem 0;
}
.order {
  margin: 0.75rem 0;
  padding: 0.75rem;
  border: 1px solid #ccc;
  border-radius: 0.5rem;
}
h2 {
  display: flex;
  justify-content: space-between;
  margin: 0;
  font-size: 1.15rem;
}
.time {
  color: #555;
  font-weight: normal;
}
ul {
  margin: 0.5rem 0 0;
  padding: 0;
  list-style: none;
}
li {
  padding: 0.4rem 0;
  border-top: 1px solid #eee;
}
.item-head {
  display: flex;
  justify-content: space-between;
  gap: 0.5rem;
}
.status {
  flex: none;
  font-weight: bold;
}
.IN_PROGRESS {
  color: #e65100;
}
.DONE {
  color: #1b5e20;
}
.cancelled .name,
.cancelled .detail {
  color: #777;
  text-decoration: line-through;
}
.CANCELLED {
  color: #b00020;
}
.detail {
  margin: 0.2rem 0;
  color: #333;
}
.hint {
  color: #555;
}
</style>
