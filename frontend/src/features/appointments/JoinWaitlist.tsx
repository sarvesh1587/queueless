import * as z from 'zod'

import { FormDialog, TextField } from '@/components/form'
import { Button } from '@/components/ui/button'
import { api } from '@/lib/api/client'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'
import { addDays } from '@/lib/time'

interface JoinWaitlistProps {
  patientId?: string
  typeId: string
  doctorId?: string
  from: string
  earliest: string
}

const schema = z
  .object({ dateFrom: fields.date, dateTo: fields.date })
  .refine((values) => values.dateTo >= values.dateFrom, { path: ['dateTo'], message: text.waitlist.range })

export function JoinWaitlist({ patientId, typeId, doctorId, from, earliest }: JoinWaitlistProps) {
  return (
    <FormDialog
      title={text.booking.joinWaitlist}
      body={text.waitlist.body}
      schema={schema}
      defaults={{ dateFrom: from, dateTo: addDays(from, 6) }}
      submitLabel={text.booking.joinWaitlist}
      onSave={(values) =>
        api.post('/waitlist', { patientId, consultationTypeId: typeId, doctorId: doctorId || undefined, ...values })
      }
      refresh={['waitlist', 'my-waitlist']}
      done={text.waitlist.added}
      trigger={(open) => (
        <Button variant="outline" onClick={open}>
          {text.booking.joinWaitlist}
        </Button>
      )}
    >
      <div className="grid gap-4 sm:grid-cols-2">
        <TextField name="dateFrom" label={text.common.from} type="date" min={earliest} />
        <TextField name="dateTo" label={text.common.to} type="date" min={earliest} />
      </div>
    </FormDialog>
  )
}
