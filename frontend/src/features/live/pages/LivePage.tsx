import { Search, WifiOff } from 'lucide-react'
import { useDeferredValue, useState } from 'react'

import { Empty, Loaded, Page } from '@/components/Page'
import { Input } from '@/components/ui/input'
import { BranchPicker } from '@/features/auth/BranchPicker'
import { useBranch, useMay, type Branch } from '@/features/auth/session'
import { text } from '@/lib/i18n/en'
import { useNow } from '@/lib/time'

import { DoctorDay } from '../DoctorDay'
import { LaneCard } from '../LaneCard'
import { useLiveQueues, type Snapshot } from '../useLiveQueues'
import { WalkInButton } from '../WalkInButton'

/** The day as it happens: every queue of a branch for its staff, and their own queue for a doctor. */
export function LivePage() {
  const may = useMay()
  const branches = useBranch()
  const { query, connected } = useLiveQueues(branches.branch?.id)
  const [search, setSearch] = useState('')
  const find = useDeferredValue(search.trim().toLowerCase())
  const { branch } = branches
  const waiting = query.data?.reduce((sum, queue) => sum + queue.waiting, 0) ?? 0

  return (
    <Page
      title={query.data ? text.live.title(waiting, query.data.length) : text.nav.today}
      actions={
        <div className="flex w-full flex-wrap gap-3 sm:w-auto">
          <BranchPicker {...branches} />
          <div className="relative min-w-52 flex-1">
            <Search className="absolute top-1/2 left-3.5 size-4.5 -translate-y-1/2 text-ink-soft" aria-hidden />
            <Input
              type="search"
              className="pl-10"
              aria-label={text.live.find}
              placeholder={text.live.find}
              value={search}
              onChange={(event) => setSearch(event.target.value)}
            />
          </div>
          {may('TOKEN_ISSUE') && query.data && query.data.length > 0 && <WalkInButton queues={query.data} />}
        </div>
      }
    >
      {query.data && !connected && (
        <p role="status" className="flex items-center gap-2.5 text-sm text-ink-soft">
          <WifiOff className="size-4 shrink-0" aria-hidden />
          {text.live.offline}
        </p>
      )}
      {may('CONSULT') && branch && <DoctorDay branchId={branch.id} />}
      <Loaded query={branches.query} empty={<Empty title={text.setup.noBranches} body={text.setup.noBranchesBody} />}>
        {() => (
          <Loaded query={query} empty={<Empty title={text.live.noQueues} body={text.live.noQueuesBody} />}>
            {(queues) => branch && <Lanes queues={queues} branch={branch} find={find} />}
          </Loaded>
        )}
      </Loaded>
    </Page>
  )
}

function Lanes({ queues, branch, find }: { queues: Snapshot[]; branch: Branch; find: string }) {
  const now = useNow()
  const shown = queues.filter(
    (queue) =>
      !find || queue.tokens.some((token) => `${token.code} ${token.patientName}`.toLowerCase().includes(find)),
  )
  if (shown.length === 0) return <Empty title={text.live.noMatch} />
  return (
    <div className="grid items-start gap-4.5 md:grid-cols-2 xl:grid-cols-3">
      {shown.map((queue) => (
        <LaneCard key={queue.queueId} queue={queue} timeZone={branch.timezone} now={now} find={find} />
      ))}
    </div>
  )
}
