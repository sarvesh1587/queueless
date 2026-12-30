import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { api, ApiError } from '@/lib/api/client'
import type { components } from '@/lib/api/schema'

export type Me = components['schemas']['MeResponse']
export type RoleContext = components['schemas']['ContextResponse']
type LoginRequest = components['schemas']['LoginRequest']
type RegisterRequest = components['schemas']['RegisterRequest']
type ResetPasswordRequest = components['schemas']['ResetPasswordRequest']

export const meKey = ['me'] as const

/** The signed-in person, or null when nobody is signed in. */
export function useMe() {
  return useQuery({
    queryKey: meKey,
    queryFn: async () => {
      try {
        return await api.get<Me>('/me')
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) return null
        throw error
      }
    },
  })
}

export function useSignIn() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: LoginRequest) => api.post('/auth/login', body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: meKey }),
  })
}

export function useRegister() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: RegisterRequest) => api.post('/auth/register', body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: meKey }),
  })
}

export function useSignOut() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => api.post('/auth/logout'),
    onSuccess: () => {
      // The next person at this desk must not see anything cached for this one.
      queryClient.removeQueries({ predicate: (query) => query.queryKey[0] !== meKey[0] })
      queryClient.setQueryData(meKey, null)
    },
  })
}

export function useSwitchContext() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (assignmentId: string) => api.post('/me/context', { assignmentId }),
    onSuccess: async () => {
      queryClient.removeQueries({ predicate: (query) => query.queryKey[0] !== meKey[0] })
      await queryClient.invalidateQueries({ queryKey: meKey })
    },
  })
}

export function useConfirmEmail() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (token: string) => api.post('/auth/email/confirm', { token }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: meKey }),
  })
}

export function useForgotPassword() {
  return useMutation({ mutationFn: (email: string) => api.post('/auth/password/forgot', { email }) })
}

export function useResetPassword() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: ResetPasswordRequest) => api.post('/auth/password/reset', body),
    onSuccess: () => queryClient.setQueryData(meKey, null),
  })
}
