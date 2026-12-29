import * as z from 'zod'

import { Form, SelectField, TextField } from '@/components/form'
import { Dialog } from '@/components/ui/dialog'
import { useMay } from '@/features/auth/session'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

import type { Snapshot } from './useLiveQueues'

/** True when someone who is not a doctor calls from a queue that several doctors share. */
export function useNeedsDoctor(queue: Snapshot) {
  const may = useMay()
  return !queue.doctorId && !may('CONSULT')
}

interface DoctorChoiceProps {
  queue: Snapshot
  title: string
  withReason?: boolean
  onChoose: (body: { doctorId?: string; reason?: string }) => Promise<unknown>
  onClose: () => void
}

export function DoctorChoice({ queue, title, withReason, onChoose, onClose }: DoctorChoiceProps) {
  const needed = useNeedsDoctor(queue)
  const doctors = useGet<Schemas['DoctorTodayResponse'][]>('/doctors/today', { enabled: needed })
  const here = doctors.data?.filter((doctor) => doctor.departmentId === queue.departmentId) ?? []
  const schema = z.object({
    doctorId: needed ? fields.choice : fields.optionalChoice,
    reason: fields.optional(200),
  })
  return (
    <Dialog open onOpenChange={onClose} title={title} body={needed ? text.live.chooseDoctorBody : undefined}>
      <Form
        schema={schema}
        defaults={{ doctorId: '', reason: '' }}
        submitLabel={text.live.callFor}
        onSave={onChoose}
        refresh={['queues', 'doctors']}
        onDone={onClose}
      >
        {needed && (
          <SelectField
            name="doctorId"
            label={text.common.doctor}
            placeholder={text.validation.choose}
            options={here.map((doctor) => ({ value: doctor.doctorId, label: doctor.displayName }))}
          />
        )}
        {withReason && <TextField name="reason" label={text.common.reason} />}
      </Form>
    </Dialog>
  )
}
