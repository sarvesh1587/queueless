import type { Branch } from '@/features/auth/session'
import { useGet, type Schemas } from '@/lib/api/hooks'

/** The departments in use, named with their branch when there is more than one. */
export function useDepartmentOptions() {
  const branches = useGet<Branch[]>('/branches')
  const departments = useGet<Schemas['DepartmentResponse'][]>('/departments')
  const branchOf = (departmentId: string) => {
    const branchId = departments.data?.find(({ id }) => id === departmentId)?.branchId
    return branches.data?.find(({ id }) => id === branchId)
  }
  const nameOf = (departmentId: string) => {
    const name = departments.data?.find(({ id }) => id === departmentId)?.name ?? ''
    return (branches.data?.length ?? 0) > 1 ? `${name}, ${branchOf(departmentId)?.name ?? ''}` : name
  }
  const options = (departments.data ?? [])
    .filter((department) => department.active)
    .map(({ id }) => ({ value: id, label: nameOf(id) }))
  return { options, nameOf, zoneOf: (departmentId: string) => branchOf(departmentId)?.timezone ?? 'UTC' }
}
