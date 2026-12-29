import type { ReactNode } from 'react'

import { cn } from '@/lib/utils'

export interface Column<T> {
  head: string
  cell: (row: T) => ReactNode
  /** Numbers and buttons sit at the right. */
  end?: boolean
}

interface TableProps<T> {
  label: string
  rows: readonly T[]
  columns: readonly Column<T>[]
  rowKey: (row: T) => string
}

export function Table<T>({ label, rows, columns, rowKey }: TableProps<T>) {
  return (
    <div className="overflow-x-auto rounded-2xl bg-surface shadow-card">
      <table className="w-full text-left" aria-label={label}>
        <thead>
          <tr className="border-b border-line text-sm text-ink-soft">
            {columns.map(({ head, end }) => (
              <th key={head} scope="col" className={cn('px-4 py-3 font-semibold whitespace-nowrap', end && 'text-right')}>
                {head}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {rows.map((row) => (
            <tr key={rowKey(row)}>
              {columns.map(({ head, cell, end }) => (
                <td key={head} className={cn('px-4 py-3 align-middle', end && 'text-right tabular-nums')}>
                  {cell(row)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
