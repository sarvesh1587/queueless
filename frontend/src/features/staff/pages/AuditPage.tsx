import { useDeferredValue, useId, useState } from 'react'

import { Empty, Loaded, Page } from '@/components/Page'
import { Pager } from '@/components/Pager'
import { Table } from '@/components/Table'
import { Input } from '@/components/ui/input'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { addDays, dayAndClock, instantOf } from '@/lib/time'

/** "STAFF_ADDED_DOCTOR" is what is stored; "Staff added doctor" is what is read. */
const readable = (action: string) => {
  const words = action.toLowerCase().replaceAll('_', ' ')
  return words.charAt(0).toUpperCase() + words.slice(1)
}

export function AuditPage() {
  const id = useId()
  const [filter, setFilter] = useState({ from: '', to: '', action: '', page: 0 })
  const action = useDeferredValue(filter.action.trim())
  const zone = Intl.DateTimeFormat().resolvedOptions().timeZone
  const params = new URLSearchParams({ page: String(filter.page) })
  if (action) params.set('action', action.toUpperCase().replaceAll(' ', '_'))
  if (filter.from) params.set('from', instantOf(filter.from, '00:00', zone))
  if (filter.to) params.set('to', instantOf(addDays(filter.to, 1), '00:00', zone))
  const query = useGet<Schemas['PageResponseAuditEntry']>(`/audit-logs?${params}`)

  return (
    <Page title={text.audit.title} body={text.audit.body}>
      <div className="flex flex-wrap gap-4">
        {(['from', 'to'] as const).map((field) => (
          <div key={field} className="space-y-1.5">
            <label htmlFor={`${id}-${field}`} className="block text-sm font-semibold">
              {text.common[field]}
            </label>
            <Input
              id={`${id}-${field}`}
              type="date"
              value={filter[field]}
              onChange={(event) => setFilter({ ...filter, [field]: event.target.value, page: 0 })}
            />
          </div>
        ))}
        <div className="space-y-1.5">
          <label htmlFor={`${id}-action`} className="block text-sm font-semibold">
            {text.audit.find}
          </label>
          <Input
            id={`${id}-action`}
            type="search"
            value={filter.action}
            onChange={(event) => setFilter({ ...filter, action: event.target.value, page: 0 })}
          />
        </div>
      </div>
      <Loaded query={query}>
        {({ items, size, total }) =>
          items.length === 0 ? (
            <Empty title={text.audit.none} />
          ) : (
            <>
              <Table
                label={text.audit.title}
                rows={items}
                rowKey={(entry) => entry.id}
                columns={[
                  {
                    head: text.audit.when,
                    cell: (entry) => <span className="whitespace-nowrap">{dayAndClock(entry.occurredAt)}</span>,
                  },
                  { head: text.audit.who, cell: (entry) => entry.actorName ?? text.audit.system },
                  { head: text.audit.what, cell: (entry) => <strong>{readable(entry.action)}</strong> },
                ]}
              />
              <Pager page={filter.page} size={size} total={total} onPage={(page) => setFilter({ ...filter, page })} />
            </>
          )
        }
      </Loaded>
    </Page>
  )
}
