import { screen, waitFor, within } from '@testing-library/react'
import { expect, it } from 'vitest'

import { fakeServer, ok } from '@/test/fakeServer'
import { renderApp } from '@/test/renderApp'
import { personWith, signedInAs } from '@/test/samples'

const admin = signedInAs(personWith('HOSPITAL_ADMIN'))
const outcome = { people: 20, doctors: 1, averageWait: 30, longWait: 50, longestWait: 60, minutesToFinish: 200 }

it('shows the numbers of the server and limits them to one doctor', async () => {
  const server = fakeServer({
    ...admin,
    'GET /departments': ok([{ id: 'd1', branchId: 'b1', name: 'General Medicine', code: 'GEN', active: true }]),
    'GET /doctors': ok([{ id: 'doc1', departmentId: 'd1', displayName: 'Dr Meera Iyer', active: true, version: 0 }]),
    'GET /analytics/report': ok({
      from: '2026-12-24',
      to: '2026-12-30',
      summary: { issued: 50, served: 41, missed: 4, cancelled: 5, booked: 20, bookedMissed: 2, ratings: 0, busyPercent: 63 },
      days: [],
      hours: [],
      departments: [],
      doctors: [{ id: 'doc1', name: 'Dr Meera Iyer', served: 41, missed: 4, busyPercent: 63 }],
    }),
  })
  const { user } = renderApp('/reports')
  expect(await screen.findByText('Patients seen')).toBeInTheDocument()
  expect(screen.getByText('5 of 50')).toBeInTheDocument()
  expect(within(screen.getByRole('table', { name: 'Doctors' })).getByText('63%')).toBeInTheDocument()

  await user.selectOptions(screen.getByLabelText('Doctor'), 'Dr Meera Iyer')
  await waitFor(() => expect(server.calls.some((call) => call.route.includes('doctorId=doc1'))).toBe(true))
})

it('compares a past day with and without the change', async () => {
  const server = fakeServer({
    ...admin,
    'GET /queues': ok([{ id: 'q1', name: 'General' }]),
    'GET /simulations': ok([]),
    'POST /simulations': (body) => ({
      status: 200,
      body: { scenario: body, queueName: 'General', asItWas: outcome, changed: { ...outcome, doctors: 2, averageWait: 4 } },
    }),
  })
  const { user } = renderApp('/reports/what-if')
  await screen.findByRole('option', { name: 'General' })
  await user.selectOptions(screen.getByLabelText('Queue'), 'General')
  await user.clear(screen.getByLabelText('Doctors'))
  await user.type(screen.getByLabelText('Doctors'), '99')
  await user.click(screen.getByRole('button', { name: 'Run' }))
  expect(await screen.findByLabelText('Doctors')).toBeInvalid()
  expect(server.countOf('POST /simulations')).toBe(0)

  await user.clear(screen.getByLabelText('Doctors'))
  await user.type(screen.getByLabelText('Doctors'), '2')
  await user.click(screen.getByRole('button', { name: 'Run' }))
  expect(await screen.findByText('4 min')).toBeInTheDocument()
  expect(server.calls.find((call) => call.route === 'POST /simulations')?.body).toMatchObject({
    doctors: 2,
    openingChangeMinutes: 0,
  })
})
