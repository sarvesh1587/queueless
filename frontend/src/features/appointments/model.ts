import { useQuery } from '@tanstack/react-query'

import { useCurrentUser } from '@/features/auth/currentUser'
import { activeContext } from '@/features/auth/session'
import { api } from '@/lib/api/client'
import type { Schemas } from '@/lib/api/hooks'

export type Appointment = Schemas['AppointmentResponse']
export type Catalog = Schemas['HospitalDetail']

/** What can be booked in the hospital the person is using now: its branches, departments, visit types and doctors. */
export function useCatalog() {
  const organizationId = activeContext(useCurrentUser())?.organizationId
  return useQuery({
    queryKey: ['directory', organizationId],
    enabled: organizationId !== undefined,
    queryFn: async () => {
      const hospitals = await api.get<Schemas['HospitalSummary'][]>('/directory/organizations')
      const slug = hospitals.find((hospital) => hospital.id === organizationId)?.slug
      return api.get<Catalog>(`/directory/organizations/${slug}`)
    },
  })
}
