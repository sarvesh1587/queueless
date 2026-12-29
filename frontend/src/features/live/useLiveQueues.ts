import { useRefresh, type Schemas, useGet } from '@/lib/api/hooks'
import { useLive, useLiveConnection } from '@/lib/live'

export type Snapshot = Schemas['QueueSnapshot']
export type QueueEntry = Schemas['QueueEntry']
export type TokenAction = QueueEntry['actions'][number]

/** The queues of a branch as they are now. Without live messages the page checks more often by itself. */
export function useLiveQueues(branchId?: string) {
  const connected = useLiveConnection()
  const refresh = useRefresh()
  useLive(branchId ? `/topic/branches.${branchId}` : null, () => void refresh(['queues', 'doctors']))
  const query = useGet<Snapshot[]>(`/queues/live?branchId=${branchId}`, {
    enabled: branchId !== undefined,
    // Also when connected, because the server may have lost its message broker while the connection stands.
    every: connected ? 15_000 : 10_000,
  })
  return { query, connected }
}
