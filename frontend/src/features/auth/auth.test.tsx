import { screen, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'

import { fakeServer, person, problem, signedOut } from '@/test/fakeServer'
import { renderApp } from '@/test/renderApp'

describe('signing in', () => {
  it('returns to the page that was asked for', async () => {
    let signedIn = false
    const server = fakeServer({
      ...signedOut,
      'GET /me': () => (signedIn ? { status: 200, body: person() } : signedOut['GET /me']()),
      'POST /auth/login': () => {
        signedIn = true
        return { status: 204 }
      },
    })
    const { router, user } = renderApp('/account')
    await user.type(await screen.findByLabelText('Email'), ' asha@example.com ')
    await user.type(screen.getByLabelText('Password'), 'correct horse')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('heading', { name: 'Account' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/account')
    const login = server.calls.find((call) => call.route === 'POST /auth/login')
    expect(login?.body).toEqual({ email: 'asha@example.com', password: 'correct horse' })
    expect(login?.headers.get('X-XSRF-TOKEN')).toBe('test-csrf')
  })

  it('shows the refusal and stays on the form', async () => {
    fakeServer({
      ...signedOut,
      'POST /auth/login': () => problem(401, 'INVALID_CREDENTIALS', 'The email or password is not correct.'),
    })
    const { user } = renderApp('/login')
    await user.type(await screen.findByLabelText('Email'), 'asha@example.com')
    await user.type(screen.getByLabelText('Password'), 'wrong')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('The email or password is not correct.')
  })

  it('checks the form before calling the server', async () => {
    const server = fakeServer(signedOut)
    const { user } = renderApp('/login')
    await user.click(await screen.findByRole('button', { name: 'Sign in' }))
    expect(await screen.findByText('Enter a valid email address.')).toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toBeInvalid()
    expect(server.countOf('POST /auth/login')).toBe(0)
  })
})

describe('two-step sign-in', () => {
  it('asks for a code after the password and sends all three together', async () => {
    let signedIn = false
    const server = fakeServer({
      ...signedOut,
      'GET /me': () => (signedIn ? { status: 200, body: person() } : signedOut['GET /me']()),
      'POST /auth/login': (body) => {
        const { code } = body as { code?: string }
        if (!code) return problem(401, 'TWO_FACTOR_REQUIRED', 'Enter the code from your authenticator app.')
        if (code !== '123456') return problem(422, 'TWO_FACTOR_INVALID', 'This code is wrong or was already used.')
        signedIn = true
        return { status: 204 }
      },
    })
    const { user } = renderApp('/account')
    await user.type(await screen.findByLabelText('Email'), 'asha@example.com')
    await user.type(screen.getByLabelText('Password'), 'correct horse')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    const code = await screen.findByLabelText('Code')
    expect(code).toHaveValue('')
    await user.type(code, '999999')
    await user.click(screen.getByRole('button', { name: 'Continue' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('wrong or was already used')
    await user.clear(code)
    await user.type(code, '123456')
    await user.click(screen.getByRole('button', { name: 'Continue' }))
    expect(await screen.findByRole('heading', { name: 'Account' })).toBeInTheDocument()
    expect(server.calls.findLast((call) => call.route === 'POST /auth/login')?.body).toEqual({
      email: 'asha@example.com',
      password: 'correct horse',
      code: '123456',
    })
  })
})

describe('confirming an email', () => {
  it('waits for a click, so a mail scanner cannot use up the link', async () => {
    window.history.replaceState(null, '', '/confirm-email#token=secret-token')
    const server = fakeServer({ ...signedOut, 'POST /auth/email/confirm': () => ({ status: 204 }) })
    const { user } = renderApp('/confirm-email')
    const confirm = await screen.findByRole('button', { name: 'Confirm this address' })
    expect(server.countOf('POST /auth/email/confirm')).toBe(0)
    expect(window.location.hash).toBe('')
    await user.click(confirm)
    expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument()
    expect(server.calls.find((call) => call.route === 'POST /auth/email/confirm')?.body).toEqual({ token: 'secret-token' })
  })

  it('reminds a signed-in person and sends another link', async () => {
    const server = fakeServer({
      'GET /me': () => ({ status: 200, body: person({ emailVerified: false }) }),
      'POST /me/email-confirmation': () => ({ status: 202 }),
    })
    const { user } = renderApp('/account')
    await user.click(await screen.findByRole('button', { name: 'Send a new link' }))
    await waitFor(() => expect(server.countOf('POST /me/email-confirmation')).toBe(1))
    expect(screen.getByRole('button', { name: 'Turn on two-step sign-in' })).toBeDisabled()
  })
})

describe('registering', () => {
  it('puts server messages next to their fields', async () => {
    fakeServer({
      ...signedOut,
      'POST /auth/register': () =>
        problem(400, 'VALIDATION_FAILED', 'Some fields are not valid.', [{ field: 'phone', message: 'Not reachable.' }]),
    })
    const { user } = renderApp('/register')
    await user.type(await screen.findByLabelText('Full name'), 'Asha Rao')
    await user.type(screen.getByLabelText('Email'), 'asha@example.com')
    await user.type(screen.getByLabelText(/Mobile number/), '+919812345678')
    await user.type(screen.getByLabelText('Password'), 'a long password')
    await user.click(screen.getByRole('button', { name: 'Create account' }))
    expect(await screen.findByText('Not reachable.')).toBeInTheDocument()
    expect(screen.getByLabelText(/Mobile number/)).toBeInvalid()
  })

  it('measures the password limit in bytes, as the server does', async () => {
    const server = fakeServer(signedOut)
    const { user } = renderApp('/register')
    await user.type(await screen.findByLabelText('Password'), 'अ'.repeat(25))
    await user.click(screen.getByRole('button', { name: 'Create account' }))
    expect(await screen.findByText(/too long/)).toBeInTheDocument()
    expect(server.countOf('POST /auth/register')).toBe(0)
  })
})

describe('resetting a password', () => {
  it('sends the token from the link and removes it from the address bar', async () => {
    window.history.replaceState(null, '', '/reset-password#token=secret-token')
    const server = fakeServer({ ...signedOut, 'POST /auth/password/reset': () => ({ status: 204 }) })
    const { router, user } = renderApp('/reset-password')
    await user.type(screen.getByLabelText('New password'), 'a brand new password')
    expect(window.location.hash).toBe('')
    await user.click(screen.getByRole('button', { name: 'Set new password' }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
    expect(server.calls.find((call) => call.route === 'POST /auth/password/reset')?.body).toEqual({
      token: 'secret-token',
      password: 'a brand new password',
    })
  })
})

describe('an open session', () => {
  it('signs out and leaves the protected page', async () => {
    fakeServer({ 'GET /me': () => ({ status: 200, body: person() }), 'POST /auth/logout': () => ({ status: 204 }) })
    const { router, user } = renderApp('/')
    await user.click(await screen.findByRole('button', { name: 'Account menu' }))
    await user.click(await screen.findByRole('menuitem', { name: 'Sign out' }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
  })

  it('offers a retry when the server cannot be reached, instead of the sign-in form', async () => {
    let online = false
    fakeServer({
      'GET /me': () => {
        if (!online) throw new TypeError('offline')
        return { status: 200, body: person() }
      },
    })
    const { user } = renderApp('/')
    const retry = await screen.findByRole('button', { name: 'Try again' }, { timeout: 8000 })
    online = true
    await user.click(retry)
    expect(await screen.findByRole('heading', { name: 'Join a hospital' })).toBeInTheDocument()
  }, 12_000)
})
