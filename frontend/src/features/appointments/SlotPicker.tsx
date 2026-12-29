import { useId } from 'react'

import { Loaded } from '@/components/Page'
import { Input } from '@/components/ui/input'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { clock } from '@/lib/time'
import { cn } from '@/lib/utils'

interface SlotPickerProps {
  doctorId: string
  typeId: string
  timeZone: string
  date: string
  earliest: string
  onDate: (date: string) => void
  /** Start of the chosen time. */
  value: string | null
  onChange: (startsAt: string) => void
}

export function SlotPicker({ doctorId, typeId, timeZone, date, earliest, onDate, value, onChange }: SlotPickerProps) {
  const id = useId()
  const slots = useGet<Schemas['SlotResponse'][]>(
    `/slots?doctorId=${doctorId}&consultationTypeId=${typeId}&date=${date}`,
    { enabled: date !== '', every: 60_000 },
  )
  return (
    <div className="space-y-5">
      <div className="max-w-60 space-y-1.5">
        <label htmlFor={id} className="block text-sm font-semibold">
          {text.common.date}
        </label>
        <Input id={id} type="date" min={earliest} value={date} onChange={(event) => onDate(event.target.value)} />
      </div>
      {date && (
        <Loaded
          query={slots}
          empty={
            <div>
              <p className="font-semibold">{text.booking.noSlots}</p>
              <p className="text-ink-soft">{text.booking.noSlotsBody}</p>
            </div>
          }
        >
          {(free) => (
            <fieldset>
              <legend className="mb-2 text-sm font-semibold">{text.booking.freeTimes}</legend>
              <div className="grid grid-cols-3 gap-2 sm:grid-cols-5">
                {free.map(({ start }) => (
                  <label
                    key={start}
                    className={cn(
                      'grid h-12 cursor-pointer place-items-center rounded-lg border text-sm font-semibold has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-accent',
                      value === start ? 'border-signal bg-signal' : 'border-field-line bg-surface hover:bg-accent-tint',
                    )}
                  >
                    <input
                      type="radio"
                      name={id}
                      className="sr-only"
                      checked={value === start}
                      onChange={() => onChange(start)}
                    />
                    {clock(start, timeZone)}
                  </label>
                ))}
              </div>
            </fieldset>
          )}
        </Loaded>
      )}
    </div>
  )
}
