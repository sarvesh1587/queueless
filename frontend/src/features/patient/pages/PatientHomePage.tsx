import { Link } from 'react-router'

import { Empty, Loaded, Page } from '@/components/Page'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { AppointmentCard } from '@/features/appointments/AppointmentCard'
import type { Appointment } from '@/features/appointments/model'
import { LeaveWaitlist } from '@/features/appointments/pages/WaitlistPage'
import { useAction, useGet, useOnce, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { plainDay } from '@/lib/time'

import { TokenCard } from '../TokenCard'
import { useMyTokens } from '../useMyTokens'

export function PatientHomePage() {
  const tokens = useMyTokens()
  const appointments = useGet<Appointment[]>('/me/appointments', { every: 60_000 })
  const waitlist = useGet<Schemas['WaitlistEntry'][]>('/me/waitlist')
  const coming = appointments.data?.filter((item) => item.actions.length > 0) ?? []
  const offers = coming.filter((item) => item.status === 'OFFERED')
  const booked = coming.filter((item) => item.status !== 'OFFERED')

  return (
    <Page
      title={text.patientHome.title}
      actions={
        <Button asChild variant="primary">
          <Link to="/book">{text.appointments.book}</Link>
        </Button>
      }
    >
      <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <div className="space-y-5">
          {offers.map((offer) => (
            <AppointmentCard key={offer.id} appointment={offer} />
          ))}
          <Loaded
            query={tokens}
            empty={<Empty title={text.patientHome.nothing} body={text.patientHome.nothingBody} />}
          >
            {(mine) => mine.map((token) => <TokenCard key={token.id} token={token} />)}
          </Loaded>
        </div>
        <div className="space-y-5">
          {booked.length > 0 && (
            <section className="space-y-3">
              <h2 className="text-lg font-bold">{text.appointments.upcoming}</h2>
              {booked.slice(0, 3).map((appointment) => (
                <AppointmentCard key={appointment.id} appointment={appointment} />
              ))}
            </section>
          )}
          <JoinQueue taken={tokens.data?.map((token) => token.queueId) ?? []} />
          {waitlist.data && waitlist.data.length > 0 && (
            <Card className="space-y-3">
              <h2 className="text-lg font-bold">{text.waitlist.own}</h2>
              <ul className="divide-y divide-line">
                {waitlist.data.map((entry) => (
                  <li key={entry.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
                    <div>
                      <p className="font-semibold">
                        {entry.doctorName ?? text.booking.anyDoctor}, {entry.visitType}
                      </p>
                      <p className="text-sm text-ink-soft">
                        {text.waitlist.dates(plainDay(entry.dateFrom), plainDay(entry.dateTo))}
                      </p>
                    </div>
                    <LeaveWaitlist id={entry.id} />
                  </li>
                ))}
              </ul>
            </Card>
          )}
        </div>
      </div>
    </Page>
  )
}

/** Only queues whose hospital allows it. */
function JoinQueue({ taken }: { taken: string[] }) {
  const queues = useGet<Schemas['JoinableQueue'][]>('/me/queues', { every: 60_000 })
  const once = useOnce()
  const join = useAction((queueId: string) => once('/me/tokens', { queueId }), { refresh: ['my-tokens', 'my-queues'] })
  const open = queues.data?.filter((queue) => !taken.includes(queue.queueId)) ?? []
  if (open.length === 0) return null
  return (
    <Card className="space-y-3">
      <h2 className="text-lg font-bold">{text.patientHome.joinTitle}</h2>
      <ul className="divide-y divide-line">
        {open.map((queue) => (
          <li key={queue.queueId} className="flex items-center justify-between gap-4 py-3">
            <div className="min-w-0">
              <p className="truncate font-semibold">{queue.doctorName ?? queue.name}</p>
              <p className="truncate text-sm text-ink-soft">
                {queue.departmentName}, {queue.branchName}
              </p>
              <p className="text-sm font-semibold">
                {queue.open ? text.patientHome.waiting(queue.waiting) : text.patientHome.joinClosed}
              </p>
            </div>
            <Button
              size="small"
              variant="outline"
              aria-label={`${text.patientHome.join}: ${queue.doctorName ?? queue.name}`}
              disabled={!queue.open || join.isPending}
              busy={join.isPending && join.variables === queue.queueId}
              onClick={() => join.mutate(queue.queueId)}
            >
              {text.patientHome.join}
            </Button>
          </li>
        ))}
      </ul>
    </Card>
  )
}
