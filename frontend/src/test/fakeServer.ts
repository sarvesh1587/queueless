import { vi } from 'vitest'

import type { Me } from '@/features/auth/api'

type Reply = { status: number; body?: unknown }
type Handler = (body: unknown) => Reply

/** Answers fetch in tests only. A handler without a query string answers every query. A request without a handler fails the test instead of passing quietly. */
export function fakeServer(handlers: Record<string, Handler>) {
  const calls: { route: string; body: unknown; headers: Headers }[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn((url: string, init: RequestInit = {}) => {
      const route = `${init.method ?? 'GET'} ${url.replace('/api/v1', '')}`
      const body: unknown = typeof init.body === 'string' ? JSON.parse(init.body) : undefined
      calls.push({ route, body, headers: new Headers(init.headers) })
      const handler = handlers[route] ?? handlers[route.split('?')[0] ?? '']
      if (!handler) return Promise.reject(new Error(`No handler for ${route}`))
      const reply = handler(body)
      return Promise.resolve(
        new Response(reply.body === undefined ? null : JSON.stringify(reply.body), { status: reply.status }),
      )
    }),
  )
  return { calls, countOf: (route: string) => calls.filter((call) => call.route === route).length }
}

export const problem = (status: number, code: string, detail: string, fieldErrors?: unknown): Reply => ({
  status,
  body: { code, detail, fieldErrors },
})

export const ok = (body?: unknown) => () => ({ status: 200, body })

export const signedOut = {
  'GET /me': () => problem(401, 'NOT_AUTHENTICATED', 'Sign in to continue.'),
  'POST /auth/refresh': () => problem(401, 'SESSION_EXPIRED', 'Your session has ended.'),
}

export function person(overrides: Partial<Me> = {}): Me {
  return {
    id: 'u1',
    email: 'asha@example.com',
    fullName: 'Asha Rao',
    emailVerified: true,
    twoFactor: false,
    version: 0,
    permissions: [],
    contexts: [],
    ...overrides,
  }
}
