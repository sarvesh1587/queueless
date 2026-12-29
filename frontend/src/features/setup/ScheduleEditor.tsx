import { Plus, X } from 'lucide-react'
import { useId, useState } from 'react'

import { FormError } from '@/components/FormError'
import { Loaded } from '@/components/Page'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { api } from '@/lib/api/client'
import { useAction, useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

type Shift = Schemas['Shift']

export function ScheduleEditor({ doctorId, onDone }: { doctorId: string; onDone: () => void }) {
  const query = useGet<Schemas['ScheduleBody']>(`/doctors/${doctorId}/schedule`)
  return (
    <Loaded query={query}>{({ shifts }) => <Editor doctorId={doctorId} stored={shifts} onDone={onDone} />}</Loaded>
  )
}

/** A week in which a day may have several shifts, such as morning and evening. */
function Editor({ doctorId, stored, onDone }: { doctorId: string; stored: Shift[]; onDone: () => void }) {
  const id = useId()
  const [shifts, setShifts] = useState(() =>
    stored.map((shift) => ({ ...shift, starts: shift.starts.slice(0, 5), ends: shift.ends.slice(0, 5) })),
  )
  const [problem, setProblem] = useState<string>()
  const save = useAction(() => api.put(`/doctors/${doctorId}/schedule`, { shifts }), {
    refresh: ['doctors', 'slots'],
    done: text.setup.saved,
    announceErrors: false,
  })
  const change = (index: number, values: Partial<Shift>) =>
    setShifts((all) => all.map((shift, i) => (i === index ? { ...shift, ...values } : shift)))

  return (
    <form
      className="space-y-5"
      onSubmit={(event) => {
        event.preventDefault()
        event.stopPropagation()
        if (shifts.some((shift) => !shift.starts || shift.ends <= shift.starts)) {
          setProblem(text.timeOff.order)
          return
        }
        setProblem(undefined)
        save.mutate(undefined, { onSuccess: onDone, onError: (error) => setProblem(error.message) })
      }}
    >
      <FormError message={problem} />
      <ul className="divide-y divide-line">
        {text.setup.weekdays.map((name, i) => {
          const weekday = i + 1
          const own = shifts.map((shift, index) => ({ shift, index })).filter(({ shift }) => shift.weekday === weekday)
          return (
            <li key={name} className="space-y-2 py-3">
              <div className="flex items-center justify-between gap-3">
                <p className="font-bold">
                  {name} {own.length === 0 && <span className="font-normal text-ink-soft">{text.setup.dayOff}</span>}
                </p>
                <Button
                  variant="outline"
                  size="small"
                  aria-label={text.setup.addHours(name)}
                  onClick={() =>
                    setShifts((all) => [
                      ...all,
                      { weekday, starts: own.length ? '17:00' : '09:00', ends: own.length ? '20:00' : '13:00', walkInShare: 30 },
                    ])
                  }
                >
                  <Plus aria-hidden />
                  {text.common.add}
                </Button>
              </div>
              {own.map(({ shift, index }) => (
                <div key={index} className="flex items-end gap-2">
                  {(['starts', 'ends'] as const).map((field) => (
                    <div key={field} className="min-w-0 flex-1 space-y-1">
                      <label htmlFor={`${id}-${index}-${field}`} className="text-sm font-semibold">
                        {text.setup[field]}
                      </label>
                      <Input
                        id={`${id}-${index}-${field}`}
                        type="time"
                        className="px-2"
                        value={shift[field]}
                        onChange={(event) => change(index, { [field]: event.target.value })}
                      />
                    </div>
                  ))}
                  <div className="w-24 space-y-1">
                    <label htmlFor={`${id}-${index}-share`} className="text-sm font-semibold">
                      {text.setup.share}
                    </label>
                    <Input
                      id={`${id}-${index}-share`}
                      type="number"
                      min={0}
                      max={100}
                      required
                      className="px-2"
                      value={Number.isNaN(shift.walkInShare) ? '' : shift.walkInShare}
                      onChange={(event) => change(index, { walkInShare: event.target.valueAsNumber })}
                    />
                  </div>
                  <Button
                    variant="outline"
                    className="w-12 px-0"
                    aria-label={text.setup.removeHours(name)}
                    onClick={() => setShifts((all) => all.filter((_, other) => other !== index))}
                  >
                    <X aria-hidden />
                  </Button>
                </div>
              ))}
            </li>
          )
        })}
      </ul>
      <Button type="submit" busy={save.isPending}>
        {text.common.save}
      </Button>
    </form>
  )
}
