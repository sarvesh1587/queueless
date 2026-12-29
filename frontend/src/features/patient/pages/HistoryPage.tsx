import { Star } from 'lucide-react'
import { useState } from 'react'
import * as z from 'zod'

import { AreaField, Form } from '@/components/form'
import { Empty, Loaded, Page } from '@/components/Page'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Dialog } from '@/components/ui/dialog'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'
import { dayOf } from '@/lib/time'
import { cn } from '@/lib/utils'

type Visit = Schemas['PastVisit']

export function HistoryPage() {
  const query = useGet<Visit[]>('/me/visits')
  const [rating, setRating] = useState<Visit | null>(null)
  return (
    <Page title={text.history.title}>
      <Loaded query={query} empty={<Empty title={text.history.none} />}>
        {(visits) => (
          <Card className="py-2">
            <ul className="divide-y divide-line">
              {visits.map((visit) => (
                <li key={visit.id} className="flex flex-wrap items-center gap-x-5 gap-y-2 py-4">
                  <span className="w-20 text-xl font-bold tabular-nums">{visit.code}</span>
                  <div className="min-w-0 flex-1">
                    <p className="font-semibold">{visit.doctorName ?? visit.queueName}</p>
                    <p className="text-sm text-ink-soft">
                      {dayOf(visit.queuedAt)}, {visit.departmentName}, {text.tokenStatus[visit.status]}
                    </p>
                  </div>
                  {visit.rating !== undefined ? (
                    <p className="text-sm font-semibold">{text.history.rated(visit.rating)}</p>
                  ) : (
                    visit.status === 'COMPLETED' && (
                      <Button
                        variant="outline"
                        size="small"
                        aria-label={`${text.history.rate}: ${visit.code}`}
                        onClick={() => setRating(visit)}
                      >
                        {text.history.rate}
                      </Button>
                    )
                  )}
                </li>
              ))}
            </ul>
          </Card>
        )}
      </Loaded>
      {rating && <RateDialog visit={rating} onClose={() => setRating(null)} />}
    </Page>
  )
}

const schema = z.object({ comment: fields.optional(1000) })

function RateDialog({ visit, onClose }: { visit: Visit; onClose: () => void }) {
  const [stars, setStars] = useState(5)
  return (
    <Dialog
      open
      onOpenChange={onClose}
      title={visit.doctorName ? text.history.rateTitle(visit.doctorName) : text.history.rateTitleQueue}
    >
      <Form
        schema={schema}
        defaults={{ comment: '' }}
        submitLabel={text.history.send}
        onSave={({ comment }) => api.post(`/me/tokens/${visit.id}/feedback`, { rating: stars, comment })}
        refresh={['my-visits']}
        done={text.history.thanks}
        onDone={onClose}
      >
        <fieldset className="flex gap-1">
          <legend className="sr-only">{text.history.rate}</legend>
          {[1, 2, 3, 4, 5].map((value) => (
            <label
              key={value}
              title={text.history.stars(value)}
              className="cursor-pointer rounded-lg p-1.5 has-focus-visible:outline-2 has-focus-visible:outline-accent"
            >
              <input
                type="radio"
                name="stars"
                className="sr-only"
                aria-label={text.history.stars(value)}
                checked={stars === value}
                onChange={() => setStars(value)}
              />
              <Star
                className={cn('size-8', value <= stars ? 'fill-signal text-urgent' : 'text-field-line')}
                aria-hidden
              />
            </label>
          ))}
        </fieldset>
        <AreaField name="comment" label={text.history.comment} />
      </Form>
    </Dialog>
  )
}
