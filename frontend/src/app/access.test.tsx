import { screen, waitFor, within } from '@testing-library/react'
import { expect, it } from 'vitest'

import { fakeServer, ok } from '@/test/fakeServer'
import { renderApp } from '@/test/renderApp'
import { personWith, signedInAs, snapshot } from '@/test/samples'

const menu = () => within(screen.getAllByRole('navigation', { name: 'Main' })[0]!)

it('shows a page of another role as missing, and does not ask for its data', async () => {
  const server = fakeServer(signedInAs(personWith('RECEPTIONIST')))
  renderApp('/reports')
  expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  expect(menu().queryByRole('link', { name: 'Reports' })).not.toBeInTheDocument()
  expect(server.calls.some((call) => call.route.includes('/analytics'))).toBe(false)
})

it('changes role: other pages, and nothing kept from the role before', async () => {
  let me = personWith('RECEPTIONIST', 'PATIENT')
  const server = fakeServer({
    ...signedInAs(me),
    'GET /me': () => ({ status: 200, body: me }),
    'GET /queues/live': ok([snapshot([])]),
    'GET /me/tokens': ok([]),
    'GET /me/appointments': ok([]),
    'GET /me/waitlist': ok([]),
    'GET /me/queues': ok([]),
    'POST /me/context': () => {
      me = personWith('PATIENT', 'RECEPTIONIST')
      return { status: 204 }
    },
  })
  const { user } = renderApp('/')
  await screen.findByRole('region', { name: 'Dr Meera Iyer' })
  expect(menu().getByRole('link', { name: 'Patients' })).toBeInTheDocument()

  await user.click(screen.getByRole('button', { name: 'Account menu' }))
  await user.click(await screen.findByRole('menuitem', { name: /Patient/ }))
  expect(await screen.findByRole('heading', { name: 'Your visits' })).toBeInTheDocument()
  expect(server.calls.find((call) => call.route === 'POST /me/context')?.body).toEqual({ assignmentId: 'PATIENT' })
  expect(menu().queryByRole('link', { name: 'Patients' })).not.toBeInTheDocument()
  await waitFor(() => expect(server.countOf('GET /me/notifications')).toBeGreaterThan(1))
})
