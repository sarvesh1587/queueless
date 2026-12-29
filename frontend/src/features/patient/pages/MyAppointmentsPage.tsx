import { Link } from 'react-router'

import { Empty, Loaded, Page } from '@/components/Page'
import { Button } from '@/components/ui/button'
import { AppointmentCard } from '@/features/appointments/AppointmentCard'
import type { Appointment } from '@/features/appointments/model'
import { useGet } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

export function MyAppointmentsPage() {
  const query = useGet<Appointment[]>('/me/appointments', { every: 60_000 })
  const book = (
    <Button asChild>
      <Link to="/book">{text.appointments.book}</Link>
    </Button>
  )
  return (
    <Page title={text.appointments.title} actions={query.data?.length !== 0 && book}>
      <Loaded
        query={query}
        empty={<Empty title={text.appointments.noneOwn} body={text.appointments.noneOwnBody} action={book} />}
      >
        {(all) => {
          const open = (item: Appointment) => item.actions.length > 0 || item.status === 'CHECKED_IN'
          return (
            <>
              <Group title={text.appointments.upcoming} items={all.filter(open)} />
              <Group title={text.appointments.past} items={all.filter((item) => !open(item))} />
            </>
          )
        }}
      </Loaded>
    </Page>
  )
}

function Group({ title, items }: { title: string; items: Appointment[] }) {
  if (items.length === 0) return null
  return (
    <section className="space-y-3">
      <h2 className="text-lg font-bold">{title}</h2>
      <div className="grid gap-4 md:grid-cols-2">
        {items.map((item) => (
          <AppointmentCard key={item.id} appointment={item} />
        ))}
      </div>
    </section>
  )
}
