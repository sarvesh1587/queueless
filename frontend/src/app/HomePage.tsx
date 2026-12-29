import { useCurrentUser } from '@/features/auth/currentUser'

import { HospitalsPage, LivePage, PatientHomePage, UsagePage } from './pages'

/** Everyone starts at the page they need most. */
export function HomePage() {
  const { permissions } = useCurrentUser()
  if (permissions.includes('PLATFORM_MANAGE')) return <UsagePage />
  if (permissions.includes('QUEUE_VIEW')) return <LivePage />
  if (permissions.includes('PATIENT_SELF')) return <PatientHomePage />
  return <HospitalsPage />
}
