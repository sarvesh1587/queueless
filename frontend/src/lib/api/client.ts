import { text } from '@/lib/i18n/en'

export interface FieldError {
  field: string
  message: string
}

/** A refusal from the API, or status 0 when no answer arrived. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors: FieldError[]

  constructor(status: number, code: string, message: string, fieldErrors: FieldError[] = []) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
  }
}

type Method = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

const BASE = '/api/v1'

function csrfToken() {
  return document.cookie
    .split('; ')
    .find((cookie) => cookie.startsWith('XSRF-TOKEN='))
    ?.slice('XSRF-TOKEN='.length)
}

async function send(method: Method, path: string, body?: unknown): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (method !== 'GET') {
    if (!csrfToken()) await fetch(`${BASE}/auth/csrf`, { credentials: 'same-origin' })
    headers['X-XSRF-TOKEN'] = decodeURIComponent(csrfToken() ?? '')
  }
  return fetch(BASE + path, {
    method,
    headers,
    credentials: 'same-origin',
    body: body === undefined ? undefined : JSON.stringify(body),
  })
}

let refreshInFlight: Promise<boolean> | null = null

/** Several requests can find the access token expired together; they share one refresh. */
function refreshSession(): Promise<boolean> {
  refreshInFlight ??= send('POST', '/auth/refresh')
    .then((response) => {
      if (response.status >= 500) throw new ApiError(response.status, 'UNAVAILABLE', text.errors.unexpected)
      return response.ok
    })
    .finally(() => {
      refreshInFlight = null
    })
  return refreshInFlight
}

async function toError(response: Response): Promise<ApiError> {
  try {
    const problem = (await response.json()) as { code?: string; detail?: string; fieldErrors?: FieldError[] }
    return new ApiError(
      response.status,
      problem.code ?? 'UNKNOWN',
      problem.detail ?? text.errors.unexpected,
      problem.fieldErrors,
    )
  } catch {
    // A proxy error page, for example. The status still tells the caller what it needs.
    return new ApiError(response.status, 'UNKNOWN', text.errors.unexpected)
  }
}

async function request<T>(method: Method, path: string, body?: unknown): Promise<T> {
  try {
    let response = await send(method, path, body)
    if (response.status === 401 && !path.startsWith('/auth/') && (await refreshSession())) {
      response = await send(method, path, body)
    }
    if (!response.ok) throw await toError(response)
    const content = await response.text()
    return (content ? JSON.parse(content) : undefined) as T
  } catch (error) {
    if (error instanceof ApiError) throw error
    throw new ApiError(0, 'NETWORK', text.errors.network)
  }
}

export const api = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T = void>(path: string, body?: unknown) => request<T>('POST', path, body),
  patch: <T>(path: string, body: unknown) => request<T>('PATCH', path, body),
}
