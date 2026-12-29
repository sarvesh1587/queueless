import type { UseQueryResult } from '@tanstack/react-query'
import type { ReactNode } from 'react'

import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { text } from '@/lib/i18n/en'

interface PageProps {
  title: string
  body?: string
  actions?: ReactNode
  children: ReactNode
}

export function Page({ title, body, actions, children }: PageProps) {
  return (
    <div className="space-y-6">
      <title>{`${title} | ${text.brand.name}`}</title>
      <div className="flex flex-wrap items-center gap-x-5 gap-y-3">
        <div className="min-w-0 flex-1 basis-72">
          <h1 className="text-3xl font-bold tracking-tight text-balance">{title}</h1>
          {body && <p className="mt-1 max-w-prose text-ink-soft">{body}</p>}
        </div>
        {actions}
      </div>
      {children}
    </div>
  )
}

export function Empty({ title, body, action }: { title: string; body?: string; action?: ReactNode }) {
  return (
    <div className="space-y-3 rounded-2xl border border-dashed border-field-line px-6 py-10 text-center">
      <p className="text-lg font-bold">{title}</p>
      {body && <p className="mx-auto max-w-prose text-ink-soft">{body}</p>}
      {action}
    </div>
  )
}

interface LoadedProps<T> {
  query: UseQueryResult<T>
  /** Shown in place of an empty list. */
  empty?: ReactNode
  children: (data: NoInfer<T>) => ReactNode
}

/** The four states of anything read from the server: loading, failed, empty and there. */
export function Loaded<T>({ query, empty, children }: LoadedProps<T>) {
  // Data that is already on screen stays there when a later check fails.
  if (query.data !== undefined) {
    return empty && Array.isArray(query.data) && query.data.length === 0 ? empty : children(query.data)
  }
  if (query.isError) {
    return (
      <div role="alert" className="flex flex-wrap items-center gap-4 rounded-2xl bg-danger-tint p-5 text-danger">
        <p className="flex-1 font-medium">{query.error.message}</p>
        <Button variant="outline" size="small" busy={query.isFetching} onClick={() => void query.refetch()}>
          {text.common.retry}
        </Button>
      </div>
    )
  }
  return (
    <div role="status" aria-label={text.common.loading} className="space-y-3">
      <Skeleton className="h-16 w-full" />
      <Skeleton className="h-40 w-full" />
    </div>
  )
}
