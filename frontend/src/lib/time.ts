import { useEffect, useState } from 'react'

const locale = 'en-IN'

/** Times are shown in the hospital's time zone, whatever the reader's device uses. */
export function clock(at: string, timeZone?: string) {
  return new Intl.DateTimeFormat(locale, { hour: 'numeric', minute: '2-digit', timeZone }).format(new Date(at))
}

export function dayOf(at: string, timeZone?: string) {
  return new Intl.DateTimeFormat(locale, { weekday: 'short', day: 'numeric', month: 'short', timeZone }).format(
    new Date(at),
  )
}

export const dayAndClock = (at: string, timeZone?: string) => `${dayOf(at, timeZone)}, ${clock(at, timeZone)}`

/** A plain calendar date such as 2027-01-31, which has no time zone. */
export const plainDay = (date: string) => dayOf(`${date}T00:00:00Z`, 'UTC')

/** Today's date somewhere, as yyyy-mm-dd. */
export function today(timeZone?: string, now = new Date()) {
  return new Intl.DateTimeFormat('en-CA', { timeZone }).format(now)
}

export function addDays(date: string, days: number) {
  const day = new Date(`${date}T00:00:00Z`)
  day.setUTCDate(day.getUTCDate() + days)
  return day.toISOString().slice(0, 10)
}

export const minutesSince = (at: string, now: number) => Math.max(0, Math.floor((now - Date.parse(at)) / 60_000))

/** The instant at which a wall clock in the zone shows this date and time. */
export function instantOf(date: string, time: string, timeZone: string) {
  const wanted = Date.parse(`${date}T${time}:00Z`)
  const shownAt = (instant: number) => {
    const parts = new Intl.DateTimeFormat('en-CA', {
      timeZone,
      hourCycle: 'h23',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    }).formatToParts(instant)
    const part = (type: string) => parts.find((entry) => entry.type === type)?.value ?? ''
    return Date.parse(`${part('year')}-${part('month')}-${part('day')}T${part('hour')}:${part('minute')}:00Z`)
  }
  const first = wanted - (shownAt(wanted) - wanted)
  // Once more, for the days on which clocks change.
  return new Date(first - (shownAt(first) - wanted)).toISOString()
}

/** Ticks so that "9 min" does not stand still. */
export function useNow(every = 15_000) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), every)
    return () => clearInterval(timer)
  }, [every])
  return now
}
