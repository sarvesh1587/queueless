import { ConfirmButton } from '@/components/ConfirmButton'
import { api } from '@/lib/api/client'
import { text } from '@/lib/i18n/en'
import { clock } from '@/lib/time'
import { cn } from '@/lib/utils'

import type { MyToken } from './useMyTokens'

const home = text.patientHome

export function TokenCard({ token }: { token: MyToken }) {
  const { status, estimatedWait: wait } = token
  const mayLeave = status === 'WAITING' || status === 'ON_HOLD' || status === 'SKIPPED'
  return (
    <article className="overflow-hidden rounded-2xl bg-surface shadow-card" aria-label={`${home.yourToken} ${token.code}`}>
      <div className="on-dark bg-accent p-6 text-white">
        <p className="text-lg font-bold">{home.yourToken}</p>
        <p className="text-accent-soft">
          {[token.doctorName ?? token.queueName, token.room, token.branchName].filter(Boolean).join(', ')}
        </p>
        <p className="font-wide my-6 text-[clamp(4.5rem,22vw,7rem)] leading-none font-extrabold tracking-tighter text-signal tabular-nums">
          {token.code}
        </p>
        {/* Read out when it changes, because this is the news a patient waits for. */}
        <div aria-live="polite">
          {status === 'WAITING' ? (
            <div className="flex flex-wrap gap-x-9 gap-y-4">
              {token.peopleAhead !== undefined && (
                <Fact value={String(token.peopleAhead)} label={home.ahead} />
              )}
              {wait ? (
                <Fact value={text.live.range(wait.fromMinutes ?? 0, wait.toMinutes ?? 0)} label={home.estimated} />
              ) : (
                <p className="max-w-60 self-end text-accent-soft">{home.noEstimate}</p>
              )}
            </div>
          ) : (
            <Message token={token} />
          )}
        </div>
      </div>
      {token.queueStatus === 'PAUSED' && (
        <p className="bg-accent-soft/60 px-6 py-3 font-semibold">
          {home.pausedNow}
          {token.pausedReason && `: ${token.pausedReason}`}
        </p>
      )}
      <div className="space-y-4 p-6">
        {token.line.length > 0 && (
          <section className="space-y-2">
            <h3 className="font-bold">{home.line}</h3>
            <ol className="space-y-1">
              {token.line.map((place) => (
                <li
                  key={place.code}
                  className={cn(
                    'flex items-center justify-between gap-4 rounded-lg px-3 py-2',
                    place.you && 'bg-signal/30 font-bold',
                  )}
                >
                  <span className="text-lg font-semibold tabular-nums">{place.code}</span>
                  <span className={cn('text-sm', place.you ? 'font-bold' : 'text-ink-soft')}>
                    {place.you ? home.you : text.tokenStatus[place.status]}
                  </span>
                </li>
              ))}
            </ol>
          </section>
        )}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <p className="text-sm text-ink-soft">{home.updated(clock(token.calculatedAt))}</p>
          {mayLeave && (
            <ConfirmButton
              label={home.leave}
              title={home.leaveTitle}
              body={home.leaveBody}
              run={() => api.post(`/me/tokens/${token.id}/leave`)}
              refresh={['my-tokens', 'my-queues']}
              done={home.left}
            />
          )}
        </div>
      </div>
    </article>
  )
}

function Fact({ value, label }: { value: string; label: string }) {
  return (
    <p>
      <span className="block text-3xl leading-tight font-bold tabular-nums">{value}</span>
      <span className="text-sm text-accent-soft">{label}</span>
    </p>
  )
}

function Message({ token }: { token: MyToken }) {
  if (token.status === 'CALLED') {
    return (
      <>
        <p className="text-3xl font-bold">{home.called}</p>
        <p className="mt-1 text-lg">{token.room ? home.goTo(token.room) : home.goToDesk}</p>
      </>
    )
  }
  if (token.status === 'IN_SERVICE') return <p className="text-2xl font-bold">{home.inService}</p>
  if (token.status === 'SKIPPED') return <p className="text-lg font-semibold">{home.skipped}</p>
  return <p className="text-lg font-semibold">{token.lane === 'REMOTE' ? home.onHoldRemote : home.onHold}</p>
}
