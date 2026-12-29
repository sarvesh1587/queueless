import * as z from 'zod'

import { ConfirmButton } from '@/components/ConfirmButton'
import { Form, TextField } from '@/components/form'
import { Loaded } from '@/components/Page'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'
import { dayAndClock, instantOf, today } from '@/lib/time'

const schema = z
  .object({
    startDate: fields.date,
    startTime: fields.time,
    endDate: fields.date,
    endTime: fields.time,
    reason: fields.optional(200),
  })
  .refine((v) => `${v.endDate}T${v.endTime}` > `${v.startDate}T${v.startTime}`, {
    path: ['endTime'],
    message: text.timeOff.order,
  })

/** A doctor's planned absences, in the time zone of the branch. */
export function TimeOff({ doctorId, timeZone }: { doctorId: string; timeZone: string }) {
  const path = `/doctors/${doctorId}/time-off`
  const query = useGet<Schemas['TimeOffResponse'][]>(path)
  const day = today(timeZone)
  const refresh = ['doctors', 'appointments', 'slots']
  return (
    <div className="space-y-6">
      <Loaded query={query} empty={<p className="text-ink-soft">{text.timeOff.none}</p>}>
        {(periods) => (
          <ul className="divide-y divide-line">
            {periods.map((period) => (
              <li key={period.id} className="flex items-center justify-between gap-4 py-3">
                <div>
                  <p className="font-semibold">
                    {dayAndClock(period.startsAt, timeZone)} {text.common.to.toLowerCase()}{' '}
                    {dayAndClock(period.endsAt, timeZone)}
                  </p>
                  {period.reason && <p className="text-sm text-ink-soft">{period.reason}</p>}
                </div>
                <ConfirmButton
                  label={text.common.remove}
                  name={`${text.common.remove}: ${dayAndClock(period.startsAt, timeZone)}`}
                  title={text.timeOff.removeTitle}
                  run={() => api.delete(`${path}/${period.id}`)}
                  refresh={refresh}
                  done={text.timeOff.removed}
                />
              </li>
            ))}
          </ul>
        )}
      </Loaded>
      <Form
        // A new form after each saved period.
        key={query.data?.length}
        schema={schema}
        defaults={{ startDate: day, startTime: '09:00', endDate: day, endTime: '18:00', reason: '' }}
        submitLabel={text.timeOff.add}
        onSave={(v) =>
          api.post(path, {
            startsAt: instantOf(v.startDate, v.startTime, timeZone),
            endsAt: instantOf(v.endDate, v.endTime, timeZone),
            reason: v.reason,
          })
        }
        refresh={refresh}
        done={text.timeOff.added}
      >
        <div className="grid grid-cols-2 gap-4">
          <TextField name="startDate" label={text.timeOff.startDate} type="date" min={day} />
          <TextField name="startTime" label={text.timeOff.startTime} type="time" />
          <TextField name="endDate" label={text.timeOff.endDate} type="date" min={day} />
          <TextField name="endTime" label={text.timeOff.endTime} type="time" />
        </div>
        <TextField name="reason" label={text.common.reason} />
      </Form>
    </div>
  )
}
