import { useId } from 'react'

import { Select } from '@/components/ui/select'
import { api } from '@/lib/api/client'
import { useAction, useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

/** The signed-in doctor's day in numbers, and the room patients are sent to. */
export function DoctorDay({ branchId }: { branchId: string }) {
  const id = useId()
  const day = useGet<Schemas['DoctorDayResponse']>('/doctors/me/summary')
  const rooms = useGet<Schemas['RoomResponse'][]>('/counters')
  const take = useAction((roomId: string) => api.post(`/counters/${roomId}/take`), {
    refresh: ['counters', 'queues'],
    done: text.live.roomTaken,
  })
  if (!day.data) return null
  const { doctorId, served, waiting, missed, averageMinutes, rating } = day.data
  const free = rooms.data?.filter(
    (room) =>
      room.active && room.branchId === branchId && (!room.currentDoctorId || room.currentDoctorId === doctorId),
  )
  const mine = free?.find((room) => room.currentDoctorId === doctorId)
  const numbers = [
    [text.day.served, served],
    [text.day.waiting, waiting],
    [text.day.missed, missed],
    [text.day.average, averageMinutes === undefined ? text.common.noValue : text.common.minutes(averageMinutes)],
    [text.day.rating, rating ?? text.common.noValue],
  ] as const

  return (
    <div className="flex flex-wrap items-end gap-x-8 gap-y-4 rounded-2xl bg-surface p-5 shadow-card">
      <dl className="flex flex-1 flex-wrap gap-x-8 gap-y-3">
        {numbers.map(([label, value]) => (
          <div key={label} className="flex flex-col-reverse">
            <dt className="text-sm text-ink-soft">{label}</dt>
            <dd className="text-2xl font-bold tabular-nums">{value}</dd>
          </div>
        ))}
      </dl>
      {free && free.length > 0 && (
        <div className="w-full space-y-1.5 sm:w-52">
          <label htmlFor={id} className="block text-sm font-semibold">
            {text.live.room}
          </label>
          <Select
            id={id}
            placeholder={mine ? undefined : text.live.noRoom}
            options={free.map((room) => ({ value: room.id, label: room.name }))}
            value={mine?.id ?? ''}
            disabled={take.isPending}
            onChange={(event) => event.target.value && take.mutate(event.target.value)}
          />
        </div>
      )}
    </div>
  )
}
