import { useState } from 'react'
import { useNavigate } from 'react-router'

import { Loaded, Page } from '@/components/Page'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { useMay } from '@/features/auth/session'
import { PatientPicker, type Patient } from '@/features/patients/PatientPicker'
import { useAction, useOnce } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { addDays, today } from '@/lib/time'

import { JoinWaitlist } from '../JoinWaitlist'
import { useCatalog, type Catalog } from '../model'
import { SlotPicker } from '../SlotPicker'
import { find, noWish, VisitChoice } from '../VisitChoice'

export function BookPage() {
  const catalog = useCatalog()
  return (
    <Page title={text.booking.title}>
      <Loaded query={catalog}>
        {(hospital) => <Booking catalog={hospital} />}
      </Loaded>
    </Page>
  )
}

/** Patients book for themselves. Reception first picks who it is for. */
function Booking({ catalog }: { catalog: Catalog }) {
  const forOthers = useMay()('PATIENT_VIEW')
  const navigate = useNavigate()
  const once = useOnce()
  const [patient, setPatient] = useState<Patient | null>(null)
  const [wish, setWish] = useState(noWish)
  const [date, setDate] = useState('')
  const [startsAt, setStartsAt] = useState<string | null>(null)
  const chosen = find(catalog, wish)
  const zone = chosen?.branch.timezone
  const earliest = today(zone)
  const day = date || addDays(earliest, 1)
  const ready = !forOthers || patient !== null

  const book = useAction(
    () =>
      once('/appointments', {
        patientId: patient?.id,
        doctorId: wish.doctorId,
        consultationTypeId: wish.typeId,
        startsAt,
      }),
    { refresh: ['appointments', 'slots', 'patients', 'my-appointments'], done: text.booking.booked },
  )

  return (
    <div className="max-w-3xl space-y-5">
      {forOthers && (
        <Card className="space-y-4">
          <h2 className="text-lg font-bold">{text.appointments.patient}</h2>
          <PatientPicker value={patient} onChange={setPatient} />
        </Card>
      )}
      <Card className="space-y-4">
        <h2 className="text-lg font-bold">{text.booking.doctorAndType}</h2>
        <VisitChoice
          catalog={catalog}
          wish={wish}
          onChange={(next) => {
            setWish(next)
            setStartsAt(null)
          }}
        />
      </Card>
      <Card className="space-y-5">
        <h2 className="text-lg font-bold">{text.booking.time}</h2>
        {chosen?.type && chosen.doctor ? (
          <>
            <SlotPicker
              doctorId={wish.doctorId}
              typeId={wish.typeId}
              timeZone={chosen.branch.timezone}
              date={day}
              earliest={earliest}
              onDate={(next) => {
                setDate(next)
                setStartsAt(null)
              }}
              value={startsAt}
              onChange={setStartsAt}
            />
            <div className="flex flex-wrap items-center gap-3">
              <Button
                variant={startsAt && ready ? 'signal' : 'outline'}
                disabled={!startsAt || !ready}
                busy={book.isPending}
                onClick={() =>
                  book.mutate(undefined, {
                    onSuccess: () => void navigate('/appointments'),
                    // The time may just have been taken; the list below shows what is left.
                    onError: () => setStartsAt(null),
                  })
                }
              >
                {text.booking.submit}
              </Button>
              {ready ? (
                <JoinWaitlist
                  patientId={patient?.id}
                  typeId={wish.typeId}
                  doctorId={wish.doctorId}
                  from={day}
                  earliest={earliest}
                />
              ) : (
                <p className="text-ink-soft">{text.booking.choosePatient}</p>
              )}
            </div>
          </>
        ) : (
          <p className="text-ink-soft">{text.booking.chooseFirst}</p>
        )}
      </Card>
    </div>
  )
}
