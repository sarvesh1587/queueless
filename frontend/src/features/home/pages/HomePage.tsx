import { toast } from 'sonner'

import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { useSwitchContext, type RoleContext } from '@/features/auth/api'
import { useCurrentUser } from '@/features/auth/currentUser'
import { text } from '@/lib/i18n/en'

export function HomePage() {
  const me = useCurrentUser()
  const switchContext = useSwitchContext()
  const active = me.contexts.find((context) => context.assignmentId === me.activeAssignmentId)
  const others = me.contexts.filter((context) => context !== active)

  return (
    <div className="space-y-6">
      <h1 className="text-3xl font-semibold tracking-tight text-balance">{text.home.title(me.fullName)}</h1>

      {active ? (
        <Card>
          <p className="text-sm text-ink-soft">{text.home.workingAs}</p>
          <p className="mt-1 text-xl font-semibold">{text.roles[active.role]}</p>
          <p className="mt-1 text-ink-soft">{placeOf(active)}</p>
        </Card>
      ) : (
        <Card>
          <h2 className="text-xl font-semibold">{text.home.noRoleTitle}</h2>
          <p className="mt-2 max-w-prose text-ink-soft">{text.home.noRoleBody}</p>
        </Card>
      )}

      {others.length > 0 && (
        <Card>
          <h2 className="font-semibold">{text.home.otherRoles}</h2>
          <ul className="mt-3 divide-y divide-line">
            {others.map((context) => (
              <li key={context.assignmentId} className="flex items-center justify-between gap-4 py-3">
                <div className="min-w-0">
                  <p className="font-medium">{text.roles[context.role]}</p>
                  <p className="truncate text-sm text-ink-soft">{placeOf(context)}</p>
                </div>
                <Button
                  variant="outline"
                  size="small"
                  aria-label={`${text.home.switchTo}: ${text.roles[context.role]}, ${placeOf(context)}`}
                  busy={switchContext.isPending && switchContext.variables === context.assignmentId}
                  disabled={switchContext.isPending}
                  onClick={() =>
                    switchContext.mutate(context.assignmentId, {
                      onSuccess: () => toast.success(text.home.switched),
                      onError: (error) => toast.error(error.message),
                    })
                  }
                >
                  {text.home.switchTo}
                </Button>
              </li>
            ))}
          </ul>
        </Card>
      )}
    </div>
  )
}

function placeOf(context: RoleContext) {
  if (context.role === 'SUPER_ADMIN') return text.home.platform
  return `${context.organizationName}, ${context.branchName ?? text.home.allBranches}`
}
