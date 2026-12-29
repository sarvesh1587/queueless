import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef } from 'react'
import { toast } from 'sonner'

import { api, ApiError } from './client'
import type { components } from './schema'

export type Schemas = components['schemas']

/** The first part of a path names what it holds, so one word refreshes every list of that kind. */
function keyOf(path: string) {
  const [, kind, own] = path.split(/[/?]/)
  return [kind === 'me' ? `my-${own}` : kind, path]
}

interface GetOptions {
  enabled?: boolean
  /** Milliseconds between checks, for screens that must stay current even without live messages. */
  every?: number
}

export function useGet<T>(path: string, { enabled, every }: GetOptions = {}) {
  return useQuery({ queryKey: keyOf(path), queryFn: () => api.get<T>(path), enabled, refetchInterval: every })
}

export function useRefresh() {
  const queryClient = useQueryClient()
  return (kinds: readonly string[]) =>
    Promise.all(kinds.map((kind) => queryClient.invalidateQueries({ queryKey: [kind] })))
}

interface ActionOptions {
  /** Kinds of data this action changes. */
  refresh?: readonly string[]
  done?: string
  /** False when a form shows the message instead. */
  announceErrors?: boolean
}

/** An action that changes data: it refreshes what it touched and says how it went. */
export function useAction<V = void, R = unknown>(
  run: (values: V) => Promise<R>,
  { refresh = [], done, announceErrors = true }: ActionOptions = {},
) {
  const refreshAll = useRefresh()
  return useMutation({
    mutationFn: run,
    onSuccess: () => {
      if (done) toast.success(done)
    },
    onError: (error) => {
      if (announceErrors) toast.error(error.message)
    },
    // After a refusal too: the usual reason is that the screen was out of date.
    onSettled: () => refreshAll(refresh),
  })
}

/**
 * For commands that must not run twice. When no answer arrives, trying again sends the same key, so the server can tell
 * a second attempt from a second wish.
 */
export function useOnce() {
  const key = useRef<string | null>(null)
  return async <T>(path: string, body?: unknown): Promise<T> => {
    key.current ??= crypto.randomUUID()
    try {
      const result = await api.command<T>(path, key.current, body)
      key.current = null
      return result
    } catch (error) {
      if (error instanceof ApiError && error.status > 0 && error.status < 500) key.current = null
      throw error
    }
  }
}
