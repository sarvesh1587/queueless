import { useEffect, useEffectEvent } from 'react'

import { Empty, Loaded, Page } from '@/components/Page'
import { Badge } from '@/components/ui/badge'
import { Card } from '@/components/ui/card'
import { api } from '@/lib/api/client'
import { useAction, useGet, useRefresh, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { dayAndClock } from '@/lib/time'

export function NotificationsPage() {
  const inbox = useGet<Schemas['Inbox']>('/me/notifications')
  // Without a refresh the list keeps saying which ones were new when the page opened. The bell clears on leaving.
  const { mutate: markRead } = useAction(() => api.post('/me/notifications/read'), { announceErrors: false })
  const unread = (inbox.data?.unread ?? 0) > 0
  useEffect(() => {
    if (unread) markRead()
  }, [unread, markRead])
  const refresh = useRefresh()
  const leave = useEffectEvent(() => void refresh(['my-notifications']))
  useEffect(() => () => leave(), [])

  return (
    <Page title={text.notifications.title}>
      <Loaded query={inbox}>
        {({ items }) =>
          items.length === 0 ? (
            <Empty title={text.notifications.none} />
          ) : (
            <Card className="max-w-2xl py-2">
              <ul className="divide-y divide-line">
                {items.map((item) => (
                  <li key={item.id} className="space-y-1 py-4">
                    <p className="flex items-center justify-between gap-3 font-bold">
                      {item.title}
                      {!item.read && <Badge tone="signal">{text.notifications.isNew}</Badge>}
                    </p>
                    <p>{item.body}</p>
                    <p className="text-sm text-ink-soft">{dayAndClock(item.createdAt)}</p>
                  </li>
                ))}
              </ul>
            </Card>
          )
        }
      </Loaded>
    </Page>
  )
}
