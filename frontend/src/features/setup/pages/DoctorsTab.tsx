import { useState } from 'react'
import * as z from 'zod'

import { CheckField, FormDialog, SelectField, TextField } from '@/components/form'
import { Empty, Loaded } from '@/components/Page'
import { Table } from '@/components/Table'
import { Dialog } from '@/components/ui/dialog'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { api } from '@/lib/api/client'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

import { AddButton, InUse, RowButton } from '../parts'
import { ScheduleEditor } from '../ScheduleEditor'
import { TimeOff } from '../TimeOff'
import { useDepartmentOptions } from '../useDepartmentOptions'

type Doctor = Schemas['DoctorResponse']

const base = { displayName: fields.name(), departmentId: fields.choice, registrationNo: fields.optional(60) }
const addSchema = z.object({ email: fields.email, fullName: fields.name(), phone: fields.phone, ...base })
const editSchema = z.object({ ...base, active: fields.flag })
const refresh = ['doctors', 'directory', 'staff']

export function DoctorsTab() {
  const query = useGet<Doctor[]>('/doctors')
  const { options, zoneOf, nameOf } = useDepartmentOptions()
  const add = options.length > 0 && (
    <FormDialog
      title={text.setup.addDoctor}
      body={text.setup.doctorInvite}
      schema={addSchema}
      defaults={{ email: '', fullName: '', phone: '', displayName: '', departmentId: '', registrationNo: '' }}
      submitLabel={text.setup.addDoctor}
      onSave={(values) => api.post('/doctors', values)}
      refresh={refresh}
      done={text.setup.saved}
      trigger={(open) => <AddButton label={text.setup.addDoctor} onClick={open} />}
    >
      <TextField name="fullName" label={text.auth.fullName} />
      <TextField name="email" label={text.auth.email} type="email" />
      <TextField name="phone" label={text.auth.phone} hint={text.auth.phoneHint} type="tel" />
      <SelectField
        name="departmentId"
        label={text.common.department}
        placeholder={text.validation.choose}
        options={options}
      />
      <TextField name="displayName" label={text.setup.displayName} hint={text.setup.displayNameHint} />
      <TextField name="registrationNo" label={text.setup.registration} />
    </FormDialog>
  )
  return (
    <Loaded
      query={query}
      empty={<Empty title={text.setup.noDoctors} body={text.setup.noDoctorsBody} action={add} />}
    >
      {(doctors) => (
        <div className="space-y-4">
          {add}
          <Table
            label={text.setup.tabs.doctors}
            rows={doctors}
            rowKey={(doctor) => doctor.id}
            columns={[
              {
                head: text.common.name,
                cell: (doctor) => (
                  <>
                    <strong className="block">{doctor.displayName}</strong>
                    <span className="text-sm text-ink-soft">{doctor.registrationNo}</span>
                  </>
                ),
              },
              { head: text.common.department, cell: (doctor) => nameOf(doctor.departmentId) },
              { head: text.setup.status, cell: (doctor) => <InUse active={doctor.active} /> },
              {
                head: '',
                end: true,
                cell: (doctor) => (
                  <DoctorButtons
                    doctor={doctor}
                    options={options}
                    timeZone={zoneOf(doctor.departmentId)}
                  />
                ),
              },
            ]}
          />
        </div>
      )}
    </Loaded>
  )
}

interface DoctorButtonsProps {
  doctor: Doctor
  options: { value: string; label: string }[]
  timeZone: string
}

function DoctorButtons({ doctor, options, timeZone }: DoctorButtonsProps) {
  const [open, setOpen] = useState<'schedule' | 'timeOff' | null>(null)
  const close = () => setOpen(null)
  const name = doctor.displayName
  return (
    <div className="flex justify-end gap-2">
      <RowButton label={text.setup.schedule} row={name} onClick={() => setOpen('schedule')} />
      <RowButton label={text.setup.timeOff} row={name} onClick={() => setOpen('timeOff')} />
      <FormDialog
        title={text.setup.editDoctor}
        schema={editSchema}
        defaults={{
          displayName: name,
          departmentId: doctor.departmentId,
          registrationNo: doctor.registrationNo ?? '',
          active: doctor.active,
        }}
        onSave={(values) => api.patch(`/doctors/${doctor.id}`, { ...values, version: doctor.version })}
        refresh={refresh}
        done={text.setup.saved}
        trigger={(show) => <RowButton label={text.common.edit} row={name} onClick={show} />}
      >
        <TextField name="displayName" label={text.setup.displayName} />
        <SelectField name="departmentId" label={text.common.department} options={options} />
        <TextField name="registrationNo" label={text.setup.registration} />
        <CheckField name="active" label={text.common.active} hint={text.common.activeHint} />
      </FormDialog>
      <Dialog
        open={open === 'schedule'}
        onOpenChange={close}
        title={text.setup.scheduleOf(name)}
        body={text.setup.scheduleBody}
        wide
      >
        <ScheduleEditor doctorId={doctor.id} onDone={close} />
      </Dialog>
      <Dialog open={open === 'timeOff'} onOpenChange={close} title={`${text.timeOff.title}: ${name}`} body={text.timeOff.body}>
        <TimeOff doctorId={doctor.id} timeZone={timeZone} />
      </Dialog>
    </div>
  )
}
