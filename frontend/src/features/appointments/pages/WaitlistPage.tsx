import { useState } from 'react'

import { ConfirmButton } from '@/components/ConfirmButton'
import { Empty, Loaded, Page } from '@/components/Page'
import { Table } from '@/components/Table'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Dialog } from '@/components/ui/dialog'
import { BranchPicker } from '@/features/auth/BranchPicker'
import { useBranch } from '@/features/auth/session'
import { PatientPicker, type Patient } from '@/features/patients/PatientPicker'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { dayOf, plainDay, today } from '@/lib/time'

import { JoinWaitlist } from '../JoinWaitlist'
import { useCatalog } from '../model'
import { find, noWish, VisitChoice } from '../VisitChoice'

export function WaitlistPage() {
  const branches = useBranch()
  const { branch } = branches
  const [adding, setAdding] = useState(false)
  const query = useGet<Schemas['WaitlistEntry'][]>(`/waitlist?branchId=${branch?.id}`, {
    enabled: branch !== undefined,
    every: 60_000,
  })
  return (
    <Page
      title={text.waitlist.title}
      body={text.waitlist.body}
      actions={
        <div className="flex flex-wrap gap-3">
          <BranchPicker {...branches} />
          <Button onClick={() => setAdding(true)}>{text.waitlist.add}</Button>
        </div>
      }
    >
      <Loaded query={query} empty={<Empty title={text.waitlist.none} />}>
        {(entries) => (
          <Table
            label={text.waitlist.title}
            rows={entries}
            rowKey={(entry) => entry.id}
            columns={[
              { head: text.appointments.patient, cell: (entry) => <strong>{entry.patientName}</strong> },
              { head: text.common.visitType, cell: (entry) => `${entry.departmentName}, ${entry.visitType}` },
              { head: text.common.doctor, cell: (entry) => entry.doctorName ?? text.booking.anyDoctor },
              {
                head: text.waitlist.days,
                cell: (entry) => text.waitlist.dates(plainDay(entry.dateFrom), plainDay(entry.dateTo)),
              },
              { head: text.waitlist.since, cell: (entry) => dayOf(entry.createdAt, branch?.timezone) },
              {
                head: text.appointments.status,
                cell: (entry) => (
                  <Badge tone={entry.offered ? 'signal' : 'plain'}>
                    {entry.offered ? text.waitlist.offered : text.waitlist.waiting}
                  </Badge>
                ),
              },
              { head: '', end: true, cell: (entry) => <LeaveWaitlist id={entry.id} name={entry.patientName} /> },
            ]}
          />
        )}
      </Loaded>
      <Dialog open={adding} onOpenChange={setAdding} title={text.waitlist.add} wide>
        <AddToWaitlist />
      </Dialog>
    </Page>
  )
}

export function LeaveWaitlist({ id, name }: { id: string; name?: string }) {
  return (
    <ConfirmButton
      label={name ? text.common.remove : text.waitlist.leave}
      name={name && `${text.common.remove}: ${name}`}
      title={name ? `${text.common.remove}: ${name}` : text.waitlist.leaveTitle}
      run={() => api.delete(`/waitlist/${id}`)}
      refresh={['waitlist', 'my-waitlist']}
      done={text.waitlist.removed}
    />
  )
}

function AddToWaitlist() {
  const catalog = useCatalog()
  const [patient, setPatient] = useState<Patient | null>(null)
  const [wish, setWish] = useState(noWish)
  return (
    <div className="space-y-5">
      <PatientPicker value={patient} onChange={setPatient} />
      {patient && (
        <Loaded query={catalog}>
          {(hospital) => {
            const chosen = find(hospital, wish)
            const day = today(chosen?.branch.timezone)
            return (
              <>
                <VisitChoice catalog={hospital} wish={wish} onChange={setWish} anyDoctor={text.booking.anyDoctor} />
                {wish.typeId && (
                  <JoinWaitlist
                    patientId={patient.id}
                    typeId={wish.typeId}
                    doctorId={wish.doctorId}
                    from={day}
                    earliest={day}
                  />
                )}
              </>
            )
          }}
        </Loaded>
      )}
    </div>
  )
}
