export type Role = 'SALON_OWNER' | 'SALON_MANAGER' | 'EMPLOYEE'

export interface Tenant {
  id: string
  name: string
  slug: string
  currency: string
  roles: Role[]
}

export interface Session {
  accessToken: string
  expiresInSeconds: number
  user: { id: string; fullName: string; email: string }
  tenants: Tenant[]
  activeTenantId: string | null
}

export interface ServiceInput {
  name: string
  description: string | null
  durationMinutes: number
  price: string
  active: boolean
}

export interface SalonService extends Omit<ServiceInput, 'price'> {
  id: string
  price: number
  currency: string
}

export interface Page<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly fields: Record<string, string> = {},
  ) {
    super(message)
  }
}

// Kept in memory only, so injected scripts cannot find it in browser storage.
let accessToken: string | null = null
let onSignedOut = () => {}

export function whenSignedOut(callback: () => void) {
  onSignedOut = callback
}

async function send<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = {}
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`

  let response: Response
  try {
    response = await fetch(`/api/v1${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, 'NETWORK_ERROR', 'Could not reach the server. Check your connection and try again.')
  }
  if (response.ok) return (response.status === 204 ? undefined : await response.json()) as T

  const problem = await response.json().catch(() => null)
  throw new ApiError(
    response.status,
    problem?.code ?? 'UNKNOWN',
    problem?.code ? problem.detail : 'The server is not responding properly. Please try again.',
    problem?.errors,
  )
}

function keep(session: Session): Session {
  accessToken = session.accessToken
  return session
}

let refreshing: Promise<Session> | null = null

/** Refresh tokens work once, so only one refresh may run at a time, across all open tabs. */
export function refresh(): Promise<Session> {
  refreshing ??= withLock(async () => {
    accessToken = null
    return keep(await send<Session>('POST', '/auth/refresh'))
  }).finally(() => {
    refreshing = null
  })
  return refreshing
}

function withLock<T>(work: () => Promise<T>): Promise<T> {
  return navigator.locks ? navigator.locks.request('salon-session', work) : work()
}

async function authorized<T>(method: string, path: string, body?: unknown): Promise<T> {
  try {
    return await send<T>(method, path, body)
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401) throw error
  }
  try {
    await refresh()
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) onSignedOut()
    throw error
  }
  return send<T>(method, path, body)
}

export const api = {
  register: (input: { fullName: string; email: string; password: string }) =>
    send<Session>('POST', '/auth/register', input).then(keep),
  login: (input: { email: string; password: string }) => send<Session>('POST', '/auth/login', input).then(keep),
  logout: async () => {
    await withLock(() => send<void>('POST', '/auth/logout'))
    accessToken = null
  },
  createTenant: (name: string) => authorized<Tenant>('POST', '/tenants', { name }),
  switchTenant: async (tenantId: string) => {
    // Refresh first: the switch then has a valid access token and cannot need a nested refresh.
    await refresh()
    return withLock(() => send<Session>('POST', '/auth/switch-tenant', { tenantId })).then(keep)
  },
  services: (page: number) => authorized<Page<SalonService>>('GET', `/salon/services?page=${page}&size=20`),
  createService: (input: ServiceInput) => authorized<SalonService>('POST', '/salon/services', input),
  updateService: (id: string, input: ServiceInput) => authorized<SalonService>('PUT', `/salon/services/${id}`, input),
}
