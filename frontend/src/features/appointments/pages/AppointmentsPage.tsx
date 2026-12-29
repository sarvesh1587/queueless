import { Plus } from 'lucide-react'
import { useId, useState } from 'react'
import { Link } from 'react-router'

import { Empty, Loaded, Page } from '@/components/Page'
import { Table } from '@/components/Table'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select } from '@/components/ui/select'
import { BranchPicker } from '@/features/auth/BranchPicker'
import { useBranch, useMay } from '@/features/auth/session'
import { useGet } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { clock, today } from '@/lib/time'

import { AppointmentActions } from '../AppointmentActions'
import type { Appointment } from '../model'
import { StatusBadge } from '../StatusBadge'

/** One day of a branch, for its staff. A doctor sees their own patients only. */
export function AppointmentsPage() {
  const id = useId()
  const may = useMay()
  const branches = useBranch()
  const { branch } = branches
  const [chosenDate, setDate] = useState('')
  const [doctorId, setDoctorId] = useState('')
  const date = chosenDate || today(branch?.timezone)
  const query = useGet<Appointment[]>(`/appointments?branchId=${branch?.id}&date=${date}`, {
    enabled: branch !== undefined,
    every: 60_000,
  })
  const doctors = [...new Map(query.data?.map((item) => [item.doctorId, item.doctorName]))]

  return (
    <Page
      title={text.appointments.title}
      actions={
        <div className="flex flex-wrap items-end gap-3">
          <BranchPicker {...branches} />
          <div>
            <label htmlFor={id} className="sr-only">
              {text.common.date}
            </label>
            <Input id={id} type="date" value={date} onChange={(event) => setDate(event.target.value)} />
          </div>
          {doctors.length > 1 && (
            <div className="w-52">
              <Select
                aria-label={text.common.doctor}
                placeholder={text.appointments.allDoctors}
                options={doctors.map(([value, label]) => ({ value, label }))}
                value={doctorId}
                onChange={(event) => setDoctorId(event.target.value)}
              />
            </div>
          )}
          {may('APPOINTMENT_MANAGE') && (
            <Button asChild>
              <Link to="/book">
                <Plus aria-hidden />
                {text.appointments.book}
              </Link>
            </Button>
          )}
        </div>
      }
    >
      <Loaded query={query} empty={<Empty title={text.appointments.none} />}>
        {(all) => (
          <Table
            label={text.appointments.title}
            rows={all.filter((item) => !doctorId || !doctors.some(([key]) => key === doctorId) || item.doctorId === doctorId)}
            rowKey={(item) => item.id}
            columns={[
              {
                head: text.appointments.time,
                cell: (item) => <strong className="whitespace-nowrap">{clock(item.startsAt, item.timezone)}</strong>,
              },
              {
                head: text.appointments.patient,
                cell: (item) => (
                  <>
                    <span className="block font-semibold">{item.patientName}</span>
                    <span className="text-sm text-ink-soft">
                      {[item.patientNumber, item.patientPhone].filter(Boolean).join(', ')}
                    </span>
                  </>
                ),
              },
              {
                head: text.common.doctor,
                cell: (item) => (
                  <>
                    <span className="block">{item.doctorName}</span>
                    <span className="text-sm text-ink-soft">{item.visitType}</span>
                  </>
                ),
              },
              {
                head: text.appointments.status,
                cell: (item) => (
                  <span className="flex flex-wrap gap-1.5">
                    <StatusBadge status={item.status} />
                    {item.doctorAway && <Badge tone="danger">{text.appointments.away}</Badge>}
                  </span>
                ),
              },
              { head: '', cell: (item) => <AppointmentActions appointment={item} /> },
            ]}
          />
        )}
      </Loaded>
    </Page>
  )
}
