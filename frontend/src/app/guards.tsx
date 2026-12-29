import { Navigate, Outlet, useLocation } from 'react-router'

import { StatusPage } from '@/components/StatusPage'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { useMe } from '@/features/auth/api'
import { text } from '@/lib/i18n/en'

/** Decides what to show, never what is allowed: the API checks every request by itself. */
export function RequireSignIn() {
  const me = useMe()
  const location = useLocation()
  if (me.isPending) return <PageSkeleton />
  if (me.isError && !me.data) return <LoadFailed error={me.error} retry={() => void me.refetch()} />
  if (!me.data) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
  return <Outlet context={me.data} />
}

/** Sends people who are already signed in to the page they first asked for. */
export function GuestOnly() {
  const me = useMe()
  const location = useLocation()
  if (me.isPending) return <PageSkeleton />
  if (me.data) {
    const from = (location.state as { from?: string } | null)?.from
    return <Navigate to={from ?? '/'} replace />
  }
  return <Outlet />
}

function LoadFailed({ error, retry }: { error: Error; retry: () => void }) {
  return (
    <StatusPage
      title={text.errors.loadTitle}
      body={error.message}
      action={<Button onClick={retry}>{text.common.retry}</Button>}
    />
  )
}

function PageSkeleton() {
  return (
    <div role="status" aria-label={text.common.loading} className="mx-auto max-w-6xl space-y-6 p-6">
      <Skeleton className="h-10 w-40" />
      <Skeleton className="h-40 w-full" />
    </div>
  )
}
