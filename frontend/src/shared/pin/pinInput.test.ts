import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/errors'
import { appendDigit, isCompletePin, isPinRejected, pinErrorMessage } from './pinInput'

describe('PIN 輸入', () => {
  it('依序加入數字，最多 6 位', () => {
    expect([...'1234567'].reduce(appendDigit, '')).toBe('123456')
  })

  it.each(['a', '', '12', ' ', '-'])('忽略非單一數字 "%s"', (key) => {
    expect(appendDigit('12', key)).toBe('12')
  })

  it.each([
    ['123', false],
    ['1234', true],
    ['123456', true],
    ['1234567', false],
    ['12a4', false],
  ])('%s 可否送出：%s', (pin, expected) => {
    expect(isCompletePin(pin)).toBe(expected)
  })

  it.each([
    ['INVALID_PIN', 'PIN 錯誤'],
    ['PIN_LOCKED', '本裝置暫時無法輸入 PIN，請約 5 分鐘後再試'],
    ['NOT_MANAGER', '此操作需要管理者'],
  ])('%s 的提示', (code, message) => {
    expect(pinErrorMessage(new ApiError('server', code, 403, 'trace-test'))).toBe(message)
  })

  it.each([
    ['INVALID_PIN', true],
    ['PIN_LOCKED', true],
    ['NOT_MANAGER', false],
    ['VALIDATION_ERROR', false],
  ])('%s 算不算 PIN 被拒：%s', (code, expected) => {
    expect(isPinRejected(new ApiError('server', code, 403, 'trace-test'))).toBe(expected)
  })

  it('連線失敗、一般錯誤、沒有錯誤都不算 PIN 被拒', () => {
    expect(isPinRejected(new ApiError('network', null, null, 'trace-test'))).toBe(false)
    expect(isPinRejected(new Error('INVALID_PIN'))).toBe(false)
    expect(isPinRejected(null)).toBe(false)
  })
})
