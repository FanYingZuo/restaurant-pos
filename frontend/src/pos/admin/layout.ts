import { shallowRef } from 'vue'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { TableView } from '../types'
import type { AdminOutcome, Requester } from './admin'

export type TableShape = TableView['shape']

/** 可編輯的桌位欄位（API 合約 TableCreate）。 */
export interface TableFields {
  tableNo: string
  capacity: number
  shape: TableShape
  width: number
  height: number
  x: number
  y: number
  area: string
}

export type TableUpdate = Partial<TableFields>

/** 表單輸入框的原始值。 */
export interface TableForm {
  tableNo: string
  capacity: string
  shape: TableShape
  width: string
  height: string
  area: string
}

export type ParsedTableForm =
  | { ok: true; value: Omit<TableFields, 'x' | 'y'> }
  | { ok: false; message: string }

export const SHAPE_LABELS: Record<TableShape, string> = { SQUARE: '方形', ROUND: '圓形', RECTANGLE: '長方形' }

/** 拖曳與縮放對齊的格線（像素）。 */
export const GRID = 10
const SIZE_MIN = 40
const SIZE_MAX = 400
const POSITION_MAX = 5000
const TABLES = '/api/pos/tables'

const clamp = (value: number, min: number, max: number) => Math.min(max, Math.max(min, value))
const snap = (value: number) => Math.round(value / GRID) * GRID

/** 方形與圓形的高度必須等於寬度（合約：不同時回 VALIDATION_ERROR）。 */
export const equalSides = (shape: TableShape) => shape !== 'RECTANGLE'

/** 拖曳位移（螢幕像素）依畫面縮放換算成版面座標，對齊格線並限制在 0～5000。 */
export function moveTo(origin: { x: number; y: number }, dx: number, dy: number, scale: number) {
  return {
    x: clamp(snap(origin.x + dx / scale), 0, POSITION_MAX),
    y: clamp(snap(origin.y + dy / scale), 0, POSITION_MAX),
  }
}

/** 拖曳右下角縮放：限制在 40～400；方形與圓形的高度跟著寬度。 */
export function resizeTo(
  shape: TableShape,
  origin: { width: number; height: number },
  dx: number,
  dy: number,
  scale: number,
) {
  const width = clamp(snap(origin.width + dx / scale), SIZE_MIN, SIZE_MAX)
  const height = equalSides(shape) ? width : clamp(snap(origin.height + dy / scale), SIZE_MIN, SIZE_MAX)
  return { width, height }
}

const integerIn = (raw: string, min: number, max: number): number | null => {
  const text = raw.trim()
  if (!/^[0-9]{1,4}$/.test(text)) return null
  const value = Number(text)
  return value >= min && value <= max ? value : null
}

export function parseTableForm(form: TableForm): ParsedTableForm {
  const tableNo = form.tableNo.trim()
  if (tableNo.length < 1 || tableNo.length > 20) return { ok: false, message: '桌號要 1～20 字' }
  const capacity = integerIn(form.capacity, 1, 50)
  if (capacity === null) return { ok: false, message: '人數要 1～50 的整數' }
  const width = integerIn(form.width, SIZE_MIN, SIZE_MAX)
  const height = equalSides(form.shape) ? width : integerIn(form.height, SIZE_MIN, SIZE_MAX)
  if (width === null || height === null) return { ok: false, message: '大小要 40～400 的整數' }
  const area = form.area.trim()
  if (area.length > 32) return { ok: false, message: '區域最多 32 字' }
  return { ok: true, value: { tableNo, capacity, shape: form.shape, width, height, area } }
}

/** 只回有變的欄位；沒變回 null。 */
export function tableChanges(table: TableView, fields: TableUpdate): TableUpdate | null {
  const changes: TableUpdate = {}
  for (const key of Object.keys(fields) as (keyof TableFields)[]) {
    if (fields[key] !== undefined && fields[key] !== table[key]) {
      Object.assign(changes, { [key]: fields[key] })
    }
  }
  return Object.keys(changes).length > 0 ? changes : null
}

/** 新桌先放在所有桌位下方、靠左，再由使用者拖到想要的位置。 */
export function newTablePosition(tables: TableView[]) {
  if (tables.length === 0) return { x: 2 * GRID, y: 2 * GRID }
  const bottom = Math.max(...tables.map((table) => table.y + table.height))
  return { x: 2 * GRID, y: clamp(snap(bottom + 2 * GRID), 0, POSITION_MAX) }
}

interface LayoutState {
  busy: boolean
  tables: TableView[]
  failure: Failure | null
}

export function createLayoutFlow(requester: Requester) {
  const state = shallowRef<LayoutState>({ busy: false, tables: [], failure: null })
  const update = (change: Partial<LayoutState>) => (state.value = { ...state.value, ...change })

  async function fetchTables(): Promise<void> {
    try {
      update({ tables: await requester.request<TableView[]>('GET', TABLES) })
    } catch (error) {
      update({ failure: toFailure(error) })
    }
  }

  /** 成功或失敗都重新載入：失敗時把畫面上拖過的位置還原成伺服器的資料。 */
  async function mutate(send: () => Promise<unknown>): Promise<AdminOutcome> {
    if (state.value.busy) return 'busy'
    update({ busy: true, failure: null })
    let outcome: AdminOutcome = 'done'
    try {
      await send()
    } catch (error) {
      update({ failure: toFailure(error) })
      outcome = 'failed'
    }
    await fetchTables()
    update({ busy: false })
    return outcome
  }

  return {
    state,
    clear: () => update({ failure: null }),

    async load(): Promise<void> {
      update({ failure: null })
      await fetchTables()
    },

    create: (fields: TableFields) => mutate(() => requester.request<TableView>('POST', TABLES, { body: fields })),

    update: (tableId: number, changes: TableUpdate) =>
      mutate(() => requester.request<TableView>('PATCH', `${TABLES}/${tableId}`, { body: changes })),

    remove: (tableId: number) => mutate(() => requester.request('DELETE', `${TABLES}/${tableId}`)),
  }
}
