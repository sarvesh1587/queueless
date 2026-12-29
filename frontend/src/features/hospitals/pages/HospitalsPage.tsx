import { useState } from 'react'
import { useNavigate } from 'react-router'
import * as z from 'zod'

import { FormDialog, TextField } from '@/components/form'
import { Empty, Loaded, Page } from '@/components/Page'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { useCurrentUser } from '@/features/auth/currentUser'
import { useSwitchContext } from '@/features/auth/api'
import { api } from '@/lib/api/client'
import { useAction, useGet, useRefresh, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

type Hospital = Schemas['HospitalSummary']

const schema = z.object({ code: z.string().trim().min(1, text.validation.required).max(20, text.validation.tooLong(20)) })

/** Where a patient chooses the hospital they visit. The first page for a new account. */
export function HospitalsPage() {
  const me = useCurrentUser()
  const query = useGet<Hospital[]>('/directory/organizations')
  const [search, setSearch] = useState('')
  const goTo = useGoTo()
  const mine = me.contexts.filter((context) => context.role === 'PATIENT').map((context) => context.organizationId)
  const join = useAction((hospital: Hospital) => api.post('/me/hospitals', { organizationId: hospital.id }), {
    done: text.hospitals.joined,
  })

  return (
    <Page title={text.hospitals.title} body={text.hospitals.body}>
      <div className="max-w-2xl space-y-5">
        <Input
          type="search"
          aria-label={text.hospitals.find}
          placeholder={text.hospitals.find}
          value={search}
          onChange={(event) => setSearch(event.target.value)}
        />
        <Loaded query={query}>
          {(all) => {
            const shown = all.filter(
              ({ id, name }) => !mine.includes(id) && name.toLowerCase().includes(search.trim().toLowerCase()),
            )
            if (shown.length === 0) return <Empty title={text.hospitals.none} />
            return (
              <Card className="py-2">
                <ul className="divide-y divide-line">
                  {shown.map((hospital) => (
                    <li key={hospital.id} className="flex flex-wrap items-center justify-between gap-3 py-4">
                      <p className="text-lg font-bold">{hospital.name}</p>
                      <div className="flex flex-wrap gap-2">
                        <Button
                          size="small"
                          aria-label={`${text.hospitals.join}: ${hospital.name}`}
                          busy={join.isPending && join.variables.id === hospital.id}
                          disabled={join.isPending}
                          onClick={() => join.mutate(hospital, { onSuccess: () => void goTo(hospital.id) })}
                        >
                          {text.hospitals.join}
                        </Button>
                        <FormDialog
                          title={text.hospitals.codeTitle(hospital.name)}
                          body={text.hospitals.codeBody}
                          schema={schema}
                          defaults={{ code: '' }}
                          submitLabel={text.hospitals.link}
                          done={text.hospitals.joined}
                          onSave={async ({ code }) => {
                            await api.post('/me/patient-links', { organizationId: hospital.id, code })
                            await goTo(hospital.id)
                          }}
                          trigger={(open) => (
                            <Button
                              variant="outline"
                              size="small"
                              aria-label={`${text.hospitals.haveCode}: ${hospital.name}`}
                              onClick={open}
                            >
                              {text.hospitals.haveCode}
                            </Button>
                          )}
                        >
                          <TextField name="code" label={text.hospitals.code} autoComplete="off" />
                        </FormDialog>
                      </div>
                    </li>
                  ))}
                </ul>
              </Card>
            )
          }}
        </Loaded>
        <p className="text-sm text-ink-soft">{text.hospitals.staffHint}</p>
      </div>
    </Page>
  )
}

/** Continues as a patient of the hospital just joined. */
function useGoTo() {
  const refresh = useRefresh()
  const navigate = useNavigate()
  const switchContext = useSwitchContext()
  return async (organizationId: string) => {
    const me = await api.get<Schemas['MeResponse']>('/me')
    const joined = me.contexts.find(
      (context) => context.role === 'PATIENT' && context.organizationId === organizationId,
    )
    if (joined && joined.assignmentId !== me.activeAssignmentId) await switchContext.mutateAsync(joined.assignmentId)
    else await refresh(['me'])
    await navigate('/')
  }
}
