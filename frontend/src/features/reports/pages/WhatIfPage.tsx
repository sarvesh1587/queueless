import { useState } from 'react'
import { Link } from 'react-router'
import * as z from 'zod'

import { Form, SelectField, TextField } from '@/components/form'
import { Empty, Loaded, Page } from '@/components/Page'
import { Table } from '@/components/Table'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { useBranch } from '@/features/auth/session'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'
import { addDays, plainDay, today } from '@/lib/time'

type Result = Schemas['Result']
type Outcome = Schemas['Outcome']
const { whatIf } = text

const schema = z.object({
  queueId: fields.choice,
  date: fields.date,
  doctors: fields.whole(1, 20),
  visitChangePercent: fields.whole(-80, 200),
  arrivalChangePercent: fields.whole(-90, 200),
  openingChangeMinutes: fields.whole(-180, 180),
})

export function WhatIfPage() {
  const { branch } = useBranch()
  const queues = useGet<Schemas['QueueResponse'][]>('/queues')
  const earlier = useGet<Result[]>('/simulations')
  const [result, setResult] = useState<Result | null>(null)
  const day = today(branch?.timezone)
  return (
    <Page
      title={whatIf.title}
      body={whatIf.body}
      actions={
        <Button asChild variant="outline">
          <Link to="/reports">{whatIf.back}</Link>
        </Button>
      }
    >
      <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
        <Card>
          <Form
            schema={schema}
            defaults={{
              queueId: '',
              date: addDays(day, -1),
              doctors: '1',
              visitChangePercent: '0',
              arrivalChangePercent: '0',
              openingChangeMinutes: '0',
            }}
            submitLabel={whatIf.run}
            onSave={async (values) => setResult(await api.post<Result>('/simulations', values))}
            refresh={['simulations']}
          >
            <SelectField
              name="queueId"
              label={whatIf.queue}
              placeholder={text.validation.choose}
              options={(queues.data ?? []).map((queue) => ({ value: queue.id, label: queue.name }))}
            />
            <TextField name="date" label={whatIf.date} type="date" max={day} />
            <TextField name="doctors" label={whatIf.doctors} inputMode="numeric" />
            <TextField name="visitChangePercent" label={whatIf.visitChange} hint={whatIf.visitHint} />
            <TextField name="arrivalChangePercent" label={whatIf.arrivalChange} hint={whatIf.arrivalHint} />
            <TextField name="openingChangeMinutes" label={whatIf.openingChange} hint={whatIf.openingHint} />
          </Form>
        </Card>
        <div className="space-y-5" aria-live="polite">
          {result && <Comparison result={result} />}
        </div>
      </div>
      <section className="space-y-3">
        <h2 className="text-lg font-bold">{whatIf.earlier}</h2>
        <Loaded query={earlier} empty={<Empty title={whatIf.none} />}>
          {(results) => (
            <Table
              label={whatIf.earlier}
              rows={results.map((item, index) => ({ ...item, index }))}
              rowKey={(item) => String(item.index)}
              columns={[
                { head: whatIf.queue, cell: (item) => <strong>{item.queueName}</strong> },
                { head: whatIf.date, cell: (item) => plainDay(item.scenario.date) },
                { head: whatIf.doctors, end: true, cell: (item) => item.scenario.doctors },
                { head: whatIf.visitChange, end: true, cell: (item) => item.scenario.visitChangePercent },
                { head: whatIf.arrivalChange, end: true, cell: (item) => item.scenario.arrivalChangePercent },
                { head: whatIf.openingChange, end: true, cell: (item) => item.scenario.openingChangeMinutes },
                { head: whatIf.before, end: true, cell: (item) => text.common.minutes(item.asItWas.averageWait) },
                { head: whatIf.after, end: true, cell: (item) => text.common.minutes(item.changed.averageWait) },
              ]}
            />
          )}
        </Loaded>
      </section>
    </Page>
  )
}

function Comparison({ result }: { result: Result }) {
  const rows: [string, (outcome: Outcome) => string | number][] = [
    [whatIf.people, (outcome) => outcome.people],
    [whatIf.doctors, (outcome) => outcome.doctors],
    [whatIf.longWait, (outcome) => text.common.minutes(outcome.longWait)],
    [whatIf.longestWait, (outcome) => text.common.minutes(outcome.longestWait)],
    [whatIf.finish, (outcome) => text.common.minutes(outcome.minutesToFinish)],
  ]
  return (
    <>
      <div className="grid overflow-hidden rounded-2xl shadow-card sm:grid-cols-2">
        <div className="bg-surface p-6">
          <p className="font-bold">{whatIf.before}</p>
          <p className="font-wide mt-3 text-4xl font-extrabold tabular-nums">
            {text.common.minutes(result.asItWas.averageWait)}
          </p>
          <p className="text-sm text-ink-soft">{whatIf.averageWait}</p>
        </div>
        <div className="bg-accent p-6 text-white">
          <p className="font-bold">{whatIf.after}</p>
          <p className="font-wide mt-3 text-4xl font-extrabold text-signal tabular-nums">
            {text.common.minutes(result.changed.averageWait)}
          </p>
          <p className="text-sm text-accent-soft">{whatIf.averageWait}</p>
        </div>
      </div>
      <Table
        label={result.queueName}
        rows={rows}
        rowKey={([label]) => label}
        columns={[
          { head: result.queueName, cell: ([label]) => label },
          { head: whatIf.before, end: true, cell: ([, value]) => value(result.asItWas) },
          { head: whatIf.after, end: true, cell: ([, value]) => <strong>{value(result.changed)}</strong> },
        ]}
      />
      <p className="text-sm text-ink-soft">
        {result.measuredWait !== undefined && whatIf.measured(result.measuredWait)} {whatIf.note}
      </p>
    </>
  )
}
