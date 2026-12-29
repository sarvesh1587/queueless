import { CalendarDays, KeyRound, Pencil, Plus } from 'lucide-react'
import { useState } from 'react'

import { Empty, Loaded, Page } from '@/components/Page'
import { Pager } from '@/components/Pager'
import { Table } from '@/components/Table'
import { Button } from '@/components/ui/button'
import { Dialog } from '@/components/ui/dialog'
import { useMay } from '@/features/auth/session'
import type { Appointment } from '@/features/appointments/model'
import { api } from '@/lib/api/client'
import { useAction, useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { dayAndClock } from '@/lib/time'

import { PatientForm } from '../PatientForm'
import { PatientSearchBox, usePatientSearch, type Patient } from '../PatientPicker'

type Open = { what: 'register' } | { what: 'edit' | 'visits'; patient: Patient }

export function PatientsPage() {
  const may = useMay()
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [open, setOpen] = useState<Open | null>(null)
  const { ready, result } = usePatientSearch(search, page)
  const close = () => setOpen(null)

  return (
    <Page
      title={text.patients.title}
      actions={
        may('PATIENT_EDIT') && (
          <Button onClick={() => setOpen({ what: 'register' })}>
            <Plus aria-hidden />
            {text.patients.register}
          </Button>
        )
      }
    >
      <div className="max-w-xl">
        <PatientSearchBox
          value={search}
          onChange={(value) => {
            setSearch(value)
            setPage(0)
          }}
        />
      </div>
      {ready ? (
        <Loaded query={result}>
          {({ items, size, total }) =>
            items.length === 0 ? (
              <Empty title={text.patients.noneTitle} body={text.patients.noneBody} />
            ) : (
              <>
                <Table
                  label={text.patients.title}
                  rows={items}
                  rowKey={(patient) => patient.id}
                  columns={[
                    { head: text.patients.number, cell: (patient) => patient.patientNumber },
                    { head: text.common.name, cell: (patient) => <strong>{patient.fullName}</strong> },
                    { head: text.patients.phone, cell: (patient) => patient.phone ?? '' },
                    { head: text.patients.birthYear, cell: (patient) => patient.birthYear ?? '' },
                    {
                      head: text.patients.app,
                      cell: (patient) =>
                        patient.hasLogin ? text.patients.linked : may('PATIENT_EDIT') && <LinkCode patient={patient} />,
                    },
                    {
                      head: '',
                      end: true,
                      cell: (patient) => (
                        <div className="flex justify-end gap-2">
                          <Button
                            variant="outline"
                            size="small"
                            aria-label={`${text.patients.visits}: ${patient.fullName}`}
                            onClick={() => setOpen({ what: 'visits', patient })}
                          >
                            <CalendarDays aria-hidden />
                            {text.patients.visits}
                          </Button>
                          {may('PATIENT_EDIT') && (
                            <Button
                              variant="outline"
                              size="small"
                              aria-label={`${text.common.edit}: ${patient.fullName}`}
                              onClick={() => setOpen({ what: 'edit', patient })}
                            >
                              <Pencil aria-hidden />
                              {text.common.edit}
                            </Button>
                          )}
                        </div>
                      ),
                    },
                  ]}
                />
                <Pager page={page} size={size} total={total} onPage={setPage} />
              </>
            )
          }
        </Loaded>
      ) : (
        <Empty title={text.patients.startTitle} body={text.patients.startBody} />
      )}
      <Dialog open={open?.what === 'register'} onOpenChange={close} title={text.patients.register}>
        <PatientForm
          onSaved={(patient) => {
            close()
            setSearch(patient.patientNumber)
          }}
        />
      </Dialog>
      {open?.what === 'edit' && (
        <Dialog open onOpenChange={close} title={text.patients.editTitle}>
          <PatientForm patient={open.patient} onSaved={close} />
        </Dialog>
      )}
      {open?.what === 'visits' && (
        <Dialog open onOpenChange={close} title={text.patients.visitsOf(open.patient.fullName)}>
          <Visits patient={open.patient} />
        </Dialog>
      )}
    </Page>
  )
}

function LinkCode({ patient }: { patient: Patient }) {
  const make = useAction(() => api.post<Schemas['LinkCodeResponse']>(`/patients/${patient.id}/link-code`))
  return (
    <>
      <Button
        variant="outline"
        size="small"
        busy={make.isPending}
        aria-label={text.patients.linkTitle(patient.fullName)}
        onClick={() => make.mutate()}
      >
        <KeyRound aria-hidden />
        {text.patients.linkCode}
      </Button>
      <Dialog
        open={make.data !== undefined}
        onOpenChange={() => make.reset()}
        title={text.patients.linkTitle(patient.fullName)}
        body={text.patients.linkBody}
      >
        <p className="font-wide rounded-lg bg-accent py-6 text-center text-4xl font-extrabold tracking-widest text-signal">
          {make.data?.code}
        </p>
      </Dialog>
    </>
  )
}

function Visits({ patient }: { patient: Patient }) {
  const visits = useGet<Appointment[]>(`/patients/${patient.id}/appointments`)
  return (
    <Loaded query={visits} empty={<p>{text.patients.noVisits}</p>}>
      {(items) => (
        <ul className="divide-y divide-line">
          {items.map((visit) => (
            <li key={visit.id} className="flex items-center justify-between gap-4 py-3">
              <div className="min-w-0">
                <p className="font-semibold">{dayAndClock(visit.startsAt, visit.timezone)}</p>
                <p className="truncate text-sm text-ink-soft">
                  {visit.doctorName}, {visit.visitType}
                </p>
              </div>
              <span className="text-sm font-semibold">{text.appointments.statuses[visit.status]}</span>
            </li>
          ))}
        </ul>
      )}
    </Loaded>
  )
}
