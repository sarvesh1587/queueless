import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useFormContext, useWatch } from 'react-hook-form'
import { toast } from 'sonner'
import * as z from 'zod'

import { Form, SelectField } from '@/components/form'
import { Button } from '@/components/ui/button'
import { Dialog } from '@/components/ui/dialog'
import { useMay } from '@/features/auth/session'
import { PatientPicker, type Patient } from '@/features/patients/PatientPicker'
import { useGet, useOnce, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

import { urgencyOptions } from './TokenMenu'
import type { Snapshot } from './useLiveQueues'

const schema = z.object({ queueId: fields.choice, consultationTypeId: fields.optionalChoice, urgency: fields.choice })

export function WalkInButton({ queues }: { queues: Snapshot[] }) {
  const [open, setOpen] = useState(false)
  return (
    <>
      <Button onClick={() => setOpen(true)}>
        <Plus aria-hidden />
        {text.live.newWalkIn}
      </Button>
      <Dialog open={open} onOpenChange={setOpen} title={text.live.walkInTitle}>
        <WalkIn queues={queues.filter((queue) => queue.status !== 'CLOSED')} onDone={() => setOpen(false)} />
      </Dialog>
    </>
  )
}

function WalkIn({ queues, onDone }: { queues: Snapshot[]; onDone: () => void }) {
  const [patient, setPatient] = useState<Patient | null>(null)
  const once = useOnce()
  return (
    <div className="space-y-5">
      <PatientPicker value={patient} onChange={setPatient} />
      {patient && (
        <Form
          schema={schema}
          defaults={{ queueId: queues.length === 1 ? (queues[0]?.queueId ?? '') : '', consultationTypeId: '', urgency: 'ROUTINE' }}
          submitLabel={text.live.issue}
          onSave={async ({ queueId, ...values }) => {
            const token = await once<Schemas['TokenResponse']>(`/queues/${queueId}/tokens`, {
              patientId: patient.id,
              ...values,
            })
            toast.success(text.live.issued(token.code, patient.fullName))
          }}
          refresh={['queues']}
          onDone={onDone}
        >
          <WalkInFields queues={queues} />
        </Form>
      )}
    </div>
  )
}

function WalkInFields({ queues }: { queues: Snapshot[] }) {
  const may = useMay()
  const { control } = useFormContext()
  const queueId = useWatch({ control, name: 'queueId' }) as string
  const departmentId = queues.find((queue) => queue.queueId === queueId)?.departmentId
  const types = useGet<Schemas['ConsultationTypeResponse'][]>('/consultation-types')
  const fitting = types.data?.filter((type) => type.active && type.departmentId === departmentId) ?? []
  return (
    <>
      <SelectField
        name="queueId"
        label={text.live.queue}
        placeholder={text.validation.choose}
        options={queues.map((queue) => ({
          value: queue.queueId,
          label: `${queue.doctorName ?? queue.name}, ${text.patientHome.waiting(queue.waiting)}`,
        }))}
      />
      {fitting.length > 0 && (
        <SelectField
          name="consultationTypeId"
          label={text.common.visitType}
          placeholder={text.common.optional}
          options={fitting.map((type) => ({ value: type.id, label: type.name }))}
        />
      )}
      {may('URGENCY_SET') && (
        <SelectField name="urgency" label={text.live.urgency} hint={text.live.urgencyHint} options={urgencyOptions} />
      )}
    </>
  )
}
