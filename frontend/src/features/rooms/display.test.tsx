import { screen } from '@testing-library/react'
import { expect, it } from 'vitest'

import { fakeServer, ok, problem } from '@/test/fakeServer'
import { renderApp } from '@/test/renderApp'

it('shows tokens and rooms on the waiting room screen without a login', async () => {
  const server = fakeServer({
    'GET /public/displays/secret.key': ok({
      branchId: 'b1',
      hospitalName: 'City Hospital',
      branchName: 'Andheri',
      timezone: 'Asia/Kolkata',
      announcements: ['Free check-up today'],
      lanes: [
        {
          queueId: 'q1',
          name: 'General',
          doctorName: 'Dr Meera Iyer',
          status: 'OPEN',
          now: [{ code: 'A-3', status: 'CALLED', room: 'Room 4', calledAt: new Date().toISOString() }],
          next: ['A-4', 'A-5'],
          recent: ['A-2'],
          waiting: 2,
        },
      ],
    }),
  })
  renderApp('/display/secret.key')
  expect(await screen.findByText('A-3')).toBeInTheDocument()
  expect(screen.getByText(/Room 4/)).toBeInTheDocument()
  expect(screen.getByText('A-2')).toBeInTheDocument()
  expect(screen.getByText('A-5')).toBeInTheDocument()
  expect(screen.getByText('Free check-up today')).toBeInTheDocument()
  expect(server.countOf('GET /me')).toBe(0)
})

it('says so when the screen was switched off', async () => {
  fakeServer({ 'GET /public/displays/old': () => problem(404, 'NOT_FOUND', 'Not found.') })
  renderApp('/display/old')
  expect(await screen.findByRole('heading', { name: 'This screen is switched off' })).toBeInTheDocument()
})
