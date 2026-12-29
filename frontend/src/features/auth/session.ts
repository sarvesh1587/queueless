import { useSearchParams } from 'react-router'

import { useGet, type Schemas } from '@/lib/api/hooks'

import type { Me } from './api'
import { useCurrentUser } from './currentUser'

/** The role and hospital the person is using now. Undefined for an account that belongs to no hospital yet. */
export const activeContext = (me: Me) => me.contexts.find((context) => context.assignmentId === me.activeAssignmentId)

/** Decides which buttons to show. The API decides what is allowed. */
export function useMay() {
  const { permissions } = useCurrentUser()
  return (permission: string) => permissions.includes(permission)
}

export type Branch = Schemas['BranchResponse']

/** The branch this page is about. It is part of the address, so a link or a reload shows the same one. */
export function useBranch() {
  const [params, setParams] = useSearchParams()
  const query = useGet<Branch[]>('/branches')
  const branches = query.data?.filter((branch) => branch.active) ?? []
  const branch = branches.find(({ id }) => id === params.get('branch')) ?? branches[0]
  const choose = (id: string) =>
    setParams(
      (current) => {
        current.set('branch', id)
        return current
      },
      { replace: true },
    )
  return { query, branches, branch, choose }
}
