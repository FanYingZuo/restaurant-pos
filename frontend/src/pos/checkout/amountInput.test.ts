import { describe, expect, it } from 'vitest'
import { AMOUNT_MAX_DIGITS, AMOUNT_PAD_KEYS, pressAmountKey, type AmountKey } from './amountInput'
import { parseAmount } from './checkout'

const typeKeys = (keys: AmountKey[], start = '') => keys.reduce(pressAmountKey, start)

describe('結帳實收數字鍵盤（卡 16.5）', () => {
  it('按鍵排列：1～9、00、0、退格（清除另外一顆）', () => {
    expect(AMOUNT_PAD_KEYS).toEqual(['1', '2', '3', '4', '5', '6', '7', '8', '9', '00', '0', 'back'])
  })

  it('按數字依序接在後面', () => {
    expect(typeKeys(['1', '2', '3'])).toBe('123')
  })

  it('00 一次加兩個零', () => {
    expect(pressAmountKey('5', '00')).toBe('500')
  })

  it('開頭不會是 0：空白時按 0 或 00 不變，0 之後按數字會取代', () => {
    expect(pressAmountKey('', '0')).toBe('')
    expect(pressAmountKey('', '00')).toBe('')
    expect(pressAmountKey('0', '7')).toBe('7')
  })

  it('退格刪掉最後一位；清除變空白', () => {
    expect(pressAmountKey('123', 'back')).toBe('12')
    expect(pressAmountKey('', 'back')).toBe('')
    expect(pressAmountKey('105', 'back')).toBe('10')
    expect(pressAmountKey('123', 'clear')).toBe('')
  })

  it('最多 9 位（與 parseAmount 的上限一致），會超過的按鍵不作用', () => {
    const nine = '123456789'
    expect(AMOUNT_MAX_DIGITS).toBe(9)
    expect(pressAmountKey(nine, '1')).toBe(nine)
    expect(pressAmountKey('12345678', '00')).toBe('12345678')
    expect(parseAmount(nine)).toBe(123456789)
    expect(parseAmount(`${nine}0`)).toBeNull()
  })

  it('接著快速金額繼續按：500 再按 0 變 5000', () => {
    expect(pressAmountKey('500', '0')).toBe('5000')
  })

  it('輸入框用實體鍵盤打了非數字或前導 0：按鍵後只留下有效數字', () => {
    expect(pressAmountKey(' 1a2 ', '3')).toBe('123')
    expect(pressAmountKey('007', '1')).toBe('71')
    expect(pressAmountKey('007', 'back')).toBe('')
  })
})
