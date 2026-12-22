/** 結帳實收的數字鍵盤（卡 16.5，待決 #38）：按鍵邏輯，畫面在 AmountPad.vue。 */

/** 與 parseAmount 的上限一致（1～9 位數）。 */
export const AMOUNT_MAX_DIGITS = 9

/** 鍵盤上依序排列的按鍵；「清除」另外一顆、橫跨整列。 */
export const AMOUNT_PAD_KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '00', '0', 'back'] as const

export type AmountKey = (typeof AMOUNT_PAD_KEYS)[number] | 'clear'

/** 只留數字並去掉前導 0（輸入框也能用實體鍵盤打字，所以先整理）。 */
const clean = (text: string) => text.replace(/\D/g, '').replace(/^0+/, '')

/** 按下一顆鍵後的實收金額文字；會超過上限的按鍵不作用。 */
export function pressAmountKey(current: string, key: AmountKey): string {
  const digits = clean(current)
  if (key === 'clear') return ''
  if (key === 'back') return clean(digits.slice(0, -1))
  const next = clean(digits + key)
  return next.length > AMOUNT_MAX_DIGITS ? digits : next
}
