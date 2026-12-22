import { describe, expect, it } from 'vitest'
import { createDragSort, moveIdTo, sortIdAt } from './dragSort'

describe('moveIdTo：把項目拖到另一個項目的位置（卡 16.6）', () => {
  it('往下拖：放在目標之後', () => {
    expect(moveIdTo([1, 2, 3, 4], 1, 3)).toEqual([2, 3, 1, 4])
  })

  it('往上拖：放在目標之前', () => {
    expect(moveIdTo([1, 2, 3, 4], 4, 2)).toEqual([1, 4, 2, 3])
  })

  it('拖到最前與最後', () => {
    expect(moveIdTo([1, 2, 3], 3, 1)).toEqual([3, 1, 2])
    expect(moveIdTo([1, 2, 3], 1, 3)).toEqual([2, 3, 1])
  })

  it('拖到自己、或任一個編號不在清單裡 → null（不用送出）', () => {
    expect(moveIdTo([1, 2], 1, 1)).toBeNull()
    expect(moveIdTo([1, 2], 9, 1)).toBeNull()
    expect(moveIdTo([1, 2], 1, 9)).toBeNull()
  })

  it('不改到原本的陣列', () => {
    const ids = [1, 2, 3]
    moveIdTo(ids, 1, 3)
    expect(ids).toEqual([1, 2, 3])
  })
})

describe('createDragSort：拖曳的狀態', () => {
  function setup(hits: Record<string, number | null>) {
    const drops: [number, number][] = []
    const drag = createDragSort({
      hitTest: (x, y) => hits[`${x},${y}`] ?? null,
      onDrop: (id, targetId) => drops.push([id, targetId]),
    })
    return { drag, drops }
  }

  it('拖曳中記住指到的項目，放開時回報一次並清除狀態', () => {
    const { drag, drops } = setup({ '0,10': 2, '0,20': 3 })
    drag.start(1)
    expect(drag.dragging.value).toBe(1)
    drag.move(0, 10)
    expect(drag.over.value).toBe(2)
    drag.move(0, 20)
    expect(drag.over.value).toBe(3)
    drag.end()
    expect(drops).toEqual([[1, 3]])
    expect(drag.dragging.value).toBeNull()
    expect(drag.over.value).toBeNull()
  })

  it('放在自己身上，或最後指到清單外 → 不回報', () => {
    const { drag, drops } = setup({ '0,10': 1, '0,99': null })
    drag.start(1)
    drag.move(0, 10)
    drag.end()
    drag.start(1)
    drag.move(0, 99)
    drag.end()
    expect(drops).toEqual([])
  })

  it('只按一下沒有移動 → 不回報', () => {
    const { drag, drops } = setup({})
    drag.start(1)
    drag.end()
    expect(drops).toEqual([])
  })

  it('被系統取消（例如手勢被搶走）→ 不回報並清除狀態', () => {
    const { drag, drops } = setup({ '0,10': 2 })
    drag.start(1)
    drag.move(0, 10)
    drag.cancel()
    drag.end()
    expect(drops).toEqual([])
    expect(drag.dragging.value).toBeNull()
    expect(drag.over.value).toBeNull()
  })

  it('沒有開始拖曳時，移動與放開都不作用', () => {
    const { drag, drops } = setup({ '0,10': 2 })
    drag.move(0, 10)
    expect(drag.over.value).toBeNull()
    drag.end()
    expect(drops).toEqual([])
  })
})

describe('sortIdAt：找出指標下屬於同一個清單的項目', () => {
  /** 測試環境沒有 DOM：用只有 closest 與 getAttribute 的假元素。 */
  function fakeElement(lists: Record<string, string | null>): Element {
    return {
      closest: (selector: string) => {
        const list = /data-sort-list="([^"]+)"/.exec(selector)?.[1] ?? ''
        return list in lists ? { getAttribute: () => lists[list] } : null
      },
    } as unknown as Element
  }

  it('同一個清單 → 回傳編號', () => {
    expect(sortIdAt(fakeElement({ items: '12' }), 'items')).toBe(12)
  })

  it('別的清單、沒有元素、編號不是正整數 → null', () => {
    expect(sortIdAt(fakeElement({ categories: '3' }), 'items')).toBeNull()
    expect(sortIdAt(null, 'items')).toBeNull()
    expect(sortIdAt(fakeElement({ items: null }), 'items')).toBeNull()
    expect(sortIdAt(fakeElement({ items: 'x1' }), 'items')).toBeNull()
  })
})
