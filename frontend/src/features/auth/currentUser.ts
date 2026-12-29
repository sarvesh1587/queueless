import { useOutletContext } from 'react-router'

import { useMe, type Me } from './api'

/** For pages behind the sign-in guard, where someone is always signed in. */
export function useCurrentUser(): Me {
  const guarded = useOutletContext<Me | undefined>()
  const { data } = useMe()
  const me = data ?? guarded
  if (!me) throw new Error('useCurrentUser needs the RequireSignIn guard')
  return me
}
