import { describe, expect, it } from 'vitest'
import { encodeFrame, parseFrames } from './stomp'

describe('STOMP 帧', () => {
  it('編碼：指令、標頭、空行、內容、結尾 NUL', () => {
    expect(encodeFrame('SUBSCRIBE', { id: 'kds-K1', destination: '/topic/kds/K1' })).toBe(
      'SUBSCRIBE\nid:kds-K1\ndestination:/topic/kds/K1\n\n\0',
    )
  })

  it('單獨的換行是心跳', () => {
    expect(parseFrames('\n')).toEqual(['heartbeat'])
    expect(parseFrames('\r\n')).toEqual(['heartbeat'])
  })

  it('解析一個 MESSAGE 帧，標頭值依 STOMP 1.2 還原跳脫字元', () => {
    const data = 'MESSAGE\ndestination:/topic/kds/K1\nnote:a\\cb\\\\c\\nd\ncontent-length:13\n\n{"type":"X"}\n\0'
    expect(parseFrames(data)).toEqual([
      {
        command: 'MESSAGE',
        headers: { destination: '/topic/kds/K1', note: 'a:b\\c\nd', 'content-length': '13' },
        body: '{"type":"X"}\n',
      },
    ])
  })

  it('一次收到多個帧與前後的換行；CRLF 也可以', () => {
    const data = '\nCONNECTED\r\nversion:1.2\r\nheart-beat:25000,0\r\n\r\n\0\nMESSAGE\ndestination:/t\n\nok\0'
    expect(parseFrames(data)).toEqual([
      'heartbeat',
      { command: 'CONNECTED', headers: { version: '1.2', 'heart-beat': '25000,0' }, body: '' },
      'heartbeat',
      { command: 'MESSAGE', headers: { destination: '/t' }, body: 'ok' },
    ])
  })

  it('同名標頭以第一個為準', () => {
    expect(parseFrames('ERROR\nmessage:a\nmessage:b\n\n\0')).toEqual([
      { command: 'ERROR', headers: { message: 'a' }, body: '' },
    ])
  })
})
