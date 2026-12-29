import { useState } from 'react'

import { ConfirmButton } from '@/components/ConfirmButton'
import { Empty, Loaded, Page } from '@/components/Page'
import { Pager } from '@/components/Pager'
import { Table } from '@/components/Table'
import { Badge } from '@/components/ui/badge'
import { Select } from '@/components/ui/select'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { dayOf } from '@/lib/time'

type Hospital = Schemas['OrganizationResponse']

const { platform } = text
const tones = { PENDING: 'signal', ACTIVE: 'plain', SUSPENDED: 'danger' } as const

export function HospitalsAdminPage() {
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const query = useGet<Schemas['PageResponseOrganizationResponse']>(
    `/platform/organizations?page=${page}${status && `&status=${status}`}`,
  )
  return (
    <Page
      title={platform.hospitalsTitle}
      actions={
        <div className="w-full sm:w-60">
          <Select
            aria-label={platform.status}
            placeholder={text.common.all}
            options={Object.entries(platform.statuses).map(([value, label]) => ({ value, label }))}
            value={status}
            onChange={(event) => {
              setStatus(event.target.value)
              setPage(0)
            }}
          />
        </div>
      }
    >
      <Loaded query={query}>
        {({ items, size, total }) =>
          items.length === 0 ? (
            <Empty title={platform.noHospitals} />
          ) : (
            <>
              <Table
                label={platform.hospitalsTitle}
                rows={items}
                rowKey={(hospital) => hospital.id}
                columns={[
                  { head: platform.hospital, cell: (hospital) => <strong>{hospital.name}</strong> },
                  {
                    head: platform.contact,
                    cell: (hospital) => (
                      <>
                        <span className="block">{hospital.contactName}</span>
                        <span className="text-sm text-ink-soft">
                          {[hospital.contactEmail, hospital.contactPhone].filter(Boolean).join(', ')}
                        </span>
                      </>
                    ),
                  },
                  { head: platform.applied, cell: (hospital) => dayOf(hospital.createdAt) },
                  {
                    head: platform.status,
                    cell: (hospital) => (
                      <Badge tone={tones[hospital.status]}>{platform.statuses[hospital.status]}</Badge>
                    ),
                  },
                  { head: '', end: true, cell: (hospital) => <StatusButton hospital={hospital} /> },
                ]}
              />
              <Pager page={page} size={size} total={total} onPage={setPage} />
            </>
          )
        }
      </Loaded>
    </Page>
  )
}

function StatusButton({ hospital }: { hospital: Hospital }) {
  const [label, title, body, next] = {
    PENDING: [platform.approve, platform.approveTitle(hospital.name), platform.approveBody, 'ACTIVE'],
    ACTIVE: [platform.suspend, platform.suspendTitle(hospital.name), platform.suspendBody, 'SUSPENDED'],
    SUSPENDED: [platform.activate, platform.activateTitle(hospital.name), undefined, 'ACTIVE'],
  }[hospital.status] as [string, string, string | undefined, string]
  return (
    <ConfirmButton
      label={label}
      name={`${label}: ${hospital.name}`}
      title={title}
      body={body}
      run={() =>
        api.patch(`/platform/organizations/${hospital.id}/status`, { status: next, version: hospital.version })
      }
      refresh={['platform']}
      done={platform.changed}
    />
  )
}
