import { ApiError } from '../api/errors'

/** 畫面上顯示的錯誤：中文提示與查日誌用的追蹤編號。 */
export interface Failure {
  message: string
  requestId: string
}

export function toFailure(error: unknown): Failure {
  return error instanceof ApiError
    ? { message: error.message, requestId: error.requestId }
    : { message: '操作失敗，請稍後再試', requestId: '' }
}
