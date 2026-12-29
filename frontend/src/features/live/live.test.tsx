import { screen, waitFor, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'

import { fakeServer, ok, problem } from '@/test/fakeServer'
import { renderApp } from '@/test/renderApp'
import { entry, personWith, signedInAs, snapshot } from '@/test/samples'

const reception = signedInAs(personWith('RECEPTIONIST'))
const lane = () => screen.findByRole('region', { name: 'Dr Meera Iyer' })

describe('the board of the day', () => {
  it('calls the next patient and shows the new state', async () => {
    let queue = snapshot([entry('A-1'), entry('A-2')])
    const server = fakeServer({
      ...reception,
      'GET /queues/live': () => ({ status: 200, body: [queue] }),
      'POST /queues/q1/call-next': () => {
        queue = snapshot([entry('A-1', { status: 'CALLED', calledAt: '2026-12-30T05:31:00Z' }), entry('A-2')])
        return { status: 200, body: { id: 'A-1', queueId: 'q1', code: 'A-1', status: 'CALLED' } }
      },
    })
    const { user } = renderApp('/')
    expect(await screen.findByRole('heading', { name: '2 people waiting, 1 queue' })).toBeInTheDocument()
    await user.click(await screen.findByRole('button', { name: 'Call A-1' }))

    // Times are the hospital's, whatever zone the browser is in.
    expect(await screen.findByText(/11:01 am/)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '1 person waiting, 1 queue' })).toBeInTheDocument()
    const call = server.calls.find((each) => each.route === 'POST /queues/q1/call-next')
    expect(call?.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/)
  })

  it('offers only the actions the server allows', async () => {
    fakeServer({
      ...reception,
      'GET /queues/live': ok([snapshot([entry('A-1', { actions: ['SKIP', 'CANCEL'] })])]),
    })
    const { user } = renderApp('/')
    await user.click(await screen.findByRole('button', { name: /A-1, Patient A-1/ }))
    const names = (await screen.findAllByRole('menuitem')).map((item) => item.textContent)
    expect(names).toEqual(['Skip', 'Cancel token', 'History'])
  })

  it('reads the queue again when an action comes too late', async () => {
    let served = 0
    const server = fakeServer({
      ...reception,
      'GET /queues/live': () => ({ status: 200, body: [snapshot([entry('A-1', { actions: ['SKIP'] })], { served })] }),
      'POST /tokens/A-1/skip': () => {
        served = 7
        return problem(409, 'CONFLICT', 'Somebody else changed this token.')
      },
    })
    const { user } = renderApp('/')
    await user.click(await screen.findByRole('button', { name: /A-1, Patient A-1/ }))
    await user.click(await screen.findByRole('menuitem', { name: 'Skip' }))
    expect(await screen.findByText(/7 seen today/)).toBeInTheDocument()
    expect(server.countOf('POST /tokens/A-1/skip')).toBe(1)
  })

  it('has no call button in a paused queue, and says why it is paused', async () => {
    fakeServer({
      ...reception,
      'GET /queues/live': ok([snapshot([entry('A-1')], { status: 'PAUSED', pausedReason: 'Lunch' })]),
    })
    renderApp('/')
    expect(within(await lane()).getByText('Lunch')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^Call/ })).not.toBeInTheDocument()
  })

  it('finds a patient by name', async () => {
    fakeServer({
      ...reception,
      'GET /queues/live': ok([snapshot([entry('A-1', { patientName: 'Leela Nair' }), entry('A-2', { patientName: 'Vikram Das' })])]),
    })
    const { user } = renderApp('/')
    await user.type(await screen.findByRole('searchbox'), 'vik')
    await waitFor(() => expect(screen.queryByText('Leela Nair')).not.toBeInTheDocument())
    expect(screen.getByText('Vikram Das')).toBeInTheDocument()
  })
})

it('registers a walk-in and gives a token in one go', async () => {
  const server = fakeServer({
    ...reception,
    'GET /queues/live': ok([snapshot([])]),
    'GET /consultation-types': ok([]),
    'POST /patients': (body) => ({
      status: 201,
      body: { id: 'p9', patientNumber: 'P000009', hasLogin: false, version: 0, ...(body as object) },
    }),
    'POST /queues/q1/tokens': () => ({ status: 201, body: { id: 't1', queueId: 'q1', code: 'A-3', status: 'WAITING' } }),
  })
  const { user } = renderApp('/')
  await user.click(await screen.findByRole('button', { name: 'New walk-in' }))
  await user.click(screen.getByRole('button', { name: 'Register patient' }))
  await user.type(screen.getByLabelText('Full name'), 'Zubin Mistry')
  await user.type(screen.getByLabelText(/Mobile number/), '98111 22333')
  await user.click(screen.getByRole('button', { name: 'Register patient' }))
  await user.click(await screen.findByRole('button', { name: 'Give token' }))

  await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  const sent = (route: string) => server.calls.find((call) => call.route === route)?.body
  expect(sent('POST /patients')).toMatchObject({ fullName: 'Zubin Mistry', phone: '+919811122333' })
  expect(sent('POST /queues/q1/tokens')).toMatchObject({ patientId: 'p9', urgency: 'ROUTINE' })
})

it('lets a doctor start and finish the visit', async () => {
  let token = entry('A-1', { status: 'CALLED', calledAt: '2026-12-30T05:31:00Z', actions: ['START'] })
  fakeServer({
    ...signedInAs(personWith('DOCTOR')),
    'GET /queues/live': () => ({ status: 200, body: [snapshot(token.status === 'COMPLETED' ? [] : [token])] }),
    'GET /doctors/me/summary': ok({ doctorId: 'doc1', served: 0, waiting: 0, missed: 0 }),
    'GET /counters': ok([]),
    'POST /tokens/A-1/start': () => {
      token = { ...token, status: 'IN_SERVICE', startedAt: '2026-12-30T05:32:00Z', actions: ['COMPLETE'] }
      return { status: 200 }
    },
    'POST /tokens/A-1/complete': () => {
      token = { ...token, status: 'COMPLETED' }
      return { status: 200 }
    },
  })
  const { user } = renderApp('/')
  await user.click(await screen.findByRole('button', { name: 'Start A-1' }))
  const complete = await screen.findByRole('button', { name: 'Complete A-1' })
  await waitFor(() => expect(complete).toBeEnabled())
  await user.click(complete)
  await waitFor(() => expect(screen.queryByText('A-1')).not.toBeInTheDocument())
})
