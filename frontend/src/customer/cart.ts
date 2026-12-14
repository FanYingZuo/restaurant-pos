import { shallowRef } from 'vue'
import { itemProblems, type ItemInput, type MenuItem, type ModifierGroup } from '../pos/ordering/selection'
import type { ApiClient } from '../shared/api/client'
import { toFailure, type Failure } from '../shared/ui/failure'

export type Requester = Pick<ApiClient, 'request'>

/** API 合約 CustomerMenuItem：只含上架分類中的可售品項。 */
export interface CustomerMenuItem {
  id: number
  name: string
  price: number
  imageKey: string | null
  modifierGroups: ModifierGroup[]
}

export interface CustomerCategory {
  id: number
  name: string
  items: CustomerMenuItem[]
}

/** 單張最多 30 項（以行數計，與伺服器相同）；同樣的選擇最多 99 份。 */
export const MAX_LINES = 30
export const MAX_QUANTITY = 99

/** 顧客菜單只有可售品項；轉成點餐規則（與 POS 相同）使用的形狀。 */
export const asMenuItem = (item: CustomerMenuItem): MenuItem => ({ ...item, soldOut: false, sellable: true })

export interface CartModifier {
  modifierId: number
  name: string
  quantity: number
}

/** 購物車一行；只存在這支手機的記憶體，送出前不寫伺服器（C1-2）。 */
export interface CartLine {
  key: number
  menuItemId: number
  name: string
  /** 加入時的參考單價（品項價格＋選項加價×份數）；實際金額由伺服器計算。 */
  unitPrice: number
  quantity: number
  modifiers: CartModifier[]
  note: string
}

export function toCartLine(item: CustomerMenuItem, input: ItemInput, key: number): CartLine {
  const modifiers = new Map(item.modifierGroups.flatMap((g) => g.modifiers).map((m) => [m.id, m]))
  const chosen = input.modifiers.map((c) => ({
    modifierId: c.modifierId,
    name: modifiers.get(c.modifierId)?.name ?? '',
    quantity: c.quantity,
  }))
  const extra = input.modifiers.reduce((sum, c) => sum + (modifiers.get(c.modifierId)?.priceDelta ?? 0) * c.quantity, 0)
  return {
    key,
    menuItemId: item.id,
    name: item.name,
    unitPrice: item.price + extra,
    quantity: input.quantity,
    modifiers: chosen,
    note: input.note,
  }
}

const choiceOf = (line: CartLine) =>
  [...line.modifiers]
    .sort((a, b) => a.modifierId - b.modifierId)
    .map((m) => `${m.modifierId}:${m.quantity}`)
    .join(',')

const sameChoice = (a: CartLine, b: CartLine) =>
  a.menuItemId === b.menuItemId && a.note === b.note && choiceOf(a) === choiceOf(b)

export type AddResult = { ok: true; cart: CartLine[] } | { ok: false; message: string }

/** 同品項、同選項、同備註合併數量；否則另起一行。 */
export function addToCart(cart: CartLine[], line: CartLine): AddResult {
  const same = cart.find((existing) => sameChoice(existing, line))
  if (!same) return { ok: true, cart: [...cart, line] }
  const quantity = same.quantity + line.quantity
  if (quantity > MAX_QUANTITY) return { ok: false, message: `「${line.name}」同樣的選擇最多 ${MAX_QUANTITY} 份` }
  return { ok: true, cart: cart.map((existing) => (existing === same ? { ...existing, quantity } : existing)) }
}

/** 只接受 1～99 的整數；不合法時原樣回傳。 */
export function setQuantity(cart: CartLine[], key: number, quantity: number): CartLine[] {
  if (!Number.isInteger(quantity) || quantity < 1 || quantity > MAX_QUANTITY) return cart
  return cart.map((line) => (line.key === key ? { ...line, quantity } : line))
}

export const removeLine = (cart: CartLine[], key: number) => cart.filter((line) => line.key !== key)

/** 不能送出的原因；空陣列表示可以送。 */
export function cartProblems(cart: CartLine[]): string[] {
  if (cart.length === 0) return ['購物車是空的']
  if (cart.length > MAX_LINES) {
    return [`一次最多送 ${MAX_LINES} 項（目前 ${cart.length} 項），請刪除部分品項或分兩次送出`]
  }
  return []
}

/** 菜單更新後，這一行是否還能送（品項仍可售、選項仍存在且符合群組限制）。 */
export function lineProblem(line: CartLine, categories: CustomerCategory[]): string | null {
  const item = categories.flatMap((c) => c.items).find((candidate) => candidate.id === line.menuItemId)
  if (!item) return '已售完或暫停供應，請刪除'
  const known = new Set(item.modifierGroups.flatMap((g) => g.modifiers.map((m) => m.id)))
  const selection = Object.fromEntries(line.modifiers.map((m) => [m.modifierId, m.quantity]))
  if (
    line.modifiers.some((m) => !known.has(m.modifierId)) ||
    itemProblems(asMenuItem(item), selection, line.quantity, line.note).length > 0
  ) {
    return '選項已變更，請刪除後重新加入'
  }
  return null
}

/** 送出的內容只有編號、數量與備註；價格由伺服器計算。 */
export const orderItems = (cart: CartLine[]): ItemInput[] =>
  cart.map((line) => ({
    menuItemId: line.menuItemId,
    quantity: line.quantity,
    modifiers: line.modifiers.map((m) => ({ modifierId: m.modifierId, quantity: m.quantity })),
    note: line.note,
  }))

export function createCart() {
  const lines = shallowRef<CartLine[]>([])
  let nextKey = 1

  return {
    lines,
    /** 加入成功回 null；超過份數上限回原因。 */
    add(item: CustomerMenuItem, input: ItemInput): string | null {
      const result = addToCart(lines.value, toCartLine(item, input, nextKey++))
      if (!result.ok) return result.message
      lines.value = result.cart
      return null
    },
    setQuantity(key: number, quantity: number) {
      lines.value = setQuantity(lines.value, key, quantity)
    },
    remove(key: number) {
      lines.value = removeLine(lines.value, key)
    },
    clear() {
      lines.value = []
    },
  }
}

export type Cart = ReturnType<typeof createCart>

interface MenuState {
  loading: boolean
  loaded: boolean
  categories: CustomerCategory[]
  failure: Failure | null
}

/** 顧客菜單（不需驗證）；失敗時保留上次的菜單。 */
export function createCustomerMenuFlow(requester: Requester) {
  const state = shallowRef<MenuState>({ loading: false, loaded: false, categories: [], failure: null })
  const update = (change: Partial<MenuState>) => (state.value = { ...state.value, ...change })

  return {
    state,
    async load(): Promise<void> {
      update({ loading: true })
      try {
        const menu = await requester.request<{ categories: CustomerCategory[] }>('GET', '/api/customer/menu')
        update({ categories: menu.categories, loaded: true, failure: null })
      } catch (error) {
        update({ failure: toFailure(error) })
      } finally {
        update({ loading: false })
      }
    },
  }
}

export const imageUrl = (imageKey: string) => `/api/customer/images/${encodeURIComponent(imageKey)}`
