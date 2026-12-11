import { describe, expect, it } from 'vitest'
import {
  groupHint,
  itemProblems,
  selectionFrom,
  setModifierQuantity,
  toItemInput,
  toggleModifier,
  type MenuItem,
  type ModifierGroup,
} from './selection'

const group = (extra: Partial<ModifierGroup> = {}): ModifierGroup => ({
  id: 1,
  name: '加料',
  minSelect: 0,
  maxSelect: 2,
  allowDuplicate: false,
  modifiers: [
    { id: 11, name: '加麵', priceDelta: 20 },
    { id: 12, name: '加蛋', priceDelta: 15 },
    { id: 13, name: '加菜', priceDelta: 10 },
  ],
  ...extra,
})

const item = (groups: ModifierGroup[]) => ({ id: 5, name: '牛肉麵', modifierGroups: groups }) as MenuItem

describe('選項選擇', () => {
  it('點一下選取，再點取消', () => {
    const once = toggleModifier(group(), {}, 11)
    expect(once).toEqual({ 11: 1 })
    expect(toggleModifier(group(), once, 11)).toEqual({})
  })

  it('達到最多後不能再選別的', () => {
    expect(toggleModifier(group(), { 11: 1, 12: 1 }, 13)).toEqual({ 11: 1, 12: 1 })
  })

  it('單選群組直接換成新選的，不影響其他群組', () => {
    expect(toggleModifier(group({ maxSelect: 1 }), { 11: 1, 99: 1 }, 12)).toEqual({ 99: 1, 12: 1 })
  })

  it('不允許重複的群組數量不大於 1', () => {
    expect(setModifierQuantity(group(), {}, 11, 3)).toEqual({ 11: 1 })
  })

  it('允許重複的群組可加數量，限 0～99', () => {
    const dup = group({ allowDuplicate: true })
    expect(setModifierQuantity(dup, {}, 11, 3)).toEqual({ 11: 3 })
    expect(setModifierQuantity(dup, { 11: 3 }, 11, 100)).toEqual({ 11: 99 })
    expect(setModifierQuantity(dup, { 11: 1 }, 11, 0)).toEqual({})
  })

  it('最多限制看不同選項數，不看數量', () => {
    const dup = group({ allowDuplicate: true, maxSelect: 1 })
    expect(setModifierQuantity(dup, { 11: 5 }, 12, 1)).toEqual({ 11: 5 })
    expect(setModifierQuantity(dup, { 11: 5 }, 11, 6)).toEqual({ 11: 6 })
  })

  it.each([
    [0, 2, '最多 2 項'],
    [1, 1, '必選 1 項'],
    [1, 3, '至少 1、最多 3 項'],
  ])('至少 %i、最多 %i 的說明', (minSelect, maxSelect, hint) => {
    expect(groupHint(group({ minSelect, maxSelect }))).toBe(hint)
  })
})

describe('送出前檢查', () => {
  it('符合限制沒有問題', () => {
    expect(itemProblems(item([group({ minSelect: 1 })]), { 11: 1 }, 1, '')).toEqual([])
  })

  it('少於最少', () => {
    expect(itemProblems(item([group({ minSelect: 1 })]), {}, 1, '')).toEqual(['「加料」至少要選 1 項'])
  })

  it('超過最多、不允許重複卻大於 1', () => {
    const problems = itemProblems(item([group({ maxSelect: 1 })]), { 11: 2, 12: 1 }, 1, '')
    expect(problems).toEqual(['「加料」最多選 1 項', '「加料」的選項不能重複'])
  })

  it.each([0, 100, 1.5, Number.NaN])('數量 %s 不合法', (quantity) => {
    expect(itemProblems(item([]), {}, quantity, '')).toEqual(['數量必須是 1～99'])
  })

  it('備註超過 255 字', () => {
    expect(itemProblems(item([]), {}, 1, 'a'.repeat(256))).toEqual(['備註最多 255 字'])
    expect(itemProblems(item([]), {}, 1, 'a'.repeat(255))).toEqual([])
  })
})

describe('請求內容', () => {
  it('只送品項與選項編號，不送價格', () => {
    expect(toItemInput(5, { 12: 1, 11: 2 }, 3, '  不要蔥  ')).toEqual({
      menuItemId: 5,
      quantity: 3,
      modifiers: [
        { modifierId: 11, quantity: 2 },
        { modifierId: 12, quantity: 1 },
      ],
      note: '不要蔥',
    })
  })

  it('修改草稿時帶回原選擇，菜單已沒有的選項略過', () => {
    const selected = [
      { modifierId: 11, quantity: 2 },
      { modifierId: 404, quantity: 1 },
    ]
    expect(selectionFrom(item([group()]), selected)).toEqual({ 11: 2 })
  })
})
