import { Suspense, type ReactNode } from 'react'
import { Navigate, type RouteObject } from 'react-router'

import { AccountPage } from '@/features/account/pages/AccountPage'
import { ConfirmEmailPage } from '@/features/auth/pages/ConfirmEmailPage'
import { ForgotPasswordPage } from '@/features/auth/pages/ForgotPasswordPage'
import { RegisterPage } from '@/features/auth/pages/RegisterPage'
import { ResetPasswordPage } from '@/features/auth/pages/ResetPasswordPage'
import { SignInPage } from '@/features/auth/pages/SignInPage'
import { useMay } from '@/features/auth/session'
import { AppLayout } from '@/layouts/AppLayout'
import { AuthLayout } from '@/layouts/AuthLayout'

import { CrashPage, NotFoundPage, NothingHere } from './errorPages'
import { GuestOnly, RequireSignIn } from './guards'
import { HomePage } from './HomePage'
import * as pages from './pages'

/** A page someone's role does not include looks like one that does not exist. The API refuses its data anyway. */
function Need({ permission, children }: { permission: string; children: ReactNode }) {
  return useMay()(permission) ? children : <NothingHere />
}

const page = (path: string, permission: string, element: ReactNode, children?: RouteObject[]): RouteObject => ({
  path,
  element: <Need permission={permission}>{element}</Need>,
  children,
})

/** Staff see everyone's appointments, a patient their own. */
function Appointments() {
  return useMay()('APPOINTMENT_VIEW') ? (
    <pages.AppointmentsPage />
  ) : (
    <Need permission="PATIENT_SELF">
      <pages.MyAppointmentsPage />
    </Need>
  )
}

function Booking() {
  const may = useMay()
  return may('APPOINTMENT_MANAGE') || may('PATIENT_SELF') ? <pages.BookPage /> : <NothingHere />
}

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
      {
        element: <AuthLayout />,
        children: [
          { path: '/reset-password', element: <ResetPasswordPage /> },
          { path: '/confirm-email', element: <ConfirmEmailPage /> },
          {
            path: '/register-hospital',
            element: (
              <Suspense>
                <pages.ApplyPage />
              </Suspense>
            ),
          },
        ],
      },
      {
        path: '/display/:key',
        element: (
          <Suspense>
            <pages.DisplayPage />
          </Suspense>
        ),
      },
      {
        element: <RequireSignIn />,
        children: [
          {
            element: <AppLayout />,
            children: [
              { path: '/', element: <HomePage /> },
              { path: '/account', element: <AccountPage /> },
              { path: '/notifications', element: <pages.NotificationsPage /> },
              { path: '/hospitals', element: <pages.HospitalsPage /> },
              { path: '/appointments', element: <Appointments /> },
              { path: '/book', element: <Booking /> },
              page('/history', 'PATIENT_SELF', <pages.HistoryPage />),
              page('/patients', 'PATIENT_VIEW', <pages.PatientsPage />),
              page('/waitlist', 'APPOINTMENT_MANAGE', <pages.WaitlistPage />),
              page('/time-off', 'CONSULT', <pages.TimeOffPage />),
              page('/reports', 'ANALYTICS_VIEW', <pages.ReportsPage />),
              page('/reports/what-if', 'ANALYTICS_VIEW', <pages.WhatIfPage />),
              page('/rooms', 'BRANCH_OPERATE', <pages.RoomsPage />),
              page('/staff', 'STAFF_MANAGE', <pages.StaffPage />),
              page('/audit', 'AUDIT_VIEW', <pages.AuditPage />),
              page('/setup', 'HOSPITAL_SETUP', <pages.SetupPage />, [
                { index: true, element: <Navigate to="branches" replace /> },
                { path: 'branches', element: <pages.BranchesTab /> },
                { path: 'departments', element: <pages.DepartmentsTab /> },
                { path: 'doctors', element: <pages.DoctorsTab /> },
                { path: 'queues', element: <pages.QueuesTab /> },
              ]),
              page('/platform/hospitals', 'PLATFORM_MANAGE', <pages.HospitalsAdminPage />),
              page('/platform/people', 'PLATFORM_MANAGE', <pages.PeoplePage />),
              page('/platform/messages', 'PLATFORM_MANAGE', <pages.MessagesPage />),
              page('/platform/settings', 'PLATFORM_MANAGE', <pages.SettingsPage />),
              { path: '*', element: <NothingHere /> },
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
