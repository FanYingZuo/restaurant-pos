/** POS 畫面用到的回應型別（欄位以 API 合約為準）。 */
export interface SessionSummary {
  id: number
  tableId: number
  tableNo: string
  billNo: string
  businessDate: string
  status: 'OPEN' | 'CLOSED' | 'CANCELLED'
  occupiesTable: boolean
  guestCount: number
  openedAt: string
  qrExpiresAt: string
  qrExpired: boolean
  serviceChargeEnabled: boolean
  checkoutInProgress: boolean
  pendingRecheckout: boolean
}

/** 看板小計（listSessionSubtotals）的一筆。 */
export interface SessionSubtotal {
  sessionId: number
  subtotal: number
}

export interface TableView {
  id: number
  tableNo: string
  capacity: number
  shape: 'SQUARE' | 'ROUND' | 'RECTANGLE'
  width: number
  height: number
  x: number
  y: number
  area: string
  inUse: boolean
  session: SessionSummary | null
}
