import { useState, type FormEvent } from 'react'

import { ConfirmButton } from '@/components/ConfirmButton'
import { Empty, Loaded, Page } from '@/components/Page'
import { Table } from '@/components/Table'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { useCurrentUser } from '@/features/auth/currentUser'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

type Account = Schemas['AccountResponse']

const { platform } = text

export function PeoplePage() {
  const me = useCurrentUser()
  const [wanted, setWanted] = useState('')
  const query = useGet<Account[]>(`/platform/users?email=${encodeURIComponent(wanted)}`, { enabled: wanted !== '' })
  const search = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const email = new FormData(event.currentTarget).get('email')
    setWanted(typeof email === 'string' ? email.trim() : '')
  }
  return (
    <Page title={platform.peopleTitle} body={platform.peopleBody}>
      <form onSubmit={search} className="flex max-w-xl gap-3">
        <Input name="email" type="search" aria-label={platform.findEmail} placeholder={platform.findEmail} />
        <Button type="submit">{text.common.search}</Button>
      </form>
      {wanted && (
        <Loaded query={query} empty={<Empty title={platform.noPeople} />}>
          {(accounts) => (
            <Table
              label={platform.peopleTitle}
              rows={accounts}
              rowKey={(account) => account.id}
              columns={[
                { head: text.common.name, cell: (account) => <strong>{account.fullName}</strong> },
                { head: text.auth.email, cell: (account) => account.email },
                {
                  head: platform.status,
                  cell: (account) =>
                    account.status === 'ACTIVE' ? (
                      <Badge>{platform.statuses.ACTIVE}</Badge>
                    ) : (
                      <Badge tone="danger">{platform.disabled}</Badge>
                    ),
                },
                { head: '', end: true, cell: (account) =>
                    account.id !== me.id && (
                      <div className="flex flex-wrap justify-end gap-2">
                        {account.twoFactor && <ResetTwoFactorButton account={account} />}
                        <BlockButton account={account} />
                      </div>
                    ) },
              ]}
            />
          )}
        </Loaded>
      )}
    </Page>
  )
}

function ResetTwoFactorButton({ account }: { account: Account }) {
  return (
    <ConfirmButton
      label={platform.resetTwoFactor}
      name={`${platform.resetTwoFactor}: ${account.fullName}`}
      title={platform.resetTwoFactorTitle(account.fullName)}
      body={platform.resetTwoFactorBody}
      run={() => api.delete(`/platform/users/${account.id}/two-factor`)}
      refresh={['platform']}
      done={platform.changed}
    />
  )
}

function BlockButton({ account }: { account: Account }) {
  const active = account.status === 'ACTIVE'
  const label = active ? platform.disable : platform.enable
  return (
    <ConfirmButton
      label={label}
      name={`${label}: ${account.fullName}`}
      title={active ? platform.disableTitle(account.fullName) : platform.enableTitle(account.fullName)}
      body={active ? platform.disableBody : undefined}
      run={() => api.patch(`/platform/users/${account.id}/status`, { status: active ? 'DISABLED' : 'ACTIVE' })}
      refresh={['platform']}
      done={platform.changed}
    />
  )
}
