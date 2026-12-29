import { useState } from 'react'
import * as z from 'zod'

import { ConfirmButton } from '@/components/ConfirmButton'
import { CheckField, Form, FormDialog, SelectField, TextField } from '@/components/form'
import { Empty, Loaded } from '@/components/Page'
import { Table } from '@/components/Table'
import { Dialog } from '@/components/ui/dialog'
import type { Branch } from '@/features/auth/session'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'
import { plainDay, today } from '@/lib/time'

import { AddButton, InUse, RowButton } from '../parts'

const base = { name: fields.name(2, 160), timezone: fields.choice, address: fields.optional(300) }
const addSchema = z.object({ ...base, code: fields.code(10) })
const editSchema = z.object({ ...base, active: fields.flag })
const refresh = ['branches', 'directory']

const zones = Intl.supportedValuesOf('timeZone')
const zoneOptions = (current: string) =>
  (zones.includes(current) ? zones : [current, ...zones]).map((zone) => ({ value: zone, label: zone }))

export function BranchesTab() {
  const query = useGet<Branch[]>('/branches')
  const zone = query.data?.[0]?.timezone ?? Intl.DateTimeFormat().resolvedOptions().timeZone
  const add = (
    <FormDialog
      title={text.setup.addBranch}
      schema={addSchema}
      defaults={{ name: '', code: '', timezone: zone, address: '' }}
      submitLabel={text.setup.addBranch}
      onSave={(values) => api.post('/branches', values)}
      refresh={refresh}
      done={text.setup.saved}
      trigger={(open) => <AddButton label={text.setup.addBranch} onClick={open} />}
    >
      <TextField name="name" label={text.common.name} />
      <TextField name="code" label={text.setup.code} hint={text.setup.codeHint} />
      <SelectField name="timezone" label={text.setup.timezone} options={zoneOptions(zone)} />
      <TextField name="address" label={text.setup.address} />
    </FormDialog>
  )
  return (
    <Loaded
      query={query}
      empty={<Empty title={text.setup.noBranches} body={text.setup.noBranchesBody} action={add} />}
    >
      {(branches) => (
        <div className="space-y-4">
          {add}
          <Table
            label={text.setup.tabs.branches}
            rows={branches}
            rowKey={(branch) => branch.id}
            columns={[
              {
                head: text.common.name,
                cell: (branch) => (
                  <>
                    <strong className="block">{branch.name}</strong>
                    <span className="text-sm text-ink-soft">{branch.address}</span>
                  </>
                ),
              },
              { head: text.setup.code, cell: (branch) => branch.code },
              { head: text.setup.timezone, cell: (branch) => branch.timezone },
              { head: text.setup.status, cell: (branch) => <InUse active={branch.active} /> },
              { head: '', end: true, cell: (branch) => <BranchButtons branch={branch} /> },
            ]}
          />
        </div>
      )}
    </Loaded>
  )
}

function BranchButtons({ branch }: { branch: Branch }) {
  const [open, setOpen] = useState<'hours' | 'holidays' | null>(null)
  const close = () => setOpen(null)
  return (
    <div className="flex justify-end gap-2">
      <RowButton label={text.setup.hours} row={branch.name} onClick={() => setOpen('hours')} />
      <RowButton label={text.setup.holidays} row={branch.name} onClick={() => setOpen('holidays')} />
      <FormDialog
        title={text.setup.editBranch}
        schema={editSchema}
        defaults={{ name: branch.name, timezone: branch.timezone, address: branch.address ?? '', active: branch.active }}
        onSave={(values) => api.patch(`/branches/${branch.id}`, { ...values, version: branch.version })}
        refresh={refresh}
        done={text.setup.saved}
        trigger={(show) => <RowButton label={text.common.edit} row={branch.name} onClick={show} />}
      >
        <TextField name="name" label={text.common.name} />
        <SelectField name="timezone" label={text.setup.timezone} options={zoneOptions(branch.timezone)} />
        <TextField name="address" label={text.setup.address} />
        <CheckField name="active" label={text.common.active} hint={text.common.activeHint} />
      </FormDialog>
      <Dialog
        open={open === 'hours'}
        onOpenChange={close}
        title={text.setup.hoursOf(branch.name)}
        body={text.setup.hoursBody}
      >
        <Hours branch={branch} onDone={close} />
      </Dialog>
      <Dialog open={open === 'holidays'} onOpenChange={close} title={text.setup.holidaysOf(branch.name)}>
        <Holidays branch={branch} />
      </Dialog>
    </div>
  )
}

