import { QRCodeSVG } from 'qrcode.react'
import { useState } from 'react'
import * as z from 'zod'

import { Form, FormDialog, TextField } from '@/components/form'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Dialog } from '@/components/ui/dialog'
import { useCurrentUser } from '@/features/auth/currentUser'
import { api } from '@/lib/api/client'
import { useGet, useRefresh, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

const { twoFactor } = text

const password = z.string().min(1, text.validation.required)
const code = z.string().trim().min(1, text.validation.required)
const passwordSchema = z.object({ password })
const codeSchema = z.object({ code })
const turnOffSchema = z.object({ password, code })

/** The state is part of the account, and the number of codes left is read on its own. */
const CHANGED = ['me', 'my-two-factor'] as const

const codeInput = { autoComplete: 'one-time-code', inputMode: 'numeric', autoFocus: true } as const

export function TwoFactorCard() {
  const me = useCurrentUser()
  return (
    <Card className="space-y-4">
      <div className="space-y-1">
        <div className="flex flex-wrap items-center gap-3">
          <h2 className="font-wide text-xl font-bold">{twoFactor.title}</h2>
          <Badge tone={me.twoFactor ? 'strong' : 'plain'}>{me.twoFactor ? twoFactor.on : twoFactor.off}</Badge>
        </div>
        <p className="text-ink-soft">{twoFactor.body}</p>
      </div>
      {me.twoFactor ? <TurnOff /> : <TurnOn blocked={!me.emailVerified} />}
    </Card>
  )
}

function TurnOff() {
  const state = useGet<Schemas['TwoFactorState']>('/me/two-factor')
  return (
    <div className="flex flex-wrap items-center justify-between gap-3">
      <p>{state.data && twoFactor.codesLeft(state.data.recoveryCodesLeft)}</p>
      <FormDialog
        title={twoFactor.turnOffTitle}
        body={twoFactor.turnOffBody}
        submitLabel={twoFactor.turnOff}
        schema={turnOffSchema}
        defaults={{ password: '', code: '' }}
        onSave={(values) => api.post('/me/two-factor/turn-off', values)}
        refresh={CHANGED}
        done={twoFactor.turnedOff}
        trigger={(open) => (
          <Button variant="outline" size="small" onClick={open}>
            {twoFactor.turnOff}
          </Button>
        )}
      >
        <TextField name="password" label={text.auth.password} type="password" autoComplete="current-password" />
        <TextField name="code" label={twoFactor.code} hint={twoFactor.codeHint} autoComplete="one-time-code" />
      </FormDialog>
    </div>
  )
}

/** Password, then the QR code, then the recovery codes. */
function TurnOn({ blocked }: { blocked: boolean }) {
  const [open, setOpen] = useState(false)
  const [setup, setSetup] = useState<Schemas['TwoFactorSetup']>()
  const [recovery, setRecovery] = useState<string[]>()
  const refresh = useRefresh()

  const close = () => {
    setOpen(false)
    setSetup(undefined)
    // Only now, because the account then counts as protected and this dialog goes away.
    if (recovery) void refresh(CHANGED)
    setRecovery(undefined)
  }
  const [title, body] = recovery
    ? [twoFactor.recoveryTitle, twoFactor.recoveryBody]
    : setup
      ? [twoFactor.scanTitle, twoFactor.scanBody]
      : [twoFactor.turnOn, twoFactor.passwordBody]

  return (
    <>
      {blocked && <p className="text-sm text-ink-soft">{twoFactor.confirmEmailFirst}</p>}
      <Button disabled={blocked} onClick={() => setOpen(true)}>
        {twoFactor.turnOn}
      </Button>
      <Dialog open={open} onOpenChange={(next) => !next && close()} title={title} body={body}>
        {recovery ? (
          <div className="space-y-5">
            <ul className="grid grid-cols-1 gap-x-6 gap-y-1.5 rounded-lg bg-accent-tint p-4 font-mono sm:grid-cols-2">
              {recovery.map((each) => (
                <li key={each}>{each}</li>
              ))}
            </ul>
            <Button onClick={close}>{twoFactor.saved}</Button>
          </div>
        ) : setup ? (
          <Form
            key="code"
            schema={codeSchema}
            defaults={{ code: '' }}
            submitLabel={twoFactor.confirm}
            onSave={async (values) => {
              const answer = await api.post<Schemas['RecoveryCodes']>('/me/two-factor/confirm', values)
              setRecovery(answer.recoveryCodes)
            }}
          >
            <div className="flex flex-wrap items-center gap-5">
              {/* Drawn in the browser. The secret must never go to an outside QR code service. */}
              <QRCodeSVG value={setup.uri} size={168} marginSize={2} title={twoFactor.qrCode} />
              <div className="min-w-0 flex-1 basis-48 space-y-1 text-sm">
                <p className="text-ink-soft">{twoFactor.typeInstead}</p>
                <p className="font-mono text-base break-words">{setup.secret.replace(/(.{4})(?!$)/g, '$1 ')}</p>
              </div>
            </div>
            <TextField name="code" label={twoFactor.code} {...codeInput} />
          </Form>
        ) : (
          <Form
            key="password"
            schema={passwordSchema}
            defaults={{ password: '' }}
            submitLabel={text.common.continue}
            onSave={async (values) => setSetup(await api.post<Schemas['TwoFactorSetup']>('/me/two-factor/setup', values))}
          >
            <TextField name="password" label={text.auth.password} type="password" autoComplete="current-password" />
          </Form>
        )}
      </Dialog>
    </>
  )
}
