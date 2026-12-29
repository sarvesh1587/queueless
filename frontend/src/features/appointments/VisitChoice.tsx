import { useId, type ReactNode } from 'react'

import { Select } from '@/components/ui/select'
import { text } from '@/lib/i18n/en'

import type { Catalog } from './model'

export interface VisitWish {
  departmentId: string
  typeId: string
  doctorId: string
}

export const noWish: VisitWish = { departmentId: '', typeId: '', doctorId: '' }

/** Where the wish leads: its branch, department, visit type and doctor. */
export function find(catalog: Catalog, wish: VisitWish) {
  for (const branch of catalog.branches) {
    const department = branch.departments.find(({ id }) => id === wish.departmentId)
    if (department) {
      return {
        branch,
        department,
        type: department.visitTypes.find(({ id }) => id === wish.typeId),
        doctor: department.doctors.find(({ id }) => id === wish.doctorId),
      }
    }
  }
  return null
}

interface VisitChoiceProps {
  catalog: Catalog
  wish: VisitWish
  onChange: (wish: VisitWish) => void
  /** What leaving out the doctor means. Without it a doctor must be chosen. */
  anyDoctor?: string
}

export function VisitChoice({ catalog, wish, onChange, anyDoctor }: VisitChoiceProps) {
  const chosen = find(catalog, wish)
  const several = catalog.branches.length > 1
  const departments = catalog.branches.flatMap((branch) =>
    branch.departments.map(({ id, name }) => ({ value: id, label: several ? `${name}, ${branch.name}` : name })),
  )
  const only = <T extends { id: string }>(items: T[]) => (items.length === 1 ? (items[0]?.id ?? '') : '')
  return (
    <div className="grid gap-4 sm:grid-cols-3">
      <Field label={text.common.department}>
        {(id) => (
          <Select
            id={id}
            placeholder={text.validation.choose}
            options={departments}
            value={wish.departmentId}
            onChange={(event) => {
              const next = find(catalog, { ...noWish, departmentId: event.target.value })?.department
              onChange({
                departmentId: event.target.value,
                typeId: next ? only(next.visitTypes) : '',
                doctorId: next && !anyDoctor ? only(next.doctors) : '',
              })
            }}
          />
        )}
      </Field>
      <Field label={text.common.visitType}>
        {(id) => (
          <Select
            id={id}
            disabled={!chosen}
            placeholder={text.validation.choose}
            options={(chosen?.department.visitTypes ?? []).map((type) => ({
              value: type.id,
              label: `${type.name}, ${text.booking.minutes(type.durationMinutes)}`,
            }))}
            value={wish.typeId}
            onChange={(event) => onChange({ ...wish, typeId: event.target.value })}
          />
        )}
      </Field>
      <Field label={text.common.doctor}>
        {(id) => (
          <Select
            id={id}
            disabled={!chosen}
            placeholder={anyDoctor ?? text.validation.choose}
            options={(chosen?.department.doctors ?? []).map(({ id: value, name }) => ({ value, label: name }))}
            value={wish.doctorId}
            onChange={(event) => onChange({ ...wish, doctorId: event.target.value })}
          />
        )}
      </Field>
    </div>
  )
}

function Field({ label, children }: { label: string; children: (id: string) => ReactNode }) {
  const id = useId()
  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className="block text-sm font-semibold">
        {label}
      </label>
      {children(id)}
    </div>
  )
}
