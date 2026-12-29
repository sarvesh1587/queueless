import type { RouteObject } from 'react-router'

import { AccountPage } from '@/features/account/pages/AccountPage'
import { ForgotPasswordPage } from '@/features/auth/pages/ForgotPasswordPage'
import { RegisterPage } from '@/features/auth/pages/RegisterPage'
import { ResetPasswordPage } from '@/features/auth/pages/ResetPasswordPage'
import { SignInPage } from '@/features/auth/pages/SignInPage'
import { HomePage } from '@/features/home/pages/HomePage'
import { AppLayout } from '@/layouts/AppLayout'
import { AuthLayout } from '@/layouts/AuthLayout'

import { CrashPage, NotFoundPage } from './errorPages'
import { GuestOnly, RequireSignIn } from './guards'

export const routes: RouteObject[] = [
  {
    errorElement: <CrashPage />,
    children: [
      {
        element: <GuestOnly />,
        children: [
          {
            element: <AuthLayout />,
            children: [
              { path: '/login', element: <SignInPage /> },
              { path: '/register', element: <RegisterPage /> },
              { path: '/forgot-password', element: <ForgotPasswordPage /> },
            ],
          },
        ],
      },
      // Open to signed-in people too: someone may follow a reset link in a browser with a live session.
      { element: <AuthLayout />, children: [{ path: '/reset-password', element: <ResetPasswordPage /> }] },
      {
        element: <RequireSignIn />,
        children: [
          {
            element: <AppLayout />,
            children: [
              { path: '/', element: <HomePage /> },
              { path: '/account', element: <AccountPage /> },
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
