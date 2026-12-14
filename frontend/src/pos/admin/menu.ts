import { shallowRef } from 'vue'
import type { HttpMethod } from '../../shared/api/client'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { AdminOutcome, Requester } from './admin'

export type Station = 'K1' | 'K2'
export const STATIONS: Station[] = ['K1', 'K2']

/** 菜單管理用的完整欄位（API 合約 MenuTree）；點餐畫面另用 ordering/selection 的精簡型別。 */
export interface AdminModifier {
  id: number
  name: string
  priceDelta: number
  displayOrder: number
}

export interface AdminGroup {
  id: number
  name: string
  minSelect: number
  maxSelect: number
  allowDuplicate: boolean
  displayOrder: number
  modifiers: AdminModifier[]
}

export interface AdminItem {
  id: number
  categoryId: number
  name: string
  price: number
  station: Station
  active: boolean
  soldOutBusinessDate: string | null
  soldOut: boolean
  sellable: boolean
  imageKey: string | null
  displayOrder: number
  modifierGroups: AdminGroup[]
}

export interface AdminCategory {
  id: number
  name: string
  displayOrder: number
  active: boolean
  items: AdminItem[]
}

export interface ItemCreate {
  categoryId: number
  name: string
  price: number
  station: Station
  active: boolean
}
export type ItemUpdate = Partial<Pick<AdminItem, 'name' | 'price' | 'station' | 'active'>>
export type CategoryUpdate = Partial<Pick<AdminCategory, 'name' | 'active'>>
export type GroupFields = Pick<AdminGroup, 'name' | 'minSelect' | 'maxSelect' | 'allowDuplicate'>
export type ModifierFields = Pick<AdminModifier, 'name' | 'priceDelta'>

/** 伺服器的圖片上限（§4.10）；平板先擋，伺服器仍會再檢查。 */
const IMAGE_MAX_BYTES = 2 * 1024 * 1024
const IMAGE_TYPES = ['image/jpeg', 'image/png']
const MENU = '/api/pos/menu'

/** 去掉前後空白後 1～max 字；不合格回 null。 */
export function parseText(raw: string, max: number): string | null {
  const text = raw.trim()
  return text.length >= 1 && text.length <= max ? text : null
}

/** 整數元 0～9,999,999；有小數或其他字元回 null（伺服器對小數回 INVALID_PRICE）。 */
export function parseMoney(raw: string): number | null {
  const text = raw.trim()
  return /^[0-9]{1,7}$/.test(text) ? Number(text) : null
}

const integerIn = (raw: string, min: number, max: number): number | null => {
  const text = raw.trim()
  if (!/^[0-9]{1,2}$/.test(text)) return null
  const value = Number(text)
  return value >= min && value <= max ? value : null
}

export type ParsedLimits = { ok: true; value: { minSelect: number; maxSelect: number } } | { ok: false; message: string }

export function parseLimits(min: string, max: string): ParsedLimits {
  const minSelect = integerIn(min, 0, 20)
  if (minSelect === null) return { ok: false, message: '最少要 0～20 的整數' }
  const maxSelect = integerIn(max, 1, 20)
  if (maxSelect === null) return { ok: false, message: '最多要 1～20 的整數' }
  if (minSelect > maxSelect) return { ok: false, message: '最少不能大於最多' }
  return { ok: true, value: { minSelect, maxSelect } }
}

export function imageProblem(file: { size: number; type: string }): string | null {
  if (file.size === 0) return '檔案是空的'
  if (file.size > IMAGE_MAX_BYTES) return '圖片要 2 MB 以下'
  if (file.type !== '' && !IMAGE_TYPES.includes(file.type)) return '只接受 JPEG 或 PNG 圖片'
  return null
}

/** 只回有變的欄位；沒變回 null。 */
export function changedFields<T extends object>(original: T, next: Partial<T>): Partial<T> | null {
  const changes: Partial<T> = {}
  for (const key of Object.keys(next) as (keyof T)[]) {
    if (next[key] !== undefined && next[key] !== original[key]) changes[key] = next[key]
  }
  return Object.keys(changes).length > 0 ? changes : null
}

/** 把編號往前（-1）或往後（+1）移一格；到頂、到底或找不到回 null。 */
export function moveId(ids: number[], id: number, delta: -1 | 1): number[] | null {
  const from = ids.indexOf(id)
  const to = from + delta
  if (from < 0 || to < 0 || to >= ids.length) return null
  const next = [...ids]
  ;[next[from], next[to]] = [next[to], next[from]]
  return next
}

