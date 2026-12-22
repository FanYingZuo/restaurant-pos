import { reactive, ref } from 'vue'

/** 拖曳排序（卡 16.6，待決 #35）：滑鼠、手指、觸控筆都用 Pointer Events，不加套件。 */

/** 把 id 移到 targetId 的位置：往下拖放在目標之後、往上拖放在目標之前；沒有變動或找不到回 null。 */
export function moveIdTo(ids: readonly number[], id: number, targetId: number): number[] | null {
  const from = ids.indexOf(id)
  const to = ids.indexOf(targetId)
  if (from < 0 || to < 0 || from === to) return null
  const next = ids.filter((other) => other !== id)
  next.splice(to, 0, id)
  return next
}

interface DragSortOptions {
  /** 指標位置下的項目編號；不在清單上回 null。 */
  hitTest: (x: number, y: number) => number | null
  onDrop: (id: number, targetId: number) => void
}

/** 拖曳的狀態，不碰 DOM（方便測試）。 */
export function createDragSort({ hitTest, onDrop }: DragSortOptions) {
  const dragging = ref<number | null>(null)
  const over = ref<number | null>(null)
  const cancel = () => {
    dragging.value = null
    over.value = null
  }
  return {
    dragging,
    over,
    start(id: number) {
      dragging.value = id
      over.value = null
    },
    move(x: number, y: number) {
      if (dragging.value !== null) over.value = hitTest(x, y)
    },
    end() {
      const id = dragging.value
      const targetId = over.value
      cancel()
      if (id !== null && targetId !== null && targetId !== id) onDrop(id, targetId)
    },
    cancel,
  }
}

/** 從指標下的元素往上找同一個清單的項目（屬性 data-sort-list 與 data-sort-id）。 */
export function sortIdAt(element: Element | null, list: string): number | null {
  const raw = element?.closest(`[data-sort-list="${list}"]`)?.getAttribute('data-sort-id')
  return raw && /^[1-9][0-9]*$/.test(raw) ? Number(raw) : null
}

/**
 * 給畫面用：把拖曳把手的指標事件接到拖曳狀態。
 * 把手要設 `touch-action: none`，手指拖曳時畫面才不會捲動、也不會被系統取消。
 */
export function useDragSort(list: string, onDrop: (id: number, targetId: number) => void) {
  const drag = createDragSort({ onDrop, hitTest: (x, y) => sortIdAt(document.elementFromPoint(x, y), list) })
  return reactive({
    dragging: drag.dragging,
    over: drag.over,
    down(event: PointerEvent, id: number) {
      if (event.button !== 0) return // 只接受主要按鍵（滑鼠左鍵、手指、筆）
      ;(event.currentTarget as Element).setPointerCapture(event.pointerId)
      drag.start(id)
    },
    move: (event: PointerEvent) => drag.move(event.clientX, event.clientY),
    up: () => drag.end(),
    cancel: () => drag.cancel(),
  })
}
