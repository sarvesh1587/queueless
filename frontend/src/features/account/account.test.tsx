import { screen } from '@testing-library/react'
import { expect, it } from 'vitest'

import { fakeServer, person, problem } from '@/test/fakeServer'
import { renderApp } from '@/test/renderApp'

it('saves with the version that was shown, and explains a conflict', async () => {
  let current = person({ version: 3 })
  const server = fakeServer({
    'GET /me': () => ({ status: 200, body: current }),
    'PATCH /me': () => {
      current = person({ version: 4, fullName: 'Changed Elsewhere' })
      return problem(409, 'STALE_VERSION', 'Someone else changed this record.')
    },
  })
  const { user } = renderApp('/account')
  const name = await screen.findByLabelText('Full name')
  expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled()
  await user.clear(name)
  await user.type(name, 'Asha R')
  await user.click(screen.getByRole('button', { name: 'Save changes' }))

  expect(await screen.findByRole('alert')).toHaveTextContent('changed in another window')
  expect(name).toHaveValue('Changed Elsewhere')
  expect(server.calls.find((call) => call.route === 'PATCH /me')?.body).toEqual({
    fullName: 'Asha R',
    phone: '',
    version: 3,
  })
})
