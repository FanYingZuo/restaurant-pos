import { describe, expect, it, vi } from 'vitest'
import { itemProblems, setModifierQuantity, toggleModifier, type ModifierGroup } from '../pos/ordering/selection'
import {
  addToCart,
  asMenuItem,
  cartProblems,
  createCart,
  createCustomerMenuFlow,
  lineProblem,
  orderItems,
  removeLine,
  setQuantity,
  toCartLine,
  type CartLine,
  type CustomerCategory,
  type CustomerMenuItem,
} from './cart'

const spicy: ModifierGroup = {
  id: 5,
  name: '辣度',
  minSelect: 1,
  maxSelect: 1,
  allowDuplicate: false,
  modifiers: [
    { id: 51, name: '小辣', priceDelta: 0 },
    { id: 52, name: '大辣', priceDelta: 0 },
  ],
}
const toppings: ModifierGroup = {
  id: 6,
  name: '加料',
  minSelect: 0,
  maxSelect: 2,
  allowDuplicate: true,
  modifiers: [
    { id: 61, name: '加蛋', priceDelta: 15 },
    { id: 62, name: '加麵', priceDelta: 20 },
    { id: 63, name: '加肉', priceDelta: 40 },
  ],
}
const noodles: CustomerMenuItem = { id: 11, name: '牛肉麵', price: 180, imageKey: null, modifierGroups: [spicy, toppings] }
const rice: CustomerMenuItem = { id: 12, name: '滷肉飯', price: 50, imageKey: null, modifierGroups: [] }
const menu: CustomerCategory[] = [{ id: 1, name: '主食', items: [noodles, rice] }]

const line = (over: Partial<CartLine> = {}): CartLine => ({
  key: 1,
  menuItemId: 12,
  name: '滷肉飯',
  unitPrice: 50,
  quantity: 1,
  modifiers: [],
  note: '',
  ...over,
})

describe('選項限制（與 POS 點餐相同的規則）', () => {
  const problems = (selection: Record<number, number>, quantity = 1) =>
    itemProblems(asMenuItem(noodles), selection, quantity, '')

  it('必選群組沒選時不能加入', () => {
    expect(problems({})).toEqual(['「辣度」至少要選 1 項'])
    expect(problems({ 51: 1 })).toEqual([])
  })

  it('單選群組改選時換掉原本的選項', () => {
    expect(toggleModifier(spicy, { 51: 1 }, 52)).toEqual({ 52: 1 })
  })

  it('群組選到上限後不能再選新的', () => {
    const two = toggleModifier(toppings, toggleModifier(toppings, {}, 61), 62)
    expect(toggleModifier(toppings, two, 63)).toEqual(two)
  })

  it('不允許重複的群組，同一選項最多 1 份；允許的可加份數', () => {
    expect(setModifierQuantity(spicy, { 51: 1 }, 51, 2)).toEqual({ 51: 1 })
    expect(setModifierQuantity(toppings, { 61: 1 }, 61, 3)).toEqual({ 61: 3 })
    expect(problems({ 51: 2 })).toEqual(['「辣度」的選項不能重複'])
  })

  it('數量要 1～99', () => {
    expect(problems({ 51: 1 }, 0)).toEqual(['數量必須是 1～99'])
    expect(problems({ 51: 1 }, 100)).toEqual(['數量必須是 1～99'])
  })
})