/** 依合約的四個條件說明品項為什麼目前不可點（sellable 由伺服器計算）。 */
export function unsellableReasons(category: AdminCategory, item: AdminItem): string[] {
  const reasons: string[] = []
  if (!item.active) reasons.push('下架')
  if (item.soldOut) reasons.push('今日售完')
  if (!category.active) reasons.push('分類下架')
  for (const group of item.modifierGroups) {
    if (group.modifiers.length < group.minSelect) reasons.push(`「${group.name}」的選項少於最少可選`)
  }
  return reasons
}

interface MenuAdminState {
  busy: boolean
  categories: AdminCategory[] | null
  failure: Failure | null
}

/** 菜單管理（P8-5）：裝置憑證即可，免解鎖；每次修改後重新載入整棵菜單樹。 */
export function createMenuAdminFlow(requester: Requester) {
  const state = shallowRef<MenuAdminState>({ busy: false, categories: null, failure: null })
  const update = (change: Partial<MenuAdminState>) => (state.value = { ...state.value, ...change })

  async function fetchTree(): Promise<void> {
    try {
      const tree = await requester.request<{ categories: AdminCategory[] }>('GET', MENU)
      update({ categories: tree.categories })
    } catch (error) {
      update({ failure: toFailure(error) })
    }
  }

  /** 成功或失敗都重新載入，畫面一律以伺服器的菜單為準。 */
  async function mutate(method: HttpMethod, path: string, body?: unknown): Promise<AdminOutcome> {
    if (state.value.busy) return 'busy'
    update({ busy: true, failure: null })
    let outcome: AdminOutcome = 'done'
    try {
      await (body === undefined ? requester.request(method, path) : requester.request(method, path, { body }))
    } catch (error) {
      update({ failure: toFailure(error) })
      outcome = 'failed'
    }
    await fetchTree()
    update({ busy: false })
    return outcome
  }

  return {
    state,
    clear: () => update({ failure: null }),

    async load(): Promise<void> {
      update({ failure: null })
      await fetchTree()
    },

    createCategory: (name: string, active: boolean) => mutate('POST', `${MENU}/categories`, { name, active }),
    updateCategory: (id: number, changes: CategoryUpdate) => mutate('PATCH', `${MENU}/categories/${id}`, changes),
    deleteCategory: (id: number) => mutate('DELETE', `${MENU}/categories/${id}`),
    reorderCategories: (ids: number[]) => mutate('PUT', `${MENU}/categories/order`, { ids }),

    createItem: (input: ItemCreate) => mutate('POST', `${MENU}/items`, input),
    updateItem: (id: number, changes: ItemUpdate) => mutate('PATCH', `${MENU}/items/${id}`, changes),
    deleteItem: (id: number) => mutate('DELETE', `${MENU}/items/${id}`),
    reorderItems: (categoryId: number, ids: number[]) =>
      mutate('PUT', `${MENU}/categories/${categoryId}/items/order`, { ids }),
    setSoldOut: (id: number, soldOut: boolean) => mutate(soldOut ? 'POST' : 'DELETE', `${MENU}/items/${id}/sold-out`),

    createGroup: (itemId: number, fields: GroupFields) => mutate('POST', `${MENU}/items/${itemId}/modifier-groups`, fields),
    updateGroup: (id: number, changes: Partial<GroupFields>) => mutate('PATCH', `${MENU}/modifier-groups/${id}`, changes),
    deleteGroup: (id: number) => mutate('DELETE', `${MENU}/modifier-groups/${id}`),
    reorderGroups: (itemId: number, ids: number[]) =>
      mutate('PUT', `${MENU}/items/${itemId}/modifier-groups/order`, { ids }),

    createModifier: (groupId: number, fields: ModifierFields) =>
      mutate('POST', `${MENU}/modifier-groups/${groupId}/modifiers`, fields),
    updateModifier: (id: number, changes: Partial<ModifierFields>) => mutate('PATCH', `${MENU}/modifiers/${id}`, changes),
    deleteModifier: (id: number) => mutate('DELETE', `${MENU}/modifiers/${id}`),
    reorderModifiers: (groupId: number, ids: number[]) =>
      mutate('PUT', `${MENU}/modifier-groups/${groupId}/modifiers/order`, { ids }),

    uploadImage(itemId: number, file: Blob): Promise<AdminOutcome> {
      const form = new FormData()
      form.append('file', file)
      return mutate('PUT', `${MENU}/items/${itemId}/image`, form)
    },
    deleteImage: (itemId: number) => mutate('DELETE', `${MENU}/items/${itemId}/image`),
  }
}

export type MenuAdminFlow = ReturnType<typeof createMenuAdminFlow>
