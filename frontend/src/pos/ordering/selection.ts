/** 選項選擇規則（與伺服器相同，伺服器仍會再驗一次）。 */
export interface Modifier {
  id: number
  name: string
  priceDelta: number
}

export interface ModifierGroup {
  id: number
  name: string
  minSelect: number
  maxSelect: number
  allowDuplicate: boolean
  modifiers: Modifier[]
}

export interface MenuItem {
  id: number
  name: string
  price: number
  soldOut: boolean
  sellable: boolean
  imageKey: string | null
  modifierGroups: ModifierGroup[]
}

export interface MenuCategory {
  id: number
  name: string
  items: MenuItem[]
}

/** 選項編號 → 數量；沒選的不放。 */
export type Selection = Record<number, number>

export interface ItemInput {
  menuItemId: number
  quantity: number
  modifiers: { modifierId: number; quantity: number }[]
  note: string
}

/** 群組內選了幾種不同的選項。 */
export const selectedCount = (group: ModifierGroup, selection: Selection) =>
  group.modifiers.filter((m) => selection[m.id]).length

export function setModifierQuantity(
  group: ModifierGroup,
  selection: Selection,
  modifierId: number,
  quantity: number,
): Selection {
  const next = { ...selection }
  const limited = Math.min(quantity, group.allowDuplicate ? 99 : 1)
  if (limited <= 0) delete next[modifierId]
  else if (next[modifierId] || selectedCount(group, selection) < group.maxSelect) next[modifierId] = limited
  return next
}

export function toggleModifier(group: ModifierGroup, selection: Selection, modifierId: number): Selection {
  if (selection[modifierId]) return setModifierQuantity(group, selection, modifierId, 0)
  let base = selection
  if (group.maxSelect === 1) {
    base = { ...selection }
    for (const m of group.modifiers) delete base[m.id]
  }
  return setModifierQuantity(group, base, modifierId, 1)
}

export function groupHint({ minSelect, maxSelect }: ModifierGroup): string {
  if (minSelect === 0) return `最多 ${maxSelect} 項`
  return minSelect === maxSelect ? `必選 ${minSelect} 項` : `至少 ${minSelect}、最多 ${maxSelect} 項`
}

export function itemProblems(item: MenuItem, selection: Selection, quantity: number, note: string): string[] {
  const problems: string[] = []
  if (!Number.isInteger(quantity) || quantity < 1 || quantity > 99) problems.push('數量必須是 1～99')
  for (const group of item.modifierGroups) {
    const count = selectedCount(group, selection)
    if (count < group.minSelect) problems.push(`「${group.name}」至少要選 ${group.minSelect} 項`)
    if (count > group.maxSelect) problems.push(`「${group.name}」最多選 ${group.maxSelect} 項`)
    if (!group.allowDuplicate && group.modifiers.some((m) => (selection[m.id] ?? 0) > 1)) {
      problems.push(`「${group.name}」的選項不能重複`)
    }
  }
  if (note.trim().length > 255) problems.push('備註最多 255 字')
  return problems
}

/** 價格由伺服器計算，只送編號與數量。 */
export function toItemInput(menuItemId: number, selection: Selection, quantity: number, note: string): ItemInput {
  return {
    menuItemId,
    quantity,
    modifiers: Object.entries(selection).map(([id, count]) => ({ modifierId: Number(id), quantity: count })),
    note: note.trim(),
  }
}

/** 修改既有品項時帶回原本的選擇；菜單已沒有的選項略過。 */
export function selectionFrom(item: MenuItem, chosen: { modifierId: number; quantity: number }[]): Selection {
  const available = new Set(item.modifierGroups.flatMap((g) => g.modifiers.map((m) => m.id)))
  return Object.fromEntries(chosen.filter((c) => available.has(c.modifierId)).map((c) => [c.modifierId, c.quantity]))
}
