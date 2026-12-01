import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { ERROR_MESSAGES, messageFor } from './errors'

function contractCodes(): string[] {
  const lines = readFileSync(new URL('../../../../docs/contract/openapi.yaml', import.meta.url), 'utf8').split(/\r?\n/)
  const start = lines.findIndex((line) => line === '    ErrorCode:')
  const enumAt = lines.findIndex((line, i) => i > start && line.trim() === 'enum:')
  const codes: string[] = []
  for (const line of lines.slice(enumAt + 1)) {
    const match = /^ {8}- ([A-Z_]+)$/.exec(line)
    if (!match) break
    codes.push(match[1])
  }
  return codes
}

describe('錯誤碼對照', () => {
  it('E1 中文提示與 API 合約的錯誤碼清單完全一致', () => {
    const codes = contractCodes()
    expect(codes).toHaveLength(77)
    expect(Object.keys(ERROR_MESSAGES).sort()).toEqual([...codes].sort())
    for (const message of Object.values(ERROR_MESSAGES)) {
      expect(message).toMatch(/[一-鿿]/)
    }
  })

  it('E2 CONCURRENT_MODIFICATION 提示重新操作', () => {
    expect(messageFor('CONCURRENT_MODIFICATION')).toBe('資料已被更新，請重新操作')
  })

  it.each(['SOME_NEW_CODE', 'toString', '__proto__', ''])('E3 不認得的錯誤碼 "%s" 用一般提示', (code) => {
    expect(messageFor(code)).toBe('操作失敗，請稍後再試')
  })
})
