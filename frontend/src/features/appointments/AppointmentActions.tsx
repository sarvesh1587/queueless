import { useState } from 'react'
import { toast } from 'sonner'

import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Button } from '@/components/ui/button'
import { Dialog } from '@/components/ui/dialog'
import { api } from '@/lib/api/client'
import { useAction, useOnce } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { today } from '@/lib/time'

import type { Appointment } from './model'
import { SlotPicker } from './SlotPicker'

type Action = Appointment['actions'][number]

const paths = {
  CONFIRM: 'confirm',
  ACCEPT_OFFER: 'accept-offer',
  DECLINE_OFFER: 'decline-offer',
} as const

const refresh = ['appointments', 'slots', 'queues', 'waitlist', 'patients', 'my-appointments', 'my-tokens', 'my-waitlist']

/** The buttons the server allows for this appointment. */
export function AppointmentActions({ appointment }: { appointment: Appointment }) {
  const [open, setOpen] = useState<'CANCEL' | 'RESCHEDULE' | null>(null)
  const once = useOnce()
  const base = `/appointments/${appointment.id}`
  const act = useAction(({ action, reason }: { action: Action; reason?: string }) => {
    if (action === 'CHECK_IN') return once(`${base}/check-in`)
    if (action === 'CANCEL') return api.post(`${base}/cancel`, { reason })
    return api.post(`${base}/${paths[action as keyof typeof paths]}`)
  }, { refresh })
  const said = (action: Action) => () => void toast.success(text.appointments.done[action])
  const named = `${appointment.patientName}, ${appointment.doctorName}`

  return (
    <div className="flex flex-wrap gap-2">
      {appointment.actions.map((action) => (
        <Button
          key={action}
          size="small"
          variant={action === 'CHECK_IN' || action === 'ACCEPT_OFFER' ? 'signal' : 'outline'}
          aria-label={`${text.appointments.actions[action]}: ${named}`}
          busy={act.isPending && act.variables.action === action}
          disabled={act.isPending}
          onClick={() =>
            action === 'CANCEL' || action === 'RESCHEDULE' ? setOpen(action) : act.mutate({ action }, { onSuccess: said(action) })
          }
        >
          {text.appointments.actions[action]}
        </Button>
      ))}
      {open === 'CANCEL' && (
        <ConfirmDialog
          title={text.appointments.cancelTitle}
          body={text.appointments.cancelBody}
          confirmLabel={text.appointments.actions.CANCEL}
          withReason
          busy={act.isPending}
          onConfirm={(reason) => act.mutate({ action: 'CANCEL', reason }, { onSuccess: said('CANCEL'), onSettled: () => setOpen(null) })}
          onClose={() => setOpen(null)}
        />
      )}
      {open === 'RESCHEDULE' && <MoveDialog appointment={appointment} onClose={() => setOpen(null)} />}
    </div>
  )
}

function MoveDialog({ appointment, onClose }: { appointment: Appointment; onClose: () => void }) {
  const zone = appointment.timezone
  const earliest = today(zone)
  const planned = today(zone, new Date(appointment.startsAt))
  const [date, setDate] = useState(planned > earliest ? planned : earliest)
  const [startsAt, setStartsAt] = useState<string | null>(null)
  const once = useOnce()
  const move = useAction(() => once(`/appointments/${appointment.id}/reschedule`, { startsAt }), {
    refresh,
    done: text.appointments.done.RESCHEDULE,
  })
  return (
    <Dialog
      open
      onOpenChange={onClose}
      title={text.appointments.moveTitle}
      body={`${appointment.doctorName}, ${appointment.visitType}`}
    >
      <div className="space-y-5">
        <SlotPicker
          doctorId={appointment.doctorId}
          typeId={appointment.consultationTypeId}
          timeZone={zone}
          date={date}
          earliest={earliest}
          onDate={(next) => {
            setDate(next)
            setStartsAt(null)
          }}
          value={startsAt}
          onChange={setStartsAt}
        />
        <Button
          disabled={!startsAt}
          busy={move.isPending}
          onClick={() => move.mutate(undefined, { onSuccess: onClose, onError: () => setStartsAt(null) })}
        >
          {text.appointments.move}
        </Button>
      </div>
    </Dialog>
  )
}
