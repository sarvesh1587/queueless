import { useEffect, useRef } from 'react'

import { useGet, useRefresh, type Schemas } from '@/lib/api/hooks'
import { useLive, useLiveConnection } from '@/lib/live'

export type MyToken = Schemas['MyToken']

/** A call to one room changes the place of everybody waiting, so their phones ask again at slightly different times. */
const SPREAD = 3_000

/** The person's tokens of today, kept current. */
export function useMyTokens() {
  const connected = useLiveConnection()
  const query = useGet<MyToken[]>('/me/tokens', { every: connected ? 30_000 : 20_000 })
  const [first, second] = query.data?.map((token) => token.queueId) ?? []
  const refresh = useRefresh()
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined)
  const changed = () => {
    clearTimeout(timer.current)
    timer.current = setTimeout(() => void refresh(['my-tokens']), Math.random() * SPREAD)
  }
  useEffect(() => () => clearTimeout(timer.current), [])
  // Being called must show at once, and this message comes only to the person called.
  useLive('/user/queue/notifications', () => void refresh(['my-tokens', 'my-appointments']))
  useLive(first ? `/topic/queues.${first}` : null, changed)
  useLive(second ? `/topic/queues.${second}` : null, changed)
  return query
}
