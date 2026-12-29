import { Select } from '@/components/ui/select'
import { text } from '@/lib/i18n/en'

import type { useBranch } from './session'

/** Only for people who work in more than one branch. */
export function BranchPicker({ branches, branch, choose }: ReturnType<typeof useBranch>) {
  if (branches.length < 2 || !branch) return null
  return (
    <div className="w-full sm:w-56">
      <Select
        aria-label={text.common.branch}
        options={branches.map(({ id, name }) => ({ value: id, label: name }))}
        value={branch.id}
        onChange={(event) => choose(event.target.value)}
      />
    </div>
  )
}
