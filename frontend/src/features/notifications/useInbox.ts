import { useGet, useRefresh, type Schemas } from '@/lib/api/hooks'
import { useLive } from '@/lib/live'

export function useInbox() {
  const refresh = useRefresh()
  useLive('/user/queue/notifications', () => void refresh(['my-notifications']))
  return useGet<Schemas['Inbox']>('/me/notifications', { every: 120_000 })
}
