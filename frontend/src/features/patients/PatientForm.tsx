import { toast } from 'sonner'
import * as z from 'zod'

import { Form, SelectField, TextField } from '@/components/form'
import { api } from '@/lib/api/client'
import type { Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

type Patient = Schemas['PatientResponse']

const schema = z.object({
  fullName: fields.name(),
  phone: fields.phone,
  birthYear: z
    .string()
    .trim()
    .regex(/^$|^(19|20)\d\d$/, text.patients.birthYearHint)
    .transform((value) => (value ? Number(value) : undefined)),
  sex: fields.optionalChoice,
})

/** Registers a patient, or changes the one given. */
export function PatientForm({ patient, onSaved }: { patient?: Patient; onSaved: (patient: Patient) => void }) {
  return (
    <Form
      schema={schema}
      defaults={{
        fullName: patient?.fullName ?? '',
        phone: patient?.phone ?? '',
        birthYear: patient?.birthYear?.toString() ?? '',
        sex: patient?.sex ?? '',
      }}
      submitLabel={patient ? text.common.save : text.patients.register}
      onSave={async (values) => {
        const saved = patient
          ? await api.patch<Patient>(`/patients/${patient.id}`, { ...values, version: patient.version })
          : await api.post<Patient>('/patients', values)
        toast.success(patient ? text.patients.saved : text.patients.registered(saved.patientNumber))
        onSaved(saved)
      }}
      refresh={['patients']}
    >
      <TextField name="fullName" label={text.patients.fullName} autoComplete="off" />
      <TextField name="phone" label={text.auth.phone} hint={text.auth.phoneHint} type="tel" autoComplete="off" />
      <div className="grid grid-cols-2 gap-4">
        <TextField name="birthYear" label={text.patients.birthYear} inputMode="numeric" />
        <SelectField
          name="sex"
          label={text.patients.sex}
          placeholder={text.common.optional}
          options={Object.entries(text.patients.sexes).map(([value, label]) => ({ value, label }))}
        />
      </div>
    </Form>
  )
}
