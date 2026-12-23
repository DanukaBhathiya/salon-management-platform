import { useQueryClient } from '@tanstack/react-query'
import { createContext, use, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, ApiError, refresh, whenSignedOut, type Session, type Tenant } from './api'

interface SessionState {
  status: 'loading' | 'ready' | 'unreachable'
  session: Session | null
  tenant: Tenant | null
  signIn: (session: Session) => void
  signOut: () => Promise<void>
  switchTenant: (tenantId: string) => Promise<void>
}

const SessionContext = createContext<SessionState | null>(null)

export function useSession(): SessionState {
  const value = use(SessionContext)
  if (!value) throw new Error('useSession needs a SessionProvider')
  return value
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const queries = useQueryClient()
  const [session, setSession] = useState<Session | null>(null)
  const [status, setStatus] = useState<SessionState['status']>('loading')

  useEffect(() => {
    whenSignedOut(() => {
      queries.clear()
      setSession(null)
    })
    refresh()
      .then((restored) => {
        setSession(restored)
        setStatus('ready')
      })
      .catch((error: unknown) => {
        // 401 simply means nobody is signed in.
        setStatus(error instanceof ApiError && error.status === 401 ? 'ready' : 'unreachable')
      })
  }, [queries])

  const value = useMemo<SessionState>(
    () => ({
      status,
      session,
      tenant: session?.tenants.find((t) => t.id === session.activeTenantId) ?? null,
      signIn: (next) => {
        queries.clear()
        setSession(next)
        setStatus('ready')
      },
      signOut: async () => {
        await api.logout()
        queries.clear()
        setSession(null)
      },
      switchTenant: async (tenantId) => {
        const next = await api.switchTenant(tenantId)
        queries.clear()
        setSession(next)
      },
    }),
    [queries, session, status],
  )
  return <SessionContext value={value}>{children}</SessionContext>
}
