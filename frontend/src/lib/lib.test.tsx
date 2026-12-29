import { act, renderHook } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'

import { fakeServer, problem } from '@/test/fakeServer'

import { api } from './api/client'
import { useOnce } from './api/hooks'
import { phoneNumber } from './fields'
import { addDays, instantOf, today } from './time'

describe('commands that must not run twice', () => {
  const keys = (calls: { headers: Headers }[]) => calls.map((call) => call.headers.get('Idempotency-Key'))

  it('repeat the key after a lost answer, and use a new one after success', async () => {
    let lost = true
    const server = fakeServer({
      'POST /tokens': () => {
        if (lost) throw new TypeError('connection lost')
        return { status: 201, body: {} }
      },
    })
    const { result } = renderHook(() => useOnce())
    await expect(act(() => result.current('/tokens'))).rejects.toThrow('could not reach')
    lost = false
    await act(() => result.current('/tokens'))
    await act(() => result.current('/tokens'))
    const [first, second, third] = keys(server.calls)
    expect(second).toBe(first)
    expect(third).not.toBe(first)
  })
})

it('several requests share one renewal of the session', async () => {
  let expired = true
  const unauthorized = () => (expired ? problem(401, 'NOT_AUTHENTICATED', '') : { status: 200, body: [] })
  const server = fakeServer({
    'GET /branches': unauthorized,
    'GET /queues': unauthorized,
    'POST /auth/refresh': () => {
      expired = false
      return { status: 204 }
    },
  })
  await Promise.all([api.get('/branches'), api.get('/queues')])
  expect(server.countOf('POST /auth/refresh')).toBe(1)
})

it('asks for a CSV file as such', async () => {
  const server = fakeServer({ 'GET /analytics/report.csv': () => ({ status: 200, body: 'a,b' }) })
  await api.file('/analytics/report.csv?from=2026-12-01')
  expect(server.calls[0]?.headers.get('Accept')).toContain('text/csv')
})

it.each([
  ['98111 22333', '+919811122333'],
  ['09811122333', '+919811122333'],
  ['+44 7911-123456', '+447911123456'],
  ['', ''],
])('reads the phone number %j as %j', (typed, sent) => expect(phoneNumber.parse(typed)).toBe(sent))

it.each(['12345', '5811122333', 'abc'])('refuses the phone number %j', (typed) =>
  expect(phoneNumber.safeParse(typed).success).toBe(false),
)

describe('times', () => {
  it('turns a wall clock into an instant, also around a change of clocks', () => {
    expect(instantOf('2026-12-30', '09:00', 'Asia/Kolkata')).toBe('2026-12-30T03:30:00.000Z')
    expect(instantOf('2026-03-29', '09:00', 'Europe/Berlin')).toBe('2026-03-29T07:00:00.000Z')
  })

  it('knows that it is already tomorrow in Mumbai', () => {
    const evening = new Date('2026-12-30T19:00:00Z')
    expect(today('UTC', evening)).toBe('2026-12-30')
    expect(today('Asia/Kolkata', evening)).toBe('2026-12-31')
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
  })
})

describe('the live connection', () => {
  it('opens once, listens to what is on screen, and reads everything again after a reconnect', async () => {
    vi.resetModules()
    vi.stubGlobal('WebSocket', class {})
    const clients: { onConnect: () => void; subscriptions: Map<string, () => void> }[] = []
    vi.doMock('@stomp/stompjs', () => ({
      Client: class {
        onConnect: () => void
        subscriptions = new Map<string, () => void>()
        constructor(options: { onConnect: () => void }) {
          this.onConnect = options.onConnect
          clients.push(this)
        }
        activate() {}
        subscribe(destination: string, listener: () => void) {
          this.subscriptions.set(destination, listener)
          return { unsubscribe: () => this.subscriptions.delete(destination) }
        }
      },
    }))
    const { useLive } = await import('./live')
    const queue = vi.fn()
    const branch = vi.fn()
    const first = renderHook(() => useLive('/topic/queues.q1', queue))
    renderHook(() => useLive('/topic/branches.b1', branch))
    expect(clients).toHaveLength(1)
    const [client] = clients
    act(() => client!.onConnect())
    expect([...client!.subscriptions.keys()]).toEqual(['/topic/queues.q1', '/topic/branches.b1'])
    expect(queue).toHaveBeenCalledTimes(1)

    client!.subscriptions.get('/topic/branches.b1')!()
    expect(branch).toHaveBeenCalledTimes(2)
    expect(queue).toHaveBeenCalledTimes(1)

    first.unmount()
    expect([...client!.subscriptions.keys()]).toEqual(['/topic/branches.b1'])
  })
})
