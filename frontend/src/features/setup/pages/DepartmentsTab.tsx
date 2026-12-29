import * as z from 'zod'

import { CheckField, FormDialog, TextField } from '@/components/form'
import { Empty, Loaded } from '@/components/Page'
import { Card } from '@/components/ui/card'
import { BranchPicker } from '@/features/auth/BranchPicker'
import { useBranch } from '@/features/auth/session'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

import { AddButton, InUse, RowButton } from '../parts'

type Department = Schemas['DepartmentResponse']
type VisitType = Schemas['ConsultationTypeResponse']

const base = { name: fields.name(), noShowAfterMinutes: fields.whole(5, 240) }
const addSchema = z.object({ ...base, code: fields.code(10) })
const editSchema = z.object({ ...base, active: fields.flag })
const typeFields = { name: fields.name(), durationMinutes: fields.whole(5, 240) }
const addTypeSchema = z.object(typeFields)
const editTypeSchema = z.object({ ...typeFields, active: fields.flag })
const refresh = ['departments', 'consultation-types', 'directory']

export function DepartmentsTab() {
  const branches = useBranch()
  const { branch } = branches
  const query = useGet<Department[]>('/departments')
  const types = useGet<VisitType[]>('/consultation-types')
  if (branches.query.data && !branch) {
    return <Empty title={text.setup.noBranches} body={text.setup.noBranchesBody} />
  }
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <BranchPicker {...branches} />
        <FormDialog
          title={text.setup.addDepartment}
          schema={addSchema}
          defaults={{ name: '', code: '', noShowAfterMinutes: '30' }}
          submitLabel={text.setup.addDepartment}
          onSave={(values) => api.post('/departments', { branchId: branch?.id, ...values })}
          refresh={refresh}
          done={text.setup.saved}
          trigger={(open) => <AddButton label={text.setup.addDepartment} onClick={open} />}
        >
          <TextField name="name" label={text.common.name} />
          <TextField name="code" label={text.setup.code} hint={text.setup.codeHint} />
          <NoShow />
        </FormDialog>
      </div>
      <Loaded query={query}>
        {(all) => {
          const departments = all.filter((department) => department.branchId === branch?.id)
          if (departments.length === 0) return <Empty title={text.setup.noDepartments} />
          return (
            <div className="grid items-start gap-4 lg:grid-cols-2">
              {departments.map((department) => (
                <DepartmentCard
                  key={department.id}
                  department={department}
                  types={types.data?.filter((type) => type.departmentId === department.id) ?? []}
                />
              ))}
            </div>
          )
        }}
      </Loaded>
    </div>
  )
}

const NoShow = () => (
  <TextField name="noShowAfterMinutes" label={text.setup.noShow} hint={text.setup.noShowHint} inputMode="numeric" />
)

function DepartmentCard({ department, types }: { department: Department; types: VisitType[] }) {
  return (
    <Card className="space-y-4">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold">{department.name}</h2>
          <p className="text-sm text-ink-soft">
            {department.code}, {text.setup.noShow.toLowerCase()}: {department.noShowAfterMinutes}
          </p>
        </div>
        <div className="flex items-center gap-2">
          {!department.active && <InUse active={false} />}
          <FormDialog
            title={text.setup.editDepartment}
            schema={editSchema}
            defaults={{
              name: department.name,
              noShowAfterMinutes: String(department.noShowAfterMinutes),
              active: department.active,
            }}
            onSave={(values) => api.patch(`/departments/${department.id}`, { ...values, version: department.version })}
            refresh={refresh}
            done={text.setup.saved}
            trigger={(open) => <RowButton label={text.common.edit} row={department.name} onClick={open} />}
          >
            <TextField name="name" label={text.common.name} />
            <NoShow />
            <CheckField name="active" label={text.common.active} hint={text.common.activeHint} />
          </FormDialog>
        </div>
      </div>
      <section className="space-y-2">
        <h3 className="font-bold">{text.setup.visitTypes}</h3>
        <ul className="divide-y divide-line">
          {types.map((type) => (
            <li key={type.id} className="flex items-center gap-3 py-2">
              <span className="min-w-0 flex-1">
                <span className="font-semibold">{type.name}</span>{' '}
                <span className="text-ink-soft">{text.common.minutes(type.durationMinutes)}</span>
              </span>
              {!type.active && <InUse active={false} />}
              <FormDialog
                title={text.setup.editVisitType}
                schema={editTypeSchema}
                defaults={{ name: type.name, durationMinutes: String(type.durationMinutes), active: type.active }}
                onSave={(values) => api.patch(`/consultation-types/${type.id}`, { ...values, version: type.version })}
                refresh={refresh}
                done={text.setup.saved}
                trigger={(open) => (
                  <RowButton label={text.common.edit} row={`${department.name}, ${type.name}`} onClick={open} />
                )}
              >
                <TypeFields />
                <CheckField name="active" label={text.common.active} hint={text.common.activeHint} />
              </FormDialog>
            </li>
          ))}
        </ul>
        <FormDialog
          title={`${text.setup.addVisitType}: ${department.name}`}
          schema={addTypeSchema}
          defaults={{ name: '', durationMinutes: '15' }}
          submitLabel={text.setup.addVisitType}
          onSave={(values) => api.post('/consultation-types', { departmentId: department.id, ...values })}
          refresh={refresh}
          done={text.setup.saved}
          trigger={(open) => <RowButton label={text.setup.addVisitType} row={department.name} onClick={open} />}
        >
          <TypeFields />
        </FormDialog>
      </section>
    </Card>
  )
}

const TypeFields = () => (
  <>
    <TextField name="name" label={text.common.name} />
    <TextField name="durationMinutes" label={text.setup.duration} inputMode="numeric" />
  </>
)
