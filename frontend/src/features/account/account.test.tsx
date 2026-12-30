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

it('turns two-step sign-in on and shows the recovery codes once', async () => {
  let on = false
  fakeServer({
    'GET /me': () => ({ status: 200, body: person({ twoFactor: on }) }),
    'GET /me/two-factor': () => ({ status: 200, body: { on, recoveryCodesLeft: 2 } }),
    'POST /me/two-factor/setup': (body) =>
      (body as { password: string }).password === 'correct horse'
        ? { status: 200, body: { secret: 'ABCDEFGH', uri: 'otpauth://totp/QueueLess:asha?secret=ABCDEFGH' } }
        : problem(422, 'PASSWORD_WRONG', 'The password is not correct.'),
    'POST /me/two-factor/confirm': () => {
      on = true
      return { status: 200, body: { recoveryCodes: ['AAAA-BBBB', 'CCCC-DDDD'] } }
    },
  })
  const { user } = renderApp('/account')
  await user.click(await screen.findByRole('button', { name: 'Turn on two-step sign-in' }))
  await user.type(await screen.findByLabelText('Password'), 'wrong')
  await user.click(screen.getByRole('button', { name: 'Continue' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('The password is not correct.')
  await user.clear(screen.getByLabelText('Password'))
  await user.type(screen.getByLabelText('Password'), 'correct horse')
  await user.click(screen.getByRole('button', { name: 'Continue' }))

  expect(await screen.findByText('ABCD EFGH')).toBeInTheDocument()
  expect(screen.getByRole('img', { name: 'QR code for your authenticator app' })).toBeInTheDocument()
  await user.type(screen.getByLabelText('Code'), '123456')
  await user.click(screen.getByRole('button', { name: 'Confirm code' }))
  expect(await screen.findByText('AAAA-BBBB')).toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: 'I have saved them' }))
  expect(await screen.findByText('2 recovery codes left.')).toBeInTheDocument()
  expect(screen.queryByText('AAAA-BBBB')).not.toBeInTheDocument()
})
