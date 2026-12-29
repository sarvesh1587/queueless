import { EllipsisVertical } from 'lucide-react'
import { useState } from 'react'
import * as z from 'zod'

import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Form, SelectField, TextField } from '@/components/form'
import { Loaded } from '@/components/Page'
import { Dialog } from '@/components/ui/dialog'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { api } from '@/lib/api/client'
import { useAction, useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'
import { clock } from '@/lib/time'

import { DoctorChoice } from './DoctorChoice'
import type { QueueEntry, Snapshot, TokenAction } from './useLiveQueues'

/** What each action is called in the address. The rest need an answer first. */
const direct: Partial<Record<TokenAction, string>> = {
  RECALL: 'recall',
  SKIP: 'skip',
  RELEASE: 'release',
  NO_SHOW: 'no-show',
  START: 'start',
  COMPLETE: 'complete',
}

export function useTokenAction() {
  return useAction(
    ({ token, action, body }: { token: QueueEntry; action: string; body?: unknown }) =>
      api.post(`/tokens/${token.id}/${action}`, body),
    { refresh: ['queues', 'doctors'] },
  )
}

interface TokenMenuProps {
  token: QueueEntry
  queue: Snapshot
  timeZone: string
}

export function TokenMenu({ token, queue, timeZone }: TokenMenuProps) {
  const [open, setOpen] = useState<TokenAction | 'HISTORY' | null>(null)
  const act = useTokenAction()
  const close = () => setOpen(null)
  const name = `${token.code}, ${token.patientName}`
  const send = (action: string, body?: unknown) => act.mutate({ token, action, body }, { onSettled: close })

  return (
    <>
      <DropdownMenu>
        <DropdownMenuTrigger
          aria-label={text.live.menu(name)}
          className="grid size-11 shrink-0 cursor-pointer place-items-center rounded-lg hover:bg-accent-tint"
        >
          <EllipsisVertical className="size-5" aria-hidden />
        </DropdownMenuTrigger>
        <DropdownMenuContent>
          {token.actions.map((action) => {
            const path = direct[action]
            return (
              <DropdownMenuItem key={action} onSelect={() => (path ? send(path) : setOpen(action))}>
                {text.live.actions[action]}
              </DropdownMenuItem>
            )
          })}
          {token.actions.length > 0 && <DropdownMenuSeparator />}
          <DropdownMenuItem onSelect={() => setOpen('HISTORY')}>{text.live.history}</DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>

      {(open === 'HOLD' || open === 'CANCEL') && (
        <ConfirmDialog
          title={`${text.live.actions[open]}: ${name}`}
          confirmLabel={text.live.actions[open]}
          withReason
          busy={act.isPending}
          onConfirm={(reason) => send(open === 'HOLD' ? 'hold' : 'cancel', { reason })}
          onClose={close}
        />
      )}
      {open === 'CALL' && (
        <DoctorChoice
          queue={queue}
          title={`${text.live.actions.CALL}: ${name}`}
          withReason
          onChoose={(body) => api.post(`/tokens/${token.id}/call`, body)}
          onClose={close}
        />
      )}
      {open === 'SET_URGENCY' && <UrgencyDialog token={token} name={name} onClose={close} />}
      {open === 'REASSIGN' && <MoveDialog token={token} queue={queue} name={name} onClose={close} />}
      {open === 'HISTORY' && <HistoryDialog token={token} timeZone={timeZone} onClose={close} />}
    </>
  )
}

interface TokenDialogProps {
  token: QueueEntry
  name: string
  onClose: () => void
}

export const urgencyOptions = Object.entries(text.urgency).map(([value, label]) => ({ value, label }))

const urgencySchema = z.object({ urgency: fields.choice, reason: fields.optional(200) })

function UrgencyDialog({ token, name, onClose }: TokenDialogProps) {
  return (
    <Dialog
      open
      onOpenChange={onClose}
      title={`${text.live.actions.SET_URGENCY}: ${name}`}
      body={text.live.urgencyHint}
    >
      <Form
        schema={urgencySchema}
        defaults={{ urgency: token.urgency, reason: '' }}
        submitLabel={text.live.saveUrgency}
        onSave={(values) => api.post(`/tokens/${token.id}/urgency`, values)}
        refresh={['queues']}
        onDone={onClose}
      >
        <SelectField name="urgency" label={text.live.urgency} options={urgencyOptions} />
        <TextField name="reason" label={text.common.reason} />
      </Form>
    </Dialog>
  )
}

const moveSchema = z.object({ queueId: fields.choice, reason: fields.optional(200) })

function MoveDialog({ token, queue, name, onClose }: TokenDialogProps & { queue: Snapshot }) {
  const queues = useGet<Schemas['QueueResponse'][]>('/queues')
  const others = queues.data?.filter((q) => q.active && q.branchId === queue.branchId && q.id !== queue.queueId) ?? []
  return (
    <Dialog open onOpenChange={onClose} title={`${text.live.actions.REASSIGN}: ${name}`}>
      <Form
        schema={moveSchema}
        defaults={{ queueId: '', reason: '' }}
        submitLabel={text.live.actions.REASSIGN}
        onSave={(values) => api.post(`/tokens/${token.id}/reassign`, values)}
        refresh={['queues']}
        onDone={onClose}
      >
        <SelectField
          name="queueId"
          label={text.live.moveTo}
          placeholder={text.validation.choose}
          options={others.map((q) => ({ value: q.id, label: q.name }))}
        />
        <TextField name="reason" label={text.common.reason} />
      </Form>
    </Dialog>
  )
}

function HistoryDialog({ token, timeZone, onClose }: Omit<TokenDialogProps, 'name'> & { timeZone: string }) {
  const history = useGet<Schemas['TokenHistoryResponse'][]>(`/tokens/${token.id}/history`)
  return (
    <Dialog open onOpenChange={onClose} title={text.live.historyOf(token.code)} body={token.patientName}>
      <Loaded query={history}>
        {(events) => (
          <ol className="space-y-4 border-l-2 border-accent-soft pl-4">
            {events.map((event) => (
              <li key={`${event.at} ${event.type}`}>
                <p className="font-semibold">{text.tokenEvent[event.type] ?? event.type}</p>
                <p className="text-sm text-ink-soft">
                  {clock(event.at, timeZone)}
                  {event.actor && ` ${text.live.by(event.actor)}`}
                </p>
                {event.reason && <p className="text-sm">{text.callReason[event.reason] ?? event.reason}</p>}
              </li>
            ))}
          </ol>
        )}
      </Loaded>
    </Dialog>
  )
}
