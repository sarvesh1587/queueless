import { Search } from 'lucide-react'
import { useDeferredValue, useEffect, useState } from 'react'

import { Loaded } from '@/components/Page'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { useMay } from '@/features/auth/session'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

import { PatientForm } from './PatientForm'

export type Patient = Schemas['PatientResponse']

/** Asks the server only after a short pause in typing, and from two characters on. */
export function usePatientSearch(search: string, page = 0, size = 20) {
  const [wanted, setWanted] = useState('')
  useEffect(() => {
    const timer = setTimeout(() => setWanted(search.trim()), 250)
    return () => clearTimeout(timer)
  }, [search])
  const query = useDeferredValue(wanted)
  const ready = query.length >= 2
  const result = useGet<Schemas['PageResponsePatientResponse']>(
    `/patients?query=${encodeURIComponent(query)}&page=${page}&size=${size}`,
    { enabled: ready },
  )
  return { ready, result }
}

export function PatientSearchBox({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  return (
    <div className="space-y-1.5">
      <div className="relative">
        <Search className="absolute top-1/2 left-3.5 size-4.5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <Input
          type="search"
          className="pl-10"
          aria-label={text.patients.find}
          placeholder={text.patients.find}
          value={value}
          onChange={(event) => onChange(event.target.value)}
        />
      </div>
      <p className="text-sm text-ink-soft">{text.patients.findHint}</p>
    </div>
  )
}

interface PatientPickerProps {
  value: Patient | null
  onChange: (patient: Patient | null) => void
}

/** Finds a registered patient, or registers a new one on the spot. */
export function PatientPicker({ value, onChange }: PatientPickerProps) {
  const may = useMay()
  const [search, setSearch] = useState('')
  const [registering, setRegistering] = useState(false)
  const { ready, result } = usePatientSearch(search, 0, 8)

  if (value) {
    return (
      <div className="flex items-center justify-between gap-4 rounded-lg bg-accent-tint px-4 py-3">
        <PatientName patient={value} />
        <Button variant="outline" size="small" onClick={() => onChange(null)}>
          {text.patients.chosen}
        </Button>
      </div>
    )
  }
  if (registering) {
    return (
      <div className="space-y-4">
        <PatientForm
          onSaved={(patient) => {
            setRegistering(false)
            onChange(patient)
          }}
        />
        <Button variant="outline" size="small" onClick={() => setRegistering(false)}>
          {text.common.cancel}
        </Button>
      </div>
    )
  }
  return (
    <div className="space-y-4">
      <PatientSearchBox value={search} onChange={setSearch} />
      {ready && (
        <Loaded query={result}>
          {({ items }) =>
            items.length === 0 ? (
              <p>{text.patients.noneTitle}</p>
            ) : (
              <ul className="divide-y divide-line rounded-lg border border-line">
                {items.map((patient) => (
                  <li key={patient.id}>
                    <button
                      type="button"
                      className="w-full cursor-pointer px-4 py-3 text-left hover:bg-accent-tint"
                      onClick={() => onChange(patient)}
                    >
                      <PatientName patient={patient} />
                    </button>
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      )}
      {may('PATIENT_EDIT') && (
        <Button variant="outline" onClick={() => setRegistering(true)}>
          {text.patients.register}
        </Button>
      )}
    </div>
  )
}

function PatientName({ patient }: { patient: Patient }) {
  return (
    <span className="block min-w-0">
      <span className="block truncate font-semibold">{patient.fullName}</span>
      <span className="block truncate text-sm text-ink-soft">
        {[patient.patientNumber, patient.phone, patient.birthYear].filter(Boolean).join(', ')}
      </span>
    </span>
  )
}
