import { useState } from 'react'
import { useFormContext, useWatch } from 'react-hook-form'
import * as z from 'zod'

import { CheckField, Form, FormDialog, SelectField, TextField } from '@/components/form'
import { Empty, Loaded } from '@/components/Page'
import { Table } from '@/components/Table'
import { Badge } from '@/components/ui/badge'
import { Dialog } from '@/components/ui/dialog'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

import { AddButton, InUse, RowButton } from '../parts'
import { useDepartmentOptions } from '../useDepartmentOptions'

type Queue = Schemas['QueueResponse']
type Doctor = Schemas['DoctorResponse']

const base = { name: fields.name(), allowsRemoteJoin: fields.flag }
const addSchema = z.object({
  ...base,
  code: fields.code(4),
  departmentId: fields.choice,
  doctorId: fields.optionalChoice,
})
const editSchema = z.object({ ...base, active: fields.flag })
const refresh = ['queues']

export function QueuesTab() {
  const query = useGet<Queue[]>('/queues')
  const doctors = useGet<Doctor[]>('/doctors')
  const { options, nameOf } = useDepartmentOptions()
  const add = options.length > 0 && (
    <FormDialog
      title={text.setup.addQueue}
      schema={addSchema}
      defaults={{ name: '', code: '', departmentId: '', doctorId: '', allowsRemoteJoin: false }}
      submitLabel={text.setup.addQueue}
      onSave={(values) => api.post('/queues', values)}
      refresh={refresh}
      done={text.setup.saved}
      trigger={(open) => <AddButton label={text.setup.addQueue} onClick={open} />}
    >
      <TextField name="name" label={text.common.name} />
      <TextField name="code" label={text.setup.code} hint={text.setup.queueCodeHint} />
      <SelectField
        name="departmentId"
        label={text.common.department}
        placeholder={text.validation.choose}
        options={options}
      />
      <DoctorField doctors={doctors.data ?? []} />
      <CheckField name="allowsRemoteJoin" label={text.setup.remote} hint={text.setup.remoteHint} />
    </FormDialog>
  )
  return (
    <Loaded query={query} empty={<Empty title={text.setup.noQueues} body={text.setup.noQueuesBody} action={add} />}>
      {(queues) => (
        <div className="space-y-4">
          {add}
          <Table
            label={text.setup.tabs.queues}
            rows={queues}
            rowKey={(queue) => queue.id}
            columns={[
              { head: text.setup.code, cell: (queue) => <strong className="text-lg">{queue.code}</strong> },
              { head: text.common.name, cell: (queue) => queue.name },
              { head: text.common.department, cell: (queue) => nameOf(queue.departmentId) },
              {
                head: text.setup.queueFor,
                cell: (queue) =>
                  queue.doctorId
                    ? doctors.data?.find((doctor) => doctor.id === queue.doctorId)?.displayName
                    : text.setup.shared,
              },
              {
                head: text.setup.status,
                cell: (queue) => (
                  <span className="flex flex-wrap gap-1.5">
                    <InUse active={queue.active} />
                    {queue.allowsRemoteJoin && <Badge>{text.lane.REMOTE}</Badge>}
                  </span>
                ),
              },
              { head: '', end: true, cell: (queue) => <QueueButtons queue={queue} /> },
            ]}
          />
        </div>
      )}
    </Loaded>
  )
}

function DoctorField({ doctors }: { doctors: Doctor[] }) {
  const { control } = useFormContext()
  const departmentId = useWatch({ control, name: 'departmentId' }) as string
  return (
    <SelectField
      name="doctorId"
      label={text.setup.queueFor}
      placeholder={text.setup.shared}
      options={doctors
        .filter((doctor) => doctor.active && doctor.departmentId === departmentId)
        .map((doctor) => ({ value: doctor.id, label: doctor.displayName }))}
    />
  )
}

function QueueButtons({ queue }: { queue: Queue }) {
  const [rules, setRules] = useState(false)
  return (
    <div className="flex justify-end gap-2">
      <RowButton label={text.setup.rules} row={queue.name} onClick={() => setRules(true)} />
      <FormDialog
        title={text.setup.editQueue}
        schema={editSchema}
        defaults={{ name: queue.name, allowsRemoteJoin: queue.allowsRemoteJoin, active: queue.active }}
        onSave={(values) => api.patch(`/queues/${queue.id}`, { ...values, version: queue.version })}
        refresh={refresh}
        done={text.setup.saved}
        trigger={(open) => <RowButton label={text.common.edit} row={queue.name} onClick={open} />}
      >
        <TextField name="name" label={text.common.name} />
        <CheckField name="allowsRemoteJoin" label={text.setup.remote} hint={text.setup.remoteHint} />
        <CheckField name="active" label={text.common.active} hint={text.common.activeHint} />
      </FormDialog>
      <Dialog
        open={rules}
        onOpenChange={setRules}
        title={text.setup.rulesOf(queue.name)}
        body={text.setup.rulesBody}
        wide
      >
        <Rules queue={queue} onDone={() => setRules(false)} />
      </Dialog>
    </div>
  )
}

const policySchema = z.object({
  appointmentBonus: fields.whole(0, 240),
  priorityBonus: fields.whole(0, 240),
  urgentBonus: fields.whole(0, 240),
  returningBonus: fields.whole(0, 240),
  maxBonus: fields.whole(0, 480),
  agingAfterMinutes: fields.whole(0, 480),
  agingFactor: z
    .string()
    .trim()
    .regex(/^\d+(\.\d{1,2})?$/, text.setup.factor)
    .transform(Number)
    .refine((value) => value >= 0.1 && value <= 10, text.setup.factor),
  streakLimit: fields.whole(1, 20),
  streakWaitMinutes: fields.whole(0, 240),
  graceMinutes: fields.whole(0, 120),
  urgentAlertMinutes: fields.whole(1, 240),
})
const policyFields = Object.keys(policySchema.shape) as (keyof typeof policySchema.shape)[]

function Rules({ queue, onDone }: { queue: Queue; onDone: () => void }) {
  const path = `/queues/${queue.id}/policy`
  const query = useGet<Schemas['PolicyBody']>(path)
  return (
    <Loaded query={query}>
      {(policy) => (
        <Form
          schema={policySchema}
          defaults={
            Object.fromEntries(policyFields.map((name) => [name, String(policy[name])])) as z.input<typeof policySchema>
          }
          submitLabel={text.common.save}
          onSave={(values) => api.put(path, { ...values, version: policy.version })}
          refresh={refresh}
          done={text.setup.saved}
          onDone={onDone}
        >
          <div className="grid items-end gap-4 sm:grid-cols-2">
            {policyFields.map((name) => (
              <TextField
                key={name}
                name={name}
                label={text.setup.policy[name]}
                inputMode={name === 'agingFactor' ? 'decimal' : 'numeric'}
              />
            ))}
          </div>
        </Form>
      )}
    </Loaded>
  )
}
