import { Download, FlaskConical } from 'lucide-react'
import { useId, useState, type ReactNode } from 'react'
import { Link } from 'react-router'

import { Empty, Loaded, Page } from '@/components/Page'
import { Table } from '@/components/Table'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Select } from '@/components/ui/select'
import { useCurrentUser } from '@/features/auth/currentUser'
import { activeContext, useBranch } from '@/features/auth/session'
import { api } from '@/lib/api/client'
import { useAction, useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { addDays, plainDay, today } from '@/lib/time'

import { DaysChart, hourLabel, HoursChart } from '../charts'

type Report = Schemas['Report']
const { reports } = text

const minutes = (value?: number) => (value === undefined ? text.common.noValue : text.common.minutes(value))

const percent = (value?: number) => (value === undefined ? text.common.noValue : `${value}%`)

export function ReportsPage() {
  const id = useId()
  const { branches, branch } = useBranch()
  // Someone who works in one branch sees that one; an admin starts with all of them together.
  const everywhere = !activeContext(useCurrentUser())?.branchName
  const day = today(branch?.timezone)
  const [branchId, setBranchId] = useState('')
  const [departmentId, setDepartmentId] = useState('')
  const [doctorId, setDoctorId] = useState('')
  const departments = useGet<Schemas['DepartmentResponse'][]>('/departments').data ?? []
  const doctors = useGet<Schemas['DoctorResponse'][]>('/doctors').data ?? []
  const [chosen, setChosen] = useState<{ from: string; to: string } | null>(null)
  const { from, to } = chosen ?? { from: addDays(day, -6), to: day }
  const offered = departments.filter((one) => !branchId || one.branchId === branchId)
  const params = new URLSearchParams({ from, to })
  if (branchId) params.set('branchId', branchId)
  if (departmentId) params.set('departmentId', departmentId)
  if (doctorId) params.set('doctorId', doctorId)
  const query = useGet<Report>(`/analytics/report?${params}`, { enabled: from !== '' && to !== '' })
  const download = useAction(async () => {
    const link = document.createElement('a')
    link.href = URL.createObjectURL(await api.file(`/analytics/report.csv?${params}`))
    link.download = `queueless-${from}-${to}.csv`
    link.click()
    URL.revokeObjectURL(link.href)
  })

  return (
    <Page
      title={reports.title}
      actions={
        <div className="flex flex-wrap gap-3">
          <Button asChild variant="outline">
            <Link to="/reports/what-if">
              <FlaskConical aria-hidden />
              {reports.whatIf}
            </Link>
          </Button>
          <Button variant="outline" busy={download.isPending} onClick={() => download.mutate()}>
            <Download aria-hidden />
            {reports.download}
          </Button>
        </div>
      }
    >
      <div className="flex flex-wrap items-end gap-3">
        {[1, 7, 30, 90].map((days) => {
          const start = addDays(day, 1 - days)
          return (
            <Button
              key={days}
              size="small"
              variant={from === start && to === day ? 'primary' : 'outline'}
              aria-pressed={from === start && to === day}
              onClick={() => setChosen({ from: start, to: day })}
            >
              {days === 1 ? reports.todayOnly : reports.days(days)}
            </Button>
          )
        })}
        {(['from', 'to'] as const).map((field) => (
          <div key={field} className="space-y-1">
            <label htmlFor={`${id}-${field}`} className="block text-sm font-semibold">
              {text.common[field]}
            </label>
            <Input
              id={`${id}-${field}`}
              type="date"
              className="h-11"
              value={{ from, to }[field]}
              max={day}
              onChange={(event) => setChosen({ from, to, [field]: event.target.value })}
            />
          </div>
        ))}
        {everywhere && branches.length > 1 && (
          <Filter
            label={text.common.branch}
            all={text.common.allBranches}
            items={branches}
            value={branchId}
            onChange={(next) => {
              setBranchId(next)
              setDepartmentId('')
              setDoctorId('')
            }}
          />
        )}
        <Filter
          label={text.common.department}
          all={reports.allDepartments}
          items={offered}
          value={departmentId}
          onChange={(next) => {
            setDepartmentId(next)
            setDoctorId('')
          }}
        />
        <Filter
          label={text.common.doctor}
          all={reports.allDoctors}
          items={doctors
            .filter((one) => (departmentId ? one.departmentId === departmentId : offered.some(({ id }) => id === one.departmentId)))
            .map((one) => ({ id: one.id, name: one.displayName }))}
          value={doctorId}
          onChange={setDoctorId}
        />
      </div>
      <Loaded query={query}>
        {(report) =>
          report.summary.issued === 0 && report.summary.booked === 0 ? (
            <Empty title={reports.none} body={reports.noneBody} />
          ) : (
            <Results report={report} />
          )
        }
      </Loaded>
    </Page>
  )
}

interface FilterProps {
  label: string
  all: string
  items: { id: string; name: string }[]
  value: string
  onChange: (id: string) => void
}

function Filter({ label, all, items, value, onChange }: FilterProps) {
  return (
    <div className="w-48">
      <Select
        aria-label={label}
        className="h-11"
        placeholder={all}
        options={items.map((item) => ({ value: item.id, label: item.name }))}
        value={value}
        onChange={(event) => onChange(event.target.value)}
      />
    </div>
  )
}

function Results({ report }: { report: Report }) {
  const { summary } = report
  const tiles: [string, ReactNode, string?][] = [
    [reports.tiles.served, summary.served],
    [reports.tiles.averageWait, minutes(summary.averageWait)],
    [reports.tiles.longWait, minutes(summary.longWait)],
    [reports.tiles.averageVisit, minutes(summary.averageVisit)],
    [reports.tiles.busy, percent(summary.busyPercent)],
    [reports.tiles.missed, reports.ofBooked(summary.missed, summary.issued)],
    [reports.tiles.left, reports.ofBooked(summary.cancelled, summary.issued)],
    [reports.tiles.bookedMissed, reports.ofBooked(summary.bookedMissed, summary.booked)],
    [reports.tiles.rating, summary.rating ?? text.common.noValue, reports.ratings(summary.ratings)],
    [reports.tiles.estimateError, minutes(summary.estimateError)],
  ]
  return (
    <>
      <dl className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-5">
        {tiles.map(([label, value, note]) => (
          <div key={label} className="flex flex-col-reverse justify-end rounded-2xl bg-surface p-5 shadow-card">
            <dt className="text-sm text-ink-soft">
              {label}
              {note && `, ${note}`}
            </dt>
            <dd className="text-2xl font-bold tabular-nums sm:text-3xl">{value}</dd>
          </div>
        ))}
      </dl>
      <div className="grid items-start gap-5 xl:grid-cols-2">
        <ChartCard title={reports.perDay} chart={<DaysChart days={report.days} />}>
          <Table
            label={reports.perDay}
            rows={report.days}
            rowKey={(day) => day.date}
            columns={[
              { head: text.common.date, cell: (day) => plainDay(day.date) },
              { head: reports.seen, end: true, cell: (day) => day.served },
              { head: reports.missed, end: true, cell: (day) => day.missed },
              { head: reports.averageWait, end: true, cell: (day) => minutes(day.averageWait) },
            ]}
          />
        </ChartCard>
        <ChartCard title={reports.perHour} chart={<HoursChart hours={report.hours} />}>
          <Table
            label={reports.perHour}
            rows={report.hours}
            rowKey={(hour) => String(hour.hour)}
            columns={[
              { head: reports.hour, cell: (hour) => hourLabel(hour.hour) },
              { head: reports.arrivals, end: true, cell: (hour) => hour.arrivals },
              { head: reports.averageWait, end: true, cell: (hour) => minutes(hour.averageWait) },
            ]}
          />
        </ChartCard>
      </div>
      <Groups title={reports.departments} groups={report.departments} />
      <Groups title={reports.doctors} groups={report.doctors} withBusy />
    </>
  )
}

function ChartCard({ title, chart, children }: { title: string; chart: ReactNode; children: ReactNode }) {
  return (
    <Card className="min-w-0 space-y-4">
      <h2 className="text-lg font-bold">{title}</h2>
      {chart}
      <details>
        <summary className="cursor-pointer text-sm font-semibold">{reports.showTable}</summary>
        <div className="mt-3">{children}</div>
      </details>
    </Card>
  )
}

function Groups({ title, groups, withBusy }: { title: string; groups: Report['doctors']; withBusy?: boolean }) {
  if (groups.length === 0) return null
  return (
    <section className="space-y-3">
      <h2 className="text-lg font-bold">{title}</h2>
      <Table
        label={title}
        rows={groups}
        rowKey={(group) => group.id}
        columns={[
          { head: text.common.name, cell: (group) => <strong>{group.name}</strong> },
          { head: reports.seen, end: true, cell: (group) => group.served },
          { head: reports.missed, end: true, cell: (group) => group.missed },
          { head: reports.averageWait, end: true, cell: (group) => minutes(group.averageWait) },
          { head: reports.averageVisit, end: true, cell: (group) => minutes(group.averageVisit) },
          ...(withBusy
            ? [{ head: reports.busy, end: true, cell: (group: Report['doctors'][number]) => percent(group.busyPercent) }]
            : []),
          { head: reports.rating, end: true, cell: (group) => group.rating ?? text.common.noValue },
        ]}
      />
    </section>
  )
}
