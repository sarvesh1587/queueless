import { CircleAlert, CircleCheck } from 'lucide-react'

import { Loaded, Page } from '@/components/Page'
import { Table } from '@/components/Table'
import { Card } from '@/components/ui/card'
import { RowButton } from '@/features/setup/parts'
import { api } from '@/lib/api/client'
import { useAction, useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { dayAndClock } from '@/lib/time'
import { cn } from '@/lib/utils'

const { platform } = text

export function MessagesPage() {
  const query = useGet<Schemas['MessagingResponse']>('/platform/messaging', { every: 10_000 })
  const replay = useAction((consumer: string) => api.post(`/platform/messaging/${consumer}/replay`), {
    refresh: ['platform'],
    done: platform.replayed,
  })
  return (
    <Page title={platform.messagesTitle} body={platform.messagesBody}>
      <Loaded query={query}>
        {({ brokerReachable, unpublished, oldestUnpublished, consumers }) => {
          const Icon = brokerReachable ? CircleCheck : CircleAlert
          return (
            <>
              <Card>
                <p className={cn('flex items-center gap-3 text-lg font-bold', !brokerReachable && 'text-danger')}>
                  <Icon className="size-6 shrink-0" aria-hidden />
                  {brokerReachable ? platform.brokerUp : platform.brokerDown}
                </p>
                <p className="mt-1 text-ink-soft">
                  {platform.unpublished(unpublished)}{' '}
                  {oldestUnpublished && platform.oldest(dayAndClock(oldestUnpublished))}
                </p>
              </Card>
              <Table
                label={platform.messagesTitle}
                rows={consumers}
                rowKey={(consumer) => consumer.name}
                columns={[
                  { head: platform.consumer, cell: (consumer) => <strong>{consumer.name}</strong> },
                  { head: platform.queued, end: true, cell: (consumer) => consumer.waiting },
                  { head: platform.failed, end: true, cell: (consumer) => consumer.failed },
                  {
                    head: '',
                    end: true,
                    cell: (consumer) =>
                      consumer.failed > 0 && (
                        <RowButton
                          label={platform.replay}
                          row={consumer.name}
                          onClick={() => replay.mutate(consumer.name)}
                        />
                      ),
                  },
                ]}
              />
            </>
          )
        }}
      </Loaded>
    </Page>
  )
}
