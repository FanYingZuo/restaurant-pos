/** 錯誤碼 → 繁體中文提示。清單須與 API 合約的 ErrorCode 完全一致；文字以後端訊息為基礎。 */
export const ERROR_MESSAGES = {
  VALIDATION_ERROR: '輸入資料格式不正確',
  NOT_FOUND: '找不到資源',
  METHOD_NOT_ALLOWED: '不支援的請求方法',
  UNSUPPORTED_MEDIA_TYPE: '不支援的內容類型',
  FORBIDDEN: '沒有權限執行此操作',
  CONCURRENT_MODIFICATION: '資料已被更新，請重新操作',
  INTERNAL_ERROR: '系統發生未預期的錯誤',
  DUPLICATE_REQUEST: '重複的請求',
  DEVICE_TOKEN_INVALID: '裝置憑證無效',
  DEVICE_TYPE_FORBIDDEN: '此裝置類型不可使用此功能',
  PAIRING_CODE_INVALID: '配對碼無效',
  PAIRING_LOCKED: '配對嘗試次數過多，請稍後再試',
  DEVICE_SELF_REVOKE: '不可撤銷目前使用中的裝置',
  INVALID_PIN: 'PIN 錯誤',
  PIN_LOCKED: 'PIN 嘗試次數過多，請稍後再試',
  NOT_MANAGER: '此操作需要管理者',
  ALREADY_CLOCKED_IN: '已經在上班中',
  CLOCK_TOO_FAST: '打卡間隔太短，請稍後再試',
  EMPLOYEE_NOT_FOUND: '找不到員工',
  PIN_ALREADY_USED: '此 PIN 已被使用',
  LAST_MANAGER: '必須至少保留一位在職管理者',
  SHIFT_CORRECTION_INVALID: '出勤更正內容不合法',
  SHIFT_CORRECTION_TOO_OLD: '超過可更正的期限',
  SHIFT_CORRECTION_SELF: '不可更正自己的出勤',
  MENU_CATEGORY_NOT_FOUND: '找不到菜單分類',
  MENU_CATEGORY_IN_USE: '分類仍有品項，無法執行此操作',
  MENU_ITEM_NOT_FOUND: '找不到菜單品項',
  MENU_ITEM_NOT_ARCHIVED: '品項必須先下架才可刪除',
  MENU_ITEM_NOT_SELLABLE: '品項目前不可販售',
  MODIFIER_GROUP_NOT_FOUND: '找不到選項群組',
  MODIFIER_NOT_FOUND: '找不到選項',
  INVALID_PRICE: '價格不合法',
  INVALID_IMAGE: '圖片不合法',
  INVALID_SORT_REQUEST: '排序內容不合法',
  TABLE_NOT_FOUND: '找不到桌位',
  TABLE_NO_DUPLICATE: '桌號重複',
  TABLE_OCCUPIED: '桌位使用中',
  TABLE_UNAVAILABLE: '桌位目前不可使用',
  SESSION_NOT_FOUND: '找不到用餐紀錄',
  SESSION_NOT_OPEN: '用餐紀錄不在使用中',
  SESSION_HAS_SUBMITTED_ORDERS: '用餐紀錄已有送出的訂單',
  SESSION_PENDING_RECHECKOUT: '用餐紀錄待重新結帳，無法執行此操作',
  QR_EXPIRED: 'QR 已過期',
  SESSION_TOKEN_INVALID: '連結無效',
  CUSTOMER_ORDER_LIMIT: '已達顧客送單數量上限',
  CUSTOMER_ORDER_TOO_FAST: '送單太頻繁，請稍後再試',
  INVALID_QUANTITY: '數量不合法',
  ORDER_NOT_FOUND: '找不到訂單',
  ORDER_ITEM_NOT_FOUND: '找不到訂單品項',
  ORDER_ITEM_CANCELLED: '訂單品項已取消',
  ORDER_ITEM_ALREADY_READY: '訂單品項已完成',
  INVALID_ORDER_ITEM_TRANSITION: '品項狀態不可這樣變更',
  ORDER_NOT_EDITABLE: '訂單目前不可編輯',
  EMPTY_DRAFT: '草稿是空的',
  DRAFT_ITEM_NOT_FOUND: '找不到草稿品項',
  INVALID_MODIFIER_SELECTION: '選項選擇不合法',
  MODIFIER_GROUP_SELECTION_OUT_OF_RANGE: '選項群組的選擇數量超出範圍',
  MODIFIER_DUPLICATE_NOT_ALLOWED: '此選項群組不允許重複選擇',
  CHECKOUT_IN_PROGRESS: '結帳進行中，無法執行此操作',
  UNSENT_ITEMS_EXIST: '仍有尚未送出的品項',
  NOTHING_TO_CHECKOUT: '沒有可結帳的品項',
  CHECKOUT_NOT_FOUND: '找不到帳單',
  CHECKOUT_NOT_IN_PROGRESS: '帳單不在結帳中',
  CHECKOUT_NOT_VOIDABLE: '帳單不可作廢',
  CHECKOUT_VOID_NOT_SAME_DAY: '只能作廢今天營業日的帳單',
  CHECKOUT_HAS_PAYMENTS: '帳單已有付款，請先退回',
  PAYMENT_METHOD_DISABLED: '付款方式未啟用',
  PAYMENT_AMOUNT_INVALID: '付款金額不合法',
  PAYMENT_FAILED: '付款失敗',
  PAYMENT_IDEMPOTENCY_CONFLICT: '付款鍵已被不同內容使用',
  PAYMENT_NOT_REFUNDABLE: '此付款不可退回',
  VOID_FAILED: '作廢失敗',
  KDS_STATION_FORBIDDEN: '品項不屬於此站別',
  KDS_ITEM_NOT_FOUND: '找不到廚房品項',
  INVALID_DATE_RANGE: '日期範圍不合法',
  DAY_CLOSE_FUTURE_DATE: '不可日結未來日期',
  PRINT_JOB_NOT_FOUND: '找不到列印工作',
} as const

export type ErrorCode = keyof typeof ERROR_MESSAGES

export function isErrorCode(code: string): code is ErrorCode {
  return Object.hasOwn(ERROR_MESSAGES, code)
}

export function messageFor(code: string): string {
  return isErrorCode(code) ? ERROR_MESSAGES[code] : '操作失敗，請稍後再試'
}

/** server：後端的標準錯誤；network：連線失敗；unexpected：回應不是約定格式。 */
export type ApiErrorKind = 'server' | 'network' | 'unexpected'

const KIND_MESSAGES = {
  network: '連線失敗，請確認網路後再試',
  unexpected: '伺服器回應異常，請稍後再試',
}

/** 只帶識別資訊，不保存請求內容、標頭、回應原文或原始例外。 */
export class ApiError extends Error {
  readonly kind: ApiErrorKind
  /** 後端錯誤碼；network 與 unexpected 為 null。可能是前端還不認得的新值。 */
  readonly code: string | null
  readonly status: number | null
  /** 追蹤編號，用來查後端日誌。 */
  readonly requestId: string

  constructor(kind: ApiErrorKind, code: string | null, status: number | null, requestId: string) {
    super(kind === 'server' ? messageFor(code ?? '') : KIND_MESSAGES[kind])
    this.name = 'ApiError'
    this.kind = kind
    this.code = code
    this.status = status
    this.requestId = requestId
  }
}
