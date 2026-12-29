import { useFormContext, useWatch } from 'react-hook-form'
import * as z from 'zod'

import { ConfirmButton } from '@/components/ConfirmButton'
import { CheckField, FormDialog, SelectField, TextField } from '@/components/form'
import { Empty, Loaded, Page } from '@/components/Page'
import { Table } from '@/components/Table'
import { useCurrentUser } from '@/features/auth/currentUser'
import { useBranch, useMay, type Branch } from '@/features/auth/session'
import { AddButton, RowButton } from '@/features/setup/parts'
import { api } from '@/lib/api/client'
import { useAction, useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

type Member = Schemas['StaffResponse']

const schema = z.object({
  fullName: fields.name(),
  email: fields.email,
  phone: fields.phone,
  role: fields.choice,
  branchId: fields.optionalChoice,
  canSetUrgency: fields.flag,
})

export function StaffPage() {
  const me = useCurrentUser()
  // A branch manager looks after the reception of their branch. Everyone else is up to the hospital admin.
  const all = useMay()('HOSPITAL_SETUP')
  const query = useGet<Member[]>('/staff')
  const { branches } = useBranch()
  const roles = all ? (['RECEPTIONIST', 'BRANCH_MANAGER', 'HOSPITAL_ADMIN'] as const) : (['RECEPTIONIST'] as const)

  return (
    <Page
      title={text.staff.title}
      body={text.staff.body}
      actions={
        <FormDialog
          title={text.staff.add}
          body={text.staff.addBody}
          schema={schema}
          defaults={{
            fullName: '',
            email: '',
            phone: '',
            role: 'RECEPTIONIST',
            branchId: branches[0]?.id ?? '',
            canSetUrgency: false,
          }}
          submitLabel={text.staff.add}
          onSave={(values) => api.post('/staff', values)}
          refresh={['staff']}
          done={text.staff.added}
          trigger={(open) => <AddButton label={text.staff.add} onClick={open} />}
        >
          <TextField name="fullName" label={text.auth.fullName} />
          <TextField name="email" label={text.auth.email} type="email" />
          <TextField name="phone" label={text.auth.phone} hint={text.auth.phoneHint} type="tel" />
          <SelectField
            name="role"
            label={text.staff.role}
            options={roles.map((role) => ({ value: role, label: text.roles[role] }))}
          />
          <PlaceFields branches={branches} />
        </FormDialog>
      }
    >
      <Loaded query={query} empty={<Empty title={text.staff.none} />}>
        {(members) => (
          <Table
            label={text.staff.title}
            rows={members}
            rowKey={(member) => member.id}
            columns={[
              {
                head: text.common.name,
                cell: (member) => (
                  <>
                    <strong className="block">{member.fullName}</strong>
                    <span className="text-sm text-ink-soft">{member.email}</span>
                  </>
                ),
              },
              { head: text.staff.role, cell: (member) => text.roles[member.role] },
              { head: text.common.branch, cell: (member) => member.branchName ?? text.common.allBranches },
              {
                head: '',
                end: true,
                cell: (member) => {
                  const mine = member.userId === me.id
                  const manages = all || member.role === 'RECEPTIONIST'
                  return !mine && manages && member.role !== 'DOCTOR' && <MemberButtons member={member} />
                },
              },
            ]}
          />
        )}
      </Loaded>
    </Page>
  )
}

/** A hospital admin works in all branches, so no branch is asked for. */
function PlaceFields({ branches }: { branches: Branch[] }) {
  const { control } = useFormContext()
  const role = useWatch({ control, name: 'role' }) as string
  if (role === 'HOSPITAL_ADMIN') return null
  return (
    <>
      <SelectField
        name="branchId"
        label={text.common.branch}
        options={branches.map((branch) => ({ value: branch.id, label: branch.name }))}
      />
      <CheckField name="canSetUrgency" label={text.staff.urgency} hint={text.staff.urgencyHint} />
    </>
  )
}

function MemberButtons({ member }: { member: Member }) {
  const invite = useAction(() => api.post(`/staff/${member.id}/invite`), { done: text.staff.invited })
  const urgency = useAction(() => api.patch(`/staff/${member.id}`, { canSetUrgency: !member.canSetUrgency }), {
    refresh: ['staff'],
    done: text.staff.changed,
  })
  return (
    <div className="flex justify-end gap-2">
      {member.role !== 'HOSPITAL_ADMIN' && (
        <RowButton
          label={member.canSetUrgency ? text.staff.disallow : text.staff.allow}
          row={member.fullName}
          onClick={() => urgency.mutate()}
        />
      )}
      <RowButton label={text.staff.invite} row={member.fullName} onClick={() => invite.mutate()} />
      <ConfirmButton
        label={text.common.remove}
        name={`${text.common.remove}: ${member.fullName}`}
        title={text.staff.removeTitle(member.fullName)}
        body={text.staff.removeBody}
        run={() => api.delete(`/staff/${member.id}`)}
        refresh={['staff']}
        done={text.staff.removed}
      />
    </div>
  )
}
