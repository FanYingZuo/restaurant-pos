import { shallowRef } from 'vue'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { AdminOutcome, Requester } from './admin'

export type EmployeeRole = 'STAFF' | 'MANAGER'

export interface Employee {
  id: number
  name: string
  role: EmployeeRole
  active: boolean
  createdAt: string
}

export interface EmployeeInput {
  name: string
  role: EmployeeRole
}

export type EmployeeUpdate = Partial<EmployeeInput>

export const ROLE_LABELS: Record<EmployeeRole, string> = { STAFF: '服務員', MANAGER: '管理者' }

const NAME_MAX_LENGTH = 50
const EMPLOYEES = '/api/staff/employees'

/** 姓名去掉前後空白後 1～50 字；不合回 null。 */
export function validName(raw: string): string | null {
  const name = raw.trim()
  return name.length >= 1 && name.length <= NAME_MAX_LENGTH ? name : null
}

/** 改名與角色只送有變的欄位；沒變或姓名不合回 null。 */
export function employeeChanges(employee: Employee, input: EmployeeInput): EmployeeUpdate | null {
  const name = validName(input.name)
  if (name === null) return null
  const changes: EmployeeUpdate = {}
  if (name !== employee.name) changes.name = name
  if (input.role !== employee.role) changes.role = input.role
  return Object.keys(changes).length > 0 ? changes : null
}

export type PinEntryResult = { kind: 'first' } | { kind: 'mismatch' } | { kind: 'ready'; pin: string }

/** 設定新 PIN 時輸入兩次確認。第一次的 PIN 只放在閉包變數，不進畫面狀態。 */
export function createPinConfirmation() {
  const confirming = shallowRef(false)
  let first: string | null = null

  function reset(): void {
    first = null
    confirming.value = false
  }

  return {
    /** true：已輸入第一次，等待再輸入一次。 */
    confirming,
    reset,
    enter(pin: string): PinEntryResult {
      if (first === null) {
        first = pin
        confirming.value = true
        return { kind: 'first' }
      }
      const matched = first === pin
      reset()
      return matched ? { kind: 'ready', pin } : { kind: 'mismatch' }
    },
  }
}

interface EmployeesState {
  busy: boolean
  employees: Employee[]
  failure: Failure | null
}

export function createEmployeesFlow(requester: Requester) {
  const state = shallowRef<EmployeesState>({ busy: false, employees: [], failure: null })
  const update = (change: Partial<EmployeesState>) => (state.value = { ...state.value, ...change })

  async function fetchList(): Promise<void> {
    try {
      update({ employees: await requester.request<Employee[]>('GET', EMPLOYEES) })
    } catch (error) {
      update({ failure: toFailure(error) })
    }
  }

  /** 變更成功後重新載入列表。PIN 只放進那一次請求，不存進狀態。 */
  async function mutate(send: () => Promise<unknown>): Promise<AdminOutcome> {
    if (state.value.busy) return 'busy'
    update({ busy: true, failure: null })
    try {
      await send()
    } catch (error) {
      update({ busy: false, failure: toFailure(error) })
      return 'failed'
    }
    await fetchList()
    update({ busy: false })
    return 'done'
  }

  return {
    state,
    clear: () => update({ failure: null }),

    async load(): Promise<void> {
      update({ failure: null })
      await fetchList()
    },

    create: (input: EmployeeInput, pin: string) =>
      mutate(() =>
        requester.request<Employee>('POST', EMPLOYEES, { body: { name: input.name, role: input.role, pin } }),
      ),

    update: (employeeId: number, changes: EmployeeUpdate) =>
      mutate(() => requester.request<Employee>('PATCH', `${EMPLOYEES}/${employeeId}`, { body: changes })),

    changePin: (employeeId: number, pin: string) =>
      mutate(() => requester.request('PUT', `${EMPLOYEES}/${employeeId}/pin`, { body: { pin } })),

    deactivate: (employeeId: number) =>
      mutate(() => requester.request<Employee>('POST', `${EMPLOYEES}/${employeeId}/deactivate`)),
  }
}
