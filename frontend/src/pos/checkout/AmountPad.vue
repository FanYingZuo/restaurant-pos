<script setup lang="ts">
import { AMOUNT_PAD_KEYS, pressAmountKey, type AmountKey } from './amountInput'

/** 結帳實收的數字鍵盤（卡 16.5，待決 #38）：直接改實收金額，平板不用叫出系統鍵盤。 */
const amount = defineModel<string>({ required: true })
defineProps<{ disabled?: boolean }>()

function press(key: AmountKey) {
  amount.value = pressAmountKey(amount.value, key)
}
</script>

<template>
  <div class="amount-pad" role="group" aria-label="實收數字鍵盤">
    <button
      v-for="key in AMOUNT_PAD_KEYS"
      :key="key"
      type="button"
      :disabled="disabled"
      :aria-label="key === 'back' ? '退格' : undefined"
      @click="press(key)"
    >
      {{ key === 'back' ? '⌫' : key }}
    </button>
    <button type="button" class="clear" :disabled="disabled" @click="press('clear')">清除</button>
  </div>
</template>

<style scoped>
.amount-pad {
  display: grid;
  grid-template-columns: repeat(3, 4.5rem);
  gap: 0.4rem;
  margin: 0.4rem 0;
}
.amount-pad button {
  min-height: 3.25rem;
  font-size: 1.3rem;
}
.clear {
  grid-column: 1 / -1;
}
</style>
