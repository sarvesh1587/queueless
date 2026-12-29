import { screen } from '@testing-library/react'
import { expect, it } from 'vitest'

import { fakeServer, person } from '@/test/fakeServer'
import { renderApp } from '@/test/renderApp'

const contexts = [
  { assignmentId: 'a1', role: 'BRANCH_MANAGER' as const, organizationName: 'City Hospital', branchName: 'Andheri' },
  { assignmentId: 'a2', role: 'HOSPITAL_ADMIN' as const, organizationName: 'Lake Clinic' },
]

it('shows the active role and switches to another', async () => {
  let active = 'a1'
  const server = fakeServer({
    'GET /me': () => ({ status: 200, body: person({ activeAssignmentId: active, contexts }) }),
    'POST /me/context': () => {
      active = 'a2'
      return { status: 204 }
    },
  })
  const { user } = renderApp('/')
  expect(await screen.findByText('City Hospital, Andheri')).toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: 'Switch: Hospital admin, Lake Clinic, All branches' }))
  expect(await screen.findByRole('button', { name: /Switch: Branch manager/ })).toBeInTheDocument()
  expect(server.calls.find((call) => call.route === 'POST /me/context')?.body).toEqual({ assignmentId: 'a2' })
})

it('tells a new account what happens next', async () => {
  fakeServer({ 'GET /me': () => ({ status: 200, body: person() }) })
  renderApp('/')
  expect(await screen.findByRole('heading', { name: 'Your account is ready' })).toBeInTheDocument()
})
