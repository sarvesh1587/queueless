import { text } from '@/lib/i18n/en'
import { clock, dayAndClock } from '@/lib/time'
import { cn } from '@/lib/utils'

import { AppointmentActions } from './AppointmentActions'
import type { Appointment } from './model'
import { StatusBadge } from './StatusBadge'

/** One appointment as its patient sees it. */
export function AppointmentCard({ appointment }: { appointment: Appointment }) {
  const offered = appointment.status === 'OFFERED'
  return (
    <article className={cn('space-y-3 rounded-2xl p-5 shadow-card', offered ? 'bg-signal/30' : 'bg-surface')}>
      {offered && <h2 className="text-lg font-bold">{text.appointments.offerTitle}</h2>}
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0">
          <p className="text-lg font-bold">{dayAndClock(appointment.startsAt, appointment.timezone)}</p>
          <p>
            {appointment.doctorName}, {appointment.visitType}
          </p>
          <p className="text-sm text-ink-soft">
            {appointment.departmentName}, {appointment.branchName}
          </p>
        </div>
        {!offered && <StatusBadge status={appointment.status} />}
      </div>
      {offered && appointment.offerExpiresAt && (
        <p className="font-semibold">
          {text.appointments.offerUntil(clock(appointment.offerExpiresAt, appointment.timezone))}
        </p>
      )}
      {appointment.doctorAway && <p className="font-semibold text-danger">{text.appointments.awayBody}</p>}
      <AppointmentActions appointment={appointment} />
    </article>
  )
}
