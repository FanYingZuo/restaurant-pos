import { ApiError } from '../api/errors'

export const PIN_MIN_LENGTH = 4
export const PIN_MAX_LENGTH = 6

export function appendDigit(pin: string, key: string): string {
  return /^[0-9]$/.test(key) && pin.length < PIN_MAX_LENGTH ? pin + key : pin
}

export function isCompletePin(pin: string): boolean {
  return /^[0-9]{4,6}$/.test(pin)
}

export function pinErrorMessage(error: ApiError): string {
  return error.code === 'PIN_LOCKED' ? '本裝置暫時無法輸入 PIN，請約 5 分鐘後再試' : error.message
}

/** PIN 錯誤或鎖定：PIN 對話框要留著，讓使用者重輸或等鎖定解除。 */
export function isPinRejected(error: unknown): error is ApiError {
  return error instanceof ApiError && (error.code === 'INVALID_PIN' || error.code === 'PIN_LOCKED')
}
