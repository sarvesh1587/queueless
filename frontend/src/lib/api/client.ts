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

async function send(method: Method, path: string, body?: unknown, key?: string): Promise<Response> {
  // Errors are JSON, also where the answer itself is a file.
  const headers: Record<string, string> = { Accept: path.includes('.csv') ? 'text/csv, application/json' : 'application/json' }
  if (key) headers['Idempotency-Key'] = key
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

async function answer<T>(
  method: Method,
  path: string,
  read: (response: Response) => Promise<T>,
  body?: unknown,
  key?: string,
): Promise<T> {
  try {
    let response = await send(method, path, body, key)
    if (response.status === 401 && !path.startsWith('/auth/') && (await refreshSession())) {
      response = await send(method, path, body, key)
    }
    if (!response.ok) throw await toError(response)
    return await read(response)
  } catch (error) {
    if (error instanceof ApiError) throw error
    throw new ApiError(0, 'NETWORK', text.errors.network)
  }
}

async function fromJson<T>(response: Response): Promise<T> {
  const content = await response.text()
  return (content ? JSON.parse(content) : undefined) as T
}

function request<T>(method: Method, path: string, body?: unknown, key?: string) {
  return answer(method, path, fromJson<T>, body, key)
}

export const api = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T = void>(path: string, body?: unknown) => request<T>('POST', path, body),
  put: <T = void>(path: string, body: unknown) => request<T>('PUT', path, body),
  patch: <T = void>(path: string, body: unknown) => request<T>('PATCH', path, body),
  delete: (path: string) => request<void>('DELETE', path),
  /** For actions that must not happen twice: the server answers a repeated key with the first result. */
  command: <T = void>(path: string, key: string, body?: unknown) => request<T>('POST', path, body, key),
  file: (path: string) => answer('GET', path, (response) => response.blob()),
}
