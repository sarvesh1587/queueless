import { screen, waitFor } from '@testing-library/react'
import { expect, it } from 'vitest'

import { fakeServer, ok, problem } from '@/test/fakeServer'
import { renderApp } from '@/test/renderApp'
import { personWith, signedInAs } from '@/test/samples'

import type { MyToken } from './useMyTokens'

const patient = signedInAs(personWith('PATIENT'))
const mine: MyToken = {
  id: 't1',
  queueId: 'q1',
  code: 'A-3',
  status: 'WAITING',
  lane: 'WALK_IN',
  queueName: 'General',
  departmentName: 'General Medicine',
  branchName: 'Andheri',
  doctorName: 'Dr Meera Iyer',
  queuedAt: '2026-12-30T05:00:00Z',
  queueStatus: 'OPEN',
  peopleAhead: 2,
  estimatedWait: { fromMinutes: 10, toMinutes: 20 },
  calculatedAt: '2026-12-30T05:30:00Z',
  line: [
    { code: 'A-1', status: 'IN_SERVICE', you: false },
    { code: 'A-3', status: 'WAITING', you: true },
  ],
}
const home = {
  ...patient,
  'GET /me/appointments': ok([]),
  'GET /me/waitlist': ok([]),
  'GET /me/queues': ok([]),
}

it('shows the place in the line, the estimate and nobody else by name', async () => {
  fakeServer({ ...home, 'GET /me/tokens': ok([mine]) })
  renderApp('/')
  const card = await screen.findByRole('article', { name: 'Your token A-3' })
  expect(card).toHaveTextContent('2ahead of you')
  expect(card).toHaveTextContent('10 to 20 min')
  expect(card).toHaveTextContent('A-3You')
})

it('sends a called patient to the room', async () => {
  fakeServer({ ...home, 'GET /me/tokens': ok([{ ...mine, status: 'CALLED', room: 'Room 4' }]) })
  renderApp('/')
  expect(await screen.findByText(/go to Room 4/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: 'Leave the queue' })).not.toBeInTheDocument()
})

it('asks before giving up a place', async () => {
  let tokens = [mine]
  const server = fakeServer({
    ...home,
    'GET /me/tokens': () => ({ status: 200, body: tokens }),
    'POST /me/tokens/t1/leave': () => {
      tokens = []
      return { status: 204 }
    },
  })
  const { user } = renderApp('/')
  await user.click(await screen.findByRole('button', { name: 'Leave the queue' }))
  const dialog = await screen.findByRole('dialog')
  expect(server.countOf('POST /me/tokens/t1/leave')).toBe(0)
  const confirm = [...dialog.querySelectorAll('button')].find((button) => button.textContent === 'Leave the queue')
  await user.click(confirm!)
  await waitFor(() => expect(screen.queryByRole('article')).not.toBeInTheDocument())
})

it('books a free time, and offers the rest when someone else was faster', async () => {
  let free = ['2026-12-31T04:00:00Z', '2026-12-31T04:20:00Z']
  let refuse = true
  const server = fakeServer({
    ...home,
    'GET /directory/organizations': ok([{ id: 'org1', name: 'City Hospital', slug: 'city' }]),
    'GET /directory/organizations/city': ok({
      id: 'org1',
      name: 'City Hospital',
      slug: 'city',
      branches: [
        {
          id: 'b1',
          name: 'Andheri',
          timezone: 'Asia/Kolkata',
          departments: [
            {
              id: 'd1',
              name: 'General Medicine',
              visitTypes: [{ id: 'v1', name: 'First visit', durationMinutes: 20 }],
              doctors: [{ id: 'doc1', name: 'Dr Meera Iyer' }],
            },
          ],
        },
      ],
    }),
    'GET /slots': () => ({ status: 200, body: free.map((start) => ({ start, end: start })) }),
    'POST /appointments': () => {
      if (!refuse) return { status: 201, body: {} }
      refuse = false
      free = free.slice(1)
      return problem(409, 'SLOT_TAKEN', 'This time was just taken.')
    },
  })
  const { router, user } = renderApp('/book')
  // One visit type and one doctor, so they are chosen already.
  await user.selectOptions(await screen.findByLabelText('Department'), 'General Medicine')
  await user.click(await screen.findByRole('radio', { name: '9:30 am' }))
  await user.click(screen.getByRole('button', { name: 'Book this time' }))
  await waitFor(() => expect(screen.queryByRole('radio', { name: '9:30 am' })).not.toBeInTheDocument())
  await user.click(screen.getByRole('radio', { name: '9:50 am' }))
  await user.click(screen.getByRole('button', { name: 'Book this time' }))
  await waitFor(() => expect(router.state.location.pathname).toBe('/appointments'))

  const attempts = server.calls.filter((call) => call.route === 'POST /appointments')
  expect(attempts[1]?.body).toMatchObject({ doctorId: 'doc1', consultationTypeId: 'v1', startsAt: free[0] })
  // A refusal ends the first wish, so the second must not get its remembered answer.
  expect(attempts[0]?.headers.get('Idempotency-Key')).not.toBe(attempts[1]?.headers.get('Idempotency-Key'))
})
