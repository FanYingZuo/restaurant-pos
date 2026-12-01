import { describe, expect, it } from 'vitest'
import { backendTarget } from './backendTarget'

describe('B1 開發代理的後端網址', () => {
  it.each([undefined, '', '  '])('沒設定（%s）用預設值', (value) => {
    expect(backendTarget(value)).toBe('http://127.0.0.1:8080')
  })

  it.each([
    ['http://127.0.0.1:18080', 'http://127.0.0.1:18080'],
    ['http://localhost:18080/', 'http://localhost:18080'],
  ])('本機網址 %s 可用', (value, expected) => {
    expect(backendTarget(value)).toBe(expected)
  })

  it.each([
    'http://192.168.1.10:8080',
    'http://example.com',
    'http://127.0.0.1.example.com:8080',
    'http://127.0.0.1@example.com',
    'https://127.0.0.1:8080',
    'http://127.0.0.1:8080/api',
    'http://127.0.0.1:8080?x=1',
    '127.0.0.1:8080',
    'not a url',
  ])('拒絕 %s', (value) => {
    expect(() => backendTarget(value)).toThrow(/POS_DEV_BACKEND/)
  })
})
