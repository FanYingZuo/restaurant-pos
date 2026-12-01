import { describe, expect, it } from 'vitest'
import { createDeviceStore } from './deviceStore'
import { brokenStorage, memoryStorage } from './testStorage'

const pos = { deviceId: 1, name: '櫃台', deviceToken: 'test-token-pos' }
const kds = { deviceId: 2, name: '廚房', deviceToken: 'test-token-kds' }

describe('裝置憑證儲存', () => {
  it('S1 POS 與廚房互不覆蓋', () => {
    const storage = memoryStorage()
    const posStore = createDeviceStore('pos', storage)
    const kdsStore = createDeviceStore('kds', storage)
    expect(posStore.save(pos)).toBe(true)
    expect(kdsStore.save(kds)).toBe(true)
    expect(posStore.load()).toEqual(pos)
    expect(kdsStore.load()).toEqual(kds)
    posStore.clear()
    expect(posStore.load()).toBeNull()
    expect(kdsStore.load()).toEqual(kds)
  })

  it.each([
    '不是 JSON',
    'null',
    '[]',
    '{"deviceId":1,"name":"x"}',
    '{"deviceId":"1","name":"x","deviceToken":"test-token-x"}',
    '{"deviceId":1,"name":"x","deviceToken":""}',
    '{"deviceId":1,"name":"x","deviceToken":"含中文的值"}',
    '{"deviceId":1,"name":"x","deviceToken":"bad value"}',
  ])('S2 損壞的內容 %s 視為尚未配對', (raw) => {
    const storage = memoryStorage()
    createDeviceStore('pos', storage).save(pos)
    storage.setItem(storage.keys()[0], raw)
    expect(createDeviceStore('pos', storage).load()).toBeNull()
  })

  it('S2 儲存空間無法使用時不當掉', () => {
    const store = createDeviceStore('pos', brokenStorage())
    expect(store.load()).toBeNull()
    expect(store.save(pos)).toBe(false)
    expect(() => store.clear()).not.toThrow()
    expect(store.isWritable()).toBe(false)
  })

  it('可寫入檢查不影響已存的憑證', () => {
    const storage = memoryStorage()
    const store = createDeviceStore('pos', storage)
    store.save(pos)
    expect(store.isWritable()).toBe(true)
    expect(store.load()).toEqual(pos)
    expect(storage.keys()).toHaveLength(1)
  })
})
