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
    expect(await screen.findByRole('heading', { name: 'Hello, Asha Rao' })).toBeInTheDocument()
  }, 12_000)
})
