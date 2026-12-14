import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import { createEmployeesFlow, createPinConfirmation, employeeChanges, validName, type Employee } from './employees'

const serverError = (code: string, status = 409) => new ApiError('server', code, status, 'trace-x')
const manager: Employee = { id: 1, name: '員工甲', role: 'MANAGER', active: true, createdAt: '2026-12-01T01:00:00Z' }
const staff: Employee = { id: 2, name: '員工乙', role: 'STAFF', active: true, createdAt: '2026-12-02T01:00:00Z' }

describe('新 PIN 輸入兩次', () => {
  it('兩次相同才成立', () => {
    const confirm = createPinConfirmation()
    expect(confirm.enter('1234')).toEqual({ kind: 'first' })
    expect(confirm.confirming.value).toBe(true)
    expect(confirm.enter('1234')).toEqual({ kind: 'ready', pin: '1234' })
    expect(confirm.confirming.value).toBe(false)
  })

  it('兩次不同就從頭再輸入', () => {
    const confirm = createPinConfirmation()
    confirm.enter('1234')
    expect(confirm.enter('5678')).toEqual({ kind: 'mismatch' })
    expect(confirm.confirming.value).toBe(false)
    expect(confirm.enter('5678')).toEqual({ kind: 'first' })
  })

  it('重設後從第一次開始', () => {
    const confirm = createPinConfirmation()
    confirm.enter('1234')
    confirm.reset()
    expect(confirm.confirming.value).toBe(false)
    expect(confirm.enter('1234')).toEqual({ kind: 'first' })
  })
})

describe('員工資料輸入', () => {
  it('姓名去掉前後空白，1～50 字', () => {
    expect(validName('  員工丙 ')).toBe('員工丙')
    expect(validName('   ')).toBeNull()
    expect(validName('一'.repeat(50))).toBe('一'.repeat(50))
    expect(validName('一'.repeat(51))).toBeNull()
  })

  it('改名與角色只送有變的欄位；沒變或姓名不合回 null', () => {
    expect(employeeChanges(staff, { name: '員工乙', role: 'STAFF' })).toBeNull()
    expect(employeeChanges(staff, { name: ' 員工丁 ', role: 'STAFF' })).toEqual({ name: '員工丁' })
    expect(employeeChanges(staff, { name: '員工乙', role: 'MANAGER' })).toEqual({ role: 'MANAGER' })
    expect(employeeChanges(staff, { name: '', role: 'MANAGER' })).toBeNull()
  })
})

describe('員工管理流程', () => {
  it('載入員工列表', async () => {
    const request = vi.fn(async (_method: string, _path: string) => [manager, staff])
    const flow = createEmployeesFlow({ request } as never)
    await flow.load()
    expect(request.mock.calls).toEqual([['GET', '/api/staff/employees']])
    expect(flow.state.value.employees).toEqual([manager, staff])
  })

  it('新增員工送出姓名、角色與 PIN，成功後重新載入；狀態不含 PIN', async () => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) =>
      method === 'GET' ? [manager, staff] : staff,
    )
    const flow = createEmployeesFlow({ request } as never)
    await expect(flow.create({ name: '員工乙', role: 'STAFF' }, '1234')).resolves.toBe('done')
    expect(request.mock.calls).toEqual([
      ['POST', '/api/staff/employees', { body: { name: '員工乙', role: 'STAFF', pin: '1234' } }],
      ['GET', '/api/staff/employees'],
    ])
    expect(JSON.stringify(flow.state.value)).not.toContain('1234')
  })

  it.each([
    ['PIN_ALREADY_USED', '此 PIN 已被使用'],
    ['VALIDATION_ERROR', '輸入資料格式不正確'],
  ])('新增失敗（%s）顯示原因、不重新載入', async (code, message) => {
    const request = vi.fn(async () => {
      throw serverError(code)
    })
    const flow = createEmployeesFlow({ request } as never)
    await expect(flow.create({ name: '員工丙', role: 'STAFF' }, '1234')).resolves.toBe('failed')
    expect(flow.state.value.failure?.message).toBe(message)
    expect(request).toHaveBeenCalledTimes(1)
  })

  it('改名或角色用 PATCH；最後一位管理者不可降級', async () => {
    const request = vi
      .fn()
      .mockResolvedValueOnce({ ...staff, name: '員工丁' })
      .mockResolvedValueOnce([manager, { ...staff, name: '員工丁' }])
      .mockRejectedValueOnce(serverError('LAST_MANAGER'))
    const flow = createEmployeesFlow({ request } as never)
    await expect(flow.update(staff.id, { name: '員工丁' })).resolves.toBe('done')
    expect(request.mock.calls[0]).toEqual(['PATCH', '/api/staff/employees/2', { body: { name: '員工丁' } }])
    expect(flow.state.value.employees[1].name).toBe('員工丁')

    await expect(flow.update(manager.id, { role: 'STAFF' })).resolves.toBe('failed')
    expect(flow.state.value.failure?.message).toBe('必須至少保留一位在職管理者')
  })

  it('換 PIN 用 PUT、停用用 POST，成功後重新載入', async () => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) =>
      method === 'GET' ? [manager, staff] : undefined,
    )
    const flow = createEmployeesFlow({ request } as never)
    await expect(flow.changePin(2, '5678')).resolves.toBe('done')
    await expect(flow.deactivate(2)).resolves.toBe('done')
    expect(request.mock.calls).toEqual([
      ['PUT', '/api/staff/employees/2/pin', { body: { pin: '5678' } }],
      ['GET', '/api/staff/employees'],
      ['POST', '/api/staff/employees/2/deactivate'],
      ['GET', '/api/staff/employees'],
    ])
    expect(JSON.stringify(flow.state.value)).not.toContain('5678')
  })

  it('操作進行中再按一次回 busy', async () => {
    let release: () => void = () => {}
    const request = vi.fn((method: string) =>
      method === 'GET'
        ? Promise.resolve([])
        : new Promise<void>((resolve) => {
            release = resolve
          }),
    )
    const flow = createEmployeesFlow({ request } as never)
    const first = flow.deactivate(2)
    await expect(flow.changePin(2, '5678')).resolves.toBe('busy')
    release()
    await expect(first).resolves.toBe('done')
  })

  it('clear 清掉錯誤訊息（開新表單時用）', async () => {
    const request = vi.fn(async () => {
      throw serverError('LAST_MANAGER')
    })
    const flow = createEmployeesFlow({ request } as never)
    await flow.deactivate(1)
    expect(flow.state.value.failure?.message).toBe('必須至少保留一位在職管理者')
    flow.clear()
    expect(flow.state.value.failure).toBeNull()
  })
})