describe('購物車', () => {
  it('加入時記下名稱與參考單價（含選項加價×份數）', () => {
    const input = { menuItemId: 11, quantity: 2, modifiers: [{ modifierId: 51, quantity: 1 }, { modifierId: 61, quantity: 2 }], note: '少蔥' }
    expect(toCartLine(noodles, input, 7)).toEqual({
      key: 7,
      menuItemId: 11,
      name: '牛肉麵',
      unitPrice: 210,
      quantity: 2,
      modifiers: [
        { modifierId: 51, name: '小辣', quantity: 1 },
        { modifierId: 61, name: '加蛋', quantity: 2 },
      ],
      note: '少蔥',
    })
  })

  it('同品項、同選項、同備註合併數量；不同就另起一行', () => {
    const first = line()
    const merged = addToCart([first], line({ key: 2, quantity: 3 }))
    expect(merged).toEqual({ ok: true, cart: [line({ quantity: 4 })] })
    expect(addToCart([first], line({ key: 2, note: '不要蔥' }))).toEqual({
      ok: true,
      cart: [first, line({ key: 2, note: '不要蔥' })],
    })
    const withEgg = line({ key: 3, modifiers: [{ modifierId: 61, name: '加蛋', quantity: 1 }] })
    expect(addToCart([first], withEgg)).toEqual({ ok: true, cart: [first, withEgg] })
  })

  it('選項順序不同也視為相同選擇', () => {
    const a = line({ modifiers: [{ modifierId: 61, name: '加蛋', quantity: 1 }, { modifierId: 62, name: '加麵', quantity: 1 }] })
    const b = line({ key: 2, modifiers: [{ modifierId: 62, name: '加麵', quantity: 1 }, { modifierId: 61, name: '加蛋', quantity: 1 }] })
    expect(addToCart([a], b)).toEqual({ ok: true, cart: [{ ...a, quantity: 2 }] })
  })

  it('合併後超過 99 份時不加入', () => {
    expect(addToCart([line({ quantity: 98 })], line({ key: 2, quantity: 2 }))).toEqual({
      ok: false,
      message: '「滷肉飯」同樣的選擇最多 99 份',
    })
  })

  it('改數量只接受 1～99 的整數；可刪除一行', () => {
    const cart = [line(), line({ key: 2, menuItemId: 11 })]
    expect(setQuantity(cart, 2, 5)[1].quantity).toBe(5)
    for (const bad of [0, 100, 1.5]) expect(setQuantity(cart, 2, bad)).toBe(cart)
    expect(removeLine(cart, 1)).toEqual([line({ key: 2, menuItemId: 11 })])
  })

  it('空的或超過 30 項（行數，與伺服器相同）不能送出', () => {
    expect(cartProblems([])).toEqual(['購物車是空的'])
    const thirty = Array.from({ length: 30 }, (_, i) => line({ key: i, menuItemId: i }))
    expect(cartProblems(thirty)).toEqual([])
    expect(cartProblems([...thirty, line({ key: 99, menuItemId: 99 })])).toEqual([
      '一次最多送 30 項（目前 31 項），請刪除部分品項或分兩次送出',
    ])
  })

  it('菜單更新後，已不在菜單或選項已不存在的品項要刪除', () => {
    expect(lineProblem(line(), menu)).toBeNull()
    expect(lineProblem(line({ menuItemId: 99 }), menu)).toBe('已售完或暫停供應，請刪除')
    expect(lineProblem(line({ menuItemId: 11, modifiers: [{ modifierId: 59, name: '舊選項', quantity: 1 }] }), menu)).toBe(
      '選項已變更，請刪除後重新加入',
    )
  })

  it('送出的內容只有編號、數量與備註（價格由伺服器計算）', () => {
    expect(orderItems([line({ modifiers: [{ modifierId: 61, name: '加蛋', quantity: 2 }], note: '少鹽' })])).toEqual([
      { menuItemId: 12, quantity: 1, modifiers: [{ modifierId: 61, quantity: 2 }], note: '少鹽' },
    ])
  })

  it('購物車只在這支手機的記憶體：加入、改數量、刪除、清空', () => {
    const cart = createCart()
    expect(cart.add(rice, { menuItemId: 12, quantity: 1, modifiers: [], note: '' })).toBeNull()
    expect(cart.add(rice, { menuItemId: 12, quantity: 1, modifiers: [], note: '' })).toBeNull()
    expect(cart.add(noodles, { menuItemId: 11, quantity: 1, modifiers: [{ modifierId: 51, quantity: 1 }], note: '' })).toBeNull()
    expect(cart.lines.value.map((entry) => [entry.name, entry.quantity])).toEqual([
      ['滷肉飯', 2],
      ['牛肉麵', 1],
    ])
    const [first, second] = cart.lines.value
    expect(first.key).not.toBe(second.key)
    cart.setQuantity(second.key, 3)
    cart.remove(first.key)
    expect(cart.lines.value.map((entry) => [entry.name, entry.quantity])).toEqual([['牛肉麵', 3]])
    cart.clear()
    expect(cart.lines.value).toEqual([])
  })
})

describe('顧客菜單', () => {
  it('載入菜單（不需驗證）', async () => {
    const request = vi.fn(async () => ({ categories: menu }))
    const flow = createCustomerMenuFlow({ request } as never)
    await flow.load()
    expect(request).toHaveBeenCalledWith('GET', '/api/customer/menu')
    expect(flow.state.value.categories).toEqual(menu)
  })
})
