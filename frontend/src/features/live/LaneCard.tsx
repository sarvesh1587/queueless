import { EllipsisVertical, Pause, RotateCcw, SkipForward } from 'lucide-react'
import { useState } from 'react'
import { toast } from 'sonner'

import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { api } from '@/lib/api/client'
import { useAction, useOnce, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'
import { clock, minutesSince } from '@/lib/time'
import { cn } from '@/lib/utils'

import { DoctorChoice, useNeedsDoctor } from './DoctorChoice'
import { TokenMenu, useTokenAction } from './TokenMenu'
import type { QueueEntry, Snapshot, TokenAction } from './useLiveQueues'

interface LaneCardProps {
  queue: Snapshot
  timeZone: string
  now: number
  /** Lower-case text to look for in codes and names. */
  find?: string
}

/** One queue: who is being seen, the one next step, and the people waiting in calling order. */
export function LaneCard({ queue, timeZone, now, find = '' }: LaneCardProps) {
  const being = queue.tokens.filter((token) => token.status === 'CALLED' || token.status === 'IN_SERVICE')
  // A doctor's own patient comes first, then whoever is on the way to the room.
  const focus =
    being.find((token) => token.actions.includes('START') || token.actions.includes('COMPLETE')) ??
    being.find((token) => token.status === 'CALLED') ??
    being[0]
  const waiting = queue.tokens.filter((token) => token.status === 'WAITING')
  const aside = queue.tokens.filter((token) => token.status === 'ON_HOLD' || token.status === 'SKIPPED')
  const matches = (token: QueueEntry) => `${token.code} ${token.patientName}`.toLowerCase().includes(find)
  const open = queue.status === 'OPEN'

  return (
    <section
      aria-label={queue.doctorName ?? queue.name}
      className="flex min-w-0 flex-col overflow-hidden rounded-2xl bg-surface shadow-card"
    >
      <LaneHead queue={queue} focus={focus} timeZone={timeZone} />
      {being.length > 1 && (
        <ul className="divide-y divide-line border-b border-line px-5">
          {being
            .filter((token) => token !== focus)
            .map((token) => (
              <li key={token.id} className="flex items-center gap-3 py-1.5">
                <span className="w-16 shrink-0 text-xl font-bold tabular-nums">{token.code}</span>
                <span className="min-w-0 flex-1 truncate text-sm">
                  {token.patientName}
                  <span className="text-ink-soft"> {[token.doctorName, token.room].filter(Boolean).join(', ')}</span>
                </span>
                <TokenMenu token={token} queue={queue} timeZone={timeZone} />
              </li>
            ))}
        </ul>
      )}
      {queue.canCall && open && <NextStep queue={queue} focus={focus} next={waiting[0]} />}
      {waiting.length === 0 ? (
        <p className="px-5 pb-5 text-ink-soft first:pt-5">{text.live.nobodyWaits}</p>
      ) : (
        <ul className="divide-y divide-line border-t border-line px-5">
          {waiting.filter(matches).map((token) => (
            <WaitingRow key={token.id} token={token} queue={queue} timeZone={timeZone} now={now} />
          ))}
        </ul>
      )}
      {aside.length > 0 && (
        <details className="border-t border-line px-5" open={find !== '' && aside.some(matches)}>
          <summary className="cursor-pointer py-3 text-sm font-semibold">{text.live.asideToggle(aside.length)}</summary>
          <ul className="divide-y divide-line">
            {aside.filter(matches).map((token) => (
              <li key={token.id} className="flex items-center gap-3 py-1.5">
                <span className="w-16 shrink-0 text-lg font-bold tabular-nums">{token.code}</span>
                <span className="min-w-0 flex-1 truncate">{token.patientName}</span>
                <span className="text-sm font-semibold text-ink-soft">{text.tokenStatus[token.status]}</span>
                <TokenMenu token={token} queue={queue} timeZone={timeZone} />
              </li>
            ))}
          </ul>
        </details>
      )}
      <p className="mt-auto border-t border-line px-5 py-3 text-sm text-ink-soft">
        {text.live.counts(queue.served, queue.missed)}
      </p>
    </section>
  )
}

function LaneHead({ queue, focus, timeZone }: { queue: Snapshot; focus?: QueueEntry; timeZone: string }) {
  const open = queue.status === 'OPEN'
  // Someone already in the room stays on the card while the queue is paused.
  const plum = open || focus !== undefined
  const place = [queue.doctorName ? queue.departmentName : queue.name, focus?.room].filter(Boolean).join(', ')
  return (
    <div className={cn('p-5 pb-6', plum ? 'on-dark bg-accent text-white' : 'bg-accent-soft/60')}>
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <h2 className="truncate text-lg font-bold">{queue.doctorName ?? queue.departmentName}</h2>
          <p className={cn('truncate text-sm', plum ? 'text-accent-soft' : 'text-ink-soft')}>{place}</p>
        </div>
        <QueueMenu queue={queue} plum={plum} />
      </div>
      <p
        className={cn(
          'font-wide mt-5 mb-2.5 text-6xl leading-none font-extrabold tracking-tight tabular-nums',
          focus && 'text-signal',
        )}
      >
        {focus?.code ?? (open ? text.live.nobody : queue.status === 'PAUSED' ? text.live.paused : text.live.closed)}
      </p>
      <p className="truncate font-medium">
        {focus
          ? focus.patientName
          : open
            ? text.live.nobodyBody
            : queue.status === 'PAUSED'
              ? (queue.pausedReason ?? text.live.pausedBody)
              : text.live.closedBody}
      </p>
      <p className={cn('min-h-5 truncate text-sm', plum ? 'text-accent-soft' : 'text-ink-soft')}>
        {focus?.status === 'IN_SERVICE' && focus.startedAt && text.live.withDoctorSince(clock(focus.startedAt, timeZone))}
        {focus?.status === 'CALLED' && focus.calledAt && text.live.calledAt(clock(focus.calledAt, timeZone))}
        {focus && !open && ` (${text.live.pausedBody})`}
      </p>
    </div>
  )
}

function QueueMenu({ queue, plum }: { queue: Snapshot; plum: boolean }) {
  const [asking, setAsking] = useState<'pause' | 'close' | null>(null)
  const change = useAction(
    ({ action, reason }: { action: string; reason?: string }) =>
      api.post(`/queues/${queue.queueId}/${action}`, action === 'pause' ? { reason } : undefined),
    { refresh: ['queues'] },
  )
  if (queue.status === 'CLOSED' || (!queue.canPause && !queue.canClose)) return null
  return (
    <>
      <DropdownMenu>
        <DropdownMenuTrigger
          aria-label={text.live.menu(queue.name)}
          className={cn(
            '-mt-2 -mr-2 grid size-11 shrink-0 cursor-pointer place-items-center rounded-lg',
            plum ? 'hover:bg-accent-hover' : 'hover:bg-accent-soft',
          )}
        >
          <EllipsisVertical className="size-5" aria-hidden />
        </DropdownMenuTrigger>
        <DropdownMenuContent>
          {queue.canPause &&
            (queue.status === 'PAUSED' ? (
              <DropdownMenuItem onSelect={() => change.mutate({ action: 'resume' })}>{text.live.resume}</DropdownMenuItem>
            ) : (
              <DropdownMenuItem onSelect={() => setAsking('pause')}>{text.live.pause}</DropdownMenuItem>
            ))}
          {queue.canClose && (
            <DropdownMenuItem onSelect={() => setAsking('close')}>{text.live.close}</DropdownMenuItem>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
      {asking && (
        <ConfirmDialog
          title={asking === 'pause' ? text.live.pauseTitle : text.live.closeTitle}
          body={asking === 'pause' ? text.live.pauseBody : text.live.closeBody}
          confirmLabel={asking === 'pause' ? text.live.pause : text.live.close}
          withReason={asking === 'pause'}
          busy={change.isPending}
          onConfirm={(reason) => change.mutate({ action: asking, reason }, { onSettled: () => setAsking(null) })}
          onClose={() => setAsking(null)}
        />
      )}
    </>
  )
}

const quick: { action: TokenAction; path: string; icon: typeof Pause }[] = [
  { action: 'RECALL', path: 'recall', icon: RotateCcw },
  { action: 'HOLD', path: 'hold', icon: Pause },
  { action: 'SKIP', path: 'skip', icon: SkipForward },
]

function NextStep({ queue, focus, next }: { queue: Snapshot; focus?: QueueEntry; next?: QueueEntry }) {
  const [choosing, setChoosing] = useState(false)
  const needsDoctor = useNeedsDoctor(queue)
  const once = useOnce()
  const act = useTokenAction()
  const callNext = (body: object) => once<Schemas['TokenResponse']>(`/queues/${queue.queueId}/call-next`, body)
  const call = useAction(async () => toast.success(text.live.called((await callNext({})).code)), {
    refresh: ['queues', 'doctors'],
  })
  const step = focus?.actions.includes('START') ? 'START' : focus?.actions.includes('COMPLETE') ? 'COMPLETE' : null
  const onTheWay = !needsDoctor && focus?.status === 'CALLED'

  return (
    <div className="flex gap-2 p-4">
      {step && focus ? (
        <Button
          variant="signal"
          className="flex-1 font-bold"
          busy={act.isPending}
          onClick={() => act.mutate({ token: focus, action: step.toLowerCase() })}
        >
          {step === 'START' ? text.live.start(focus.code) : text.live.complete(focus.code)}
        </Button>
      ) : (
        <Button
          variant={next && !onTheWay ? 'signal' : 'outline'}
          className="min-w-0 flex-1 font-bold"
          disabled={!next || onTheWay}
          busy={call.isPending}
          onClick={() => (needsDoctor ? setChoosing(true) : call.mutate())}
        >
          {onTheWay && focus ? text.live.callWait(focus.code) : next ? text.live.call(next.code) : text.live.callNobody}
        </Button>
      )}
      {focus &&
        quick
          .filter(({ action }) => focus.actions.includes(action))
          .map(({ action, path, icon: Icon }) => (
            <Button
              key={action}
              variant="outline"
              className="w-12 px-0"
              aria-label={`${text.live.actions[action]}: ${focus.code}`}
              title={text.live.actions[action]}
              disabled={act.isPending}
              onClick={() => act.mutate({ token: focus, action: path, body: action === 'HOLD' ? {} : undefined })}
            >
              <Icon aria-hidden />
            </Button>
          ))}
      {choosing && (
        <DoctorChoice
          queue={queue}
          title={text.live.chooseDoctor}
          onChoose={callNext}
          onClose={() => setChoosing(false)}
        />
      )}
    </div>
  )
}

function WaitingRow({ token, queue, timeZone, now }: { token: QueueEntry; queue: Snapshot; timeZone: string; now: number }) {
  const waited = minutesSince(token.waitingSince, now)
  const range = token.estimatedWait
  const left = range ? ((range.fromMinutes ?? 0) + (range.toMinutes ?? 0)) / 2 : null
  const urgent = token.urgency !== 'ROUTINE'
  return (
    <li className="flex items-center gap-1 py-2 pr-0">
      <span className="w-16 shrink-0 text-xl font-bold tabular-nums">{token.code}</span>
      <div className="min-w-0 flex-1 space-y-1.5">
        <p className="flex items-baseline gap-3">
          <span className="min-w-0 flex-1 truncate font-medium">{token.patientName}</span>
          <span className="shrink-0 text-sm text-ink-soft" title={text.live.waitedLong(waited)}>
            {text.live.waited(waited)}
          </span>
        </p>
        <p className="flex items-center gap-3">
          {/* How much of this person's whole wait is behind them. */}
          <span aria-hidden className="h-1.5 flex-1 rounded-full bg-accent-tint">
            {left !== null && (
              <span
                className={cn('block h-full rounded-full', urgent ? 'bg-chart-2' : 'bg-chart-1')}
                style={{ width: `${Math.round((100 * waited) / Math.max(1, waited + left))}%` }}
              />
            )}
          </span>
          <span className={cn('text-sm font-semibold', urgent ? 'text-urgent' : 'text-ink-soft')}>
            {urgent ? text.urgency[token.urgency] : text.lane[token.lane]}
          </span>
        </p>
      </div>
      <TokenMenu token={token} queue={queue} timeZone={timeZone} />
    </li>
  )
}
