import { describe, expect, it } from 'vitest'

import { fakeServer, problem } from '@/test/fakeServer'

import { api, ApiError } from './client'

describe('api client', () => {
  it('refreshes once for several expired requests, then repeats them', async () => {
    let fresh = false
    const answer = () => (fresh ? { status: 200, body: 'ok' } : problem(401, 'NOT_AUTHENTICATED', 'expired'))
    const server = fakeServer({
      'GET /a': answer,
      'GET /b': answer,
      'POST /auth/refresh': () => {
        fresh = true
        return { status: 204 }
      },
    })
    await expect(Promise.all([api.get('/a'), api.get('/b')])).resolves.toEqual(['ok', 'ok'])
    expect(server.countOf('POST /auth/refresh')).toBe(1)
  })

  it('does not loop when the refresh is refused', async () => {
    const server = fakeServer({
      'GET /a': () => problem(401, 'NOT_AUTHENTICATED', 'expired'),
      'POST /auth/refresh': () => problem(401, 'SESSION_EXPIRED', 'ended'),
    })
    await expect(api.get('/a')).rejects.toMatchObject({ status: 401 })
    expect(server.countOf('GET /a')).toBe(1)
  })

  it('does not mistake an outage during refresh for a signed-out user', async () => {
    fakeServer({
      'GET /a': () => problem(401, 'NOT_AUTHENTICATED', 'expired'),
      'POST /auth/refresh': () => ({ status: 503 }),
    })
    await expect(api.get('/a')).rejects.toMatchObject({ status: 503 })
  })

  it('reports a lost connection and a non-JSON error page as ApiError', async () => {
    fakeServer({ 'GET /html': () => ({ status: 502 }) })
    await expect(api.get('/gone')).rejects.toMatchObject({ status: 0, code: 'NETWORK' })
    await expect(api.get('/html')).rejects.toBeInstanceOf(ApiError)
  })
})
