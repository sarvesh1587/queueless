import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'

import type { Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { plainDay } from '@/lib/time'

const axis = { tickLine: false, axisLine: false, tick: { fill: 'var(--color-ink-soft)', fontSize: 13 } } as const
const grid = <CartesianGrid vertical={false} stroke="var(--color-line)" />
const tooltip = {
  cursor: { fill: 'var(--color-accent-tint)' },
  contentStyle: { borderRadius: 8, border: '1px solid var(--color-line)', color: 'var(--color-ink)' },
  itemStyle: { color: 'var(--color-ink)' },
}
/** A sliver of the card between two fills that touch. */
const gap = { stroke: 'var(--color-surface)', strokeWidth: 1 }

export const hourLabel = (hour: number) => `${hour % 12 || 12} ${hour < 12 ? 'am' : 'pm'}`

export function DaysChart({ days }: { days: Schemas['Report']['days'] }) {
  return (
    <ResponsiveContainer width="100%" height={280}>
      <BarChart data={days} maxBarSize={36} accessibilityLayer margin={{ left: -16 }}>
        {grid}
        <XAxis dataKey="date" tickFormatter={plainDay} minTickGap={28} {...axis} />
        <YAxis allowDecimals={false} {...axis} />
        <Tooltip labelFormatter={(date) => typeof date === 'string' && plainDay(date)} {...tooltip} />
        <Legend
          iconType="square"
          iconSize={12}
          formatter={(label: string) => <span className="text-ink">{label}</span>}
        />
        <Bar dataKey="served" name={text.reports.seen} stackId="day" fill="var(--color-chart-1)" {...gap} />
        <Bar
          dataKey="missed"
          name={text.reports.missed}
          stackId="day"
          fill="var(--color-chart-2)"
          radius={[4, 4, 0, 0]}
          {...gap}
        />
      </BarChart>
    </ResponsiveContainer>
  )
}

export function HoursChart({ hours }: { hours: Schemas['Report']['hours'] }) {
  return (
    <ResponsiveContainer width="100%" height={280}>
      <BarChart data={hours} maxBarSize={36} accessibilityLayer margin={{ left: -16 }}>
        {grid}
        <XAxis dataKey="hour" tickFormatter={hourLabel} minTickGap={12} {...axis} />
        <YAxis {...axis} />
        <Tooltip labelFormatter={(hour) => hourLabel(Number(hour))} {...tooltip} />
        <Bar dataKey="averageWait" name={text.reports.wait} fill="var(--color-chart-1)" radius={[4, 4, 0, 0]} />
      </BarChart>
    </ResponsiveContainer>
  )
}
