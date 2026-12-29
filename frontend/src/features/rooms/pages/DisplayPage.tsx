import { Maximize, WifiOff } from 'lucide-react'
import { useParams } from 'react-router'

import { StatusPage } from '@/components/StatusPage'
import { Skeleton } from '@/components/ui/skeleton'
import { ApiError } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { useLive, useLiveConnection } from '@/lib/live'
import { clock, useNow } from '@/lib/time'
import { cn } from '@/lib/utils'

type Board = Schemas['Board']

/** For a screen on the wall: read from a distance, never touched, and without any name. */
export function DisplayPage() {
  const { key = '' } = useParams()
  const connected = useLiveConnection()
  const board = useGet<Board>(`/public/displays/${encodeURIComponent(key)}`, { every: connected ? 30_000 : 5_000 })
  useLive(board.data ? `/topic/displays.${board.data.branchId}` : null, () => void board.refetch(), key)

  if (board.error instanceof ApiError && board.error.status === 404) {
    return <StatusPage title={text.display.gone} body={text.display.goneBody} action={null} />
  }
  if (!board.data) {
    return (
      <div role="status" aria-label={text.common.loading} className="space-y-6 p-10">
        <Skeleton className="h-16 w-1/2" />
        <Skeleton className="h-80 w-full" />
      </div>
    )
  }
  return <Screen board={board.data} stale={board.isError} />
}

function Screen({ board, stale }: { board: Board; stale: boolean }) {
  const now = useNow(10_000)
  return (
    <main className="on-dark flex min-h-dvh flex-col gap-[2vw] bg-accent p-[2.5vw] text-white">
      <title>{`${board.branchName} | ${text.brand.name}`}</title>
      <header className="flex items-end justify-between gap-6">
        <div>
          <h1 className="font-wide text-[max(1.5rem,2.6vw)] leading-tight font-bold">{board.hospitalName}</h1>
          <p className="text-[max(1rem,1.5vw)] text-accent-soft">{board.branchName}</p>
        </div>
        <div className="flex items-center gap-5">
          <button
            type="button"
            aria-label={text.display.fullScreen}
            className="grid size-11 cursor-pointer place-items-center rounded-lg text-accent-soft hover:bg-accent-hover"
            onClick={() => void document.documentElement.requestFullscreen?.()}
          >
            <Maximize className="size-5" aria-hidden />
          </button>
          <p className="text-[max(1.5rem,3vw)] leading-none font-bold tabular-nums">
            {clock(new Date(now).toISOString(), board.timezone)}
          </p>
        </div>
      </header>
      {stale && (
        <p role="alert" className="flex items-center gap-3 rounded-lg bg-danger px-5 py-3 text-lg font-semibold">
          <WifiOff aria-hidden /> {text.display.offline}
        </p>
      )}
      <div className="grid flex-1 auto-rows-fr grid-cols-[repeat(auto-fit,minmax(min(100%,22rem),1fr))] gap-[1.5vw]">
        {board.lanes.map((lane) => (
          <LaneBoard key={lane.queueId} lane={lane} now={now} />
        ))}
      </div>
      {board.announcements.length > 0 && (
        <div className="space-y-2 rounded-2xl bg-signal px-[2vw] py-[1.2vw] text-[max(1.1rem,1.7vw)] font-bold text-accent">
          {board.announcements.map((message) => (
            <p key={message}>{message}</p>
          ))}
        </div>
      )}
    </main>
  )
}

function LaneBoard({ lane, now }: { lane: Board['lanes'][number]; now: number }) {
  const [first, ...others] = lane.now
  // A fresh call flashes for a short while, to catch the eye of someone who was not looking.
  const fresh = first?.status === 'CALLED' && first.calledAt && now - Date.parse(first.calledAt) < 30_000
  return (
    <section className={cn('flex flex-col rounded-2xl bg-accent-hover p-[1.6vw]', fresh && 'ring-4 ring-signal')}>
      <h2 className="truncate text-[max(1.2rem,1.7vw)] font-bold">{lane.doctorName ?? lane.name}</h2>
      <p className="mt-[1vw] text-[max(0.9rem,1.1vw)] text-accent-soft">
        {lane.status === 'OPEN'
          ? text.display.now
          : lane.status === 'PAUSED'
            ? (lane.pausedReason ?? text.live.pausedBody)
            : text.live.closedBody}
      </p>
      <p
        aria-live="polite"
        className={cn(
          'font-wide text-[clamp(4rem,8vw,11rem)] leading-none font-extrabold tracking-tighter tabular-nums',
          first ? 'text-signal' : 'text-accent-soft',
        )}
      >
        {first?.code ?? (lane.status === 'OPEN' ? '–' : lane.status === 'PAUSED' ? text.live.paused : text.live.closed)}
      </p>
      <p className="mt-2 min-h-[1.5em] text-[max(1.2rem,1.9vw)] font-bold">
        {first && (first.status === 'CALLED' && first.room ? text.display.room(first.room) : first.room)}
      </p>
      {others.length > 0 && (
        <ul className="mt-2 flex flex-wrap gap-x-6 text-[max(1.1rem,1.6vw)] font-bold">
          {others.map((token) => (
            <li key={token.code}>
              <span className="text-signal">{token.code}</span> {token.room}
            </li>
          ))}
        </ul>
      )}
      <div className="mt-auto">
      {lane.recent.length > 0 && (
        <p className="flex gap-5 pt-[1vw] pb-[0.8vw] text-[max(1rem,1.3vw)] tabular-nums">
          <span className="text-accent-soft">{text.display.recent}</span>
          <span className="flex flex-wrap gap-x-5">
            {lane.recent.map((code) => (
              <span key={code}>{code}</span>
            ))}
          </span>
        </p>
      )}
      <div className="flex items-baseline gap-5 border-t border-white/20 pt-[1vw] text-[max(1.1rem,1.6vw)]">
        <span className="text-accent-soft">{text.display.next}</span>
        <span className="flex flex-1 flex-wrap gap-x-5 font-bold tabular-nums">
          {lane.next.map((code) => (
            <span key={code}>{code}</span>
          ))}
        </span>
        <span className="text-[max(0.9rem,1.1vw)] text-accent-soft">{text.display.waiting(lane.waiting)}</span>
      </div>
      </div>
    </section>
  )
}