const dayFields = Object.fromEntries(
  text.setup.weekdays.flatMap((_, i) => [
    [`opens${i + 1}`, z.string()],
    [`closes${i + 1}`, z.string()],
  ]),
)
const hoursSchema = z.object(dayFields).superRefine((values, context) => {
  text.setup.weekdays.forEach((_, i) => {
    const opens = values[`opens${i + 1}`] ?? ''
    const closes = values[`closes${i + 1}`] ?? ''
    if ((opens === '') !== (closes === '') || (opens && closes <= opens)) {
      context.addIssue({ code: 'custom', path: [`closes${i + 1}`], message: text.timeOff.order })
    }
  })
})

function Hours({ branch, onDone }: { branch: Branch; onDone: () => void }) {
  const path = `/branches/${branch.id}/hours`
  const query = useGet<Schemas['OpeningHoursBody']>(path)
  return (
    <Loaded query={query}>
      {({ days }) => (
        <Form
          schema={hoursSchema}
          defaults={Object.fromEntries(
            text.setup.weekdays.flatMap((_, i) => {
              const day = days.find(({ weekday }) => weekday === i + 1)
              return [
                [`opens${i + 1}`, day?.opens.slice(0, 5) ?? ''],
                [`closes${i + 1}`, day?.closes.slice(0, 5) ?? ''],
              ]
            }),
          )}
          submitLabel={text.common.save}
          onSave={(values) =>
            api.put(path, {
              days: text.setup.weekdays.flatMap((_, i) => {
                const opens = values[`opens${i + 1}`]
                return opens ? [{ weekday: i + 1, opens, closes: values[`closes${i + 1}`] }] : []
              }),
            })
          }
          refresh={['branches', 'slots']}
          done={text.setup.saved}
          onDone={onDone}
        >
          {text.setup.weekdays.map((name, i) => (
            <fieldset key={name}>
              <legend className="font-bold">{name}</legend>
              <div className="grid grid-cols-2 gap-4">
                <TextField name={`opens${i + 1}`} label={text.setup.opens} type="time" />
                <TextField name={`closes${i + 1}`} label={text.setup.closes} type="time" />
              </div>
            </fieldset>
          ))}
        </Form>
      )}
    </Loaded>
  )
}

const holidaySchema = z.object({ date: fields.date, name: fields.name() })

function Holidays({ branch }: { branch: Branch }) {
  const path = `/branches/${branch.id}/holidays`
  const query = useGet<Schemas['HolidayResponse'][]>(path)
  const refresh = ['branches', 'slots']
  return (
    <div className="space-y-6">
      <Loaded query={query} empty={<p className="text-ink-soft">{text.setup.noHolidays}</p>}>
        {(holidays) => (
          <ul className="divide-y divide-line">
            {holidays.map((holiday) => (
              <li key={holiday.id} className="flex items-center justify-between gap-4 py-3">
                <p>
                  <strong>{plainDay(holiday.date)}</strong> {holiday.name}
                </p>
                <ConfirmButton
                  label={text.common.remove}
                  name={`${text.common.remove}: ${holiday.name}`}
                  title={`${text.common.remove}: ${holiday.name}`}
                  run={() => api.delete(`${path}/${holiday.id}`)}
                  refresh={refresh}
                />
              </li>
            ))}
          </ul>
        )}
      </Loaded>
      <Form
        key={query.data?.length}
        schema={holidaySchema}
        defaults={{ date: '', name: '' }}
        submitLabel={text.setup.addHoliday}
        onSave={(values) => api.post(path, values)}
        refresh={refresh}
        done={text.setup.saved}
      >
        <TextField name="date" label={text.common.date} type="date" min={today(branch.timezone)} />
        <TextField name="name" label={text.setup.holidayName} />
      </Form>
    </div>
  )
}
