import { useState } from 'react'
import { Link, Navigate, Outlet, Route, Routes } from 'react-router'
import { LoginPage, RegisterPage } from './pages/AuthPages'
import { DashboardPage } from './pages/DashboardPage'
import { HomePage } from './pages/HomePage'
import { useSession } from './session'
import { Button, ErrorMessage, linkStyle, Loading } from './ui'

export function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<HomePage />} />
        <Route element={<GuestsOnly />}>
          <Route path="login" element={<LoginPage />} />
          <Route path="register" element={<RegisterPage />} />
        </Route>
        <Route element={<SignedInOnly />}>
          <Route path="dashboard" element={<DashboardPage />} />
        </Route>
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  )
}

function Layout() {
  const { status, session } = useSession()
  return (
    <div className="min-h-screen bg-stone-50 text-stone-900">
      <header className="border-b border-stone-200 bg-white">
        <div className="mx-auto flex min-h-16 max-w-5xl flex-wrap items-center justify-between gap-x-6 gap-y-2 px-4 py-2">
          <Link to={session ? '/dashboard' : '/'} className="text-lg font-semibold tracking-tight">Salon Management</Link>
          {session && <Account />}
        </div>
      </header>
      <main className="mx-auto max-w-5xl px-4 py-6">
        {status === 'loading' && <Loading />}
        {status === 'unreachable' && (
          <div className="mx-auto max-w-md space-y-4 py-12">
            <ErrorMessage>The server cannot be reached right now.</ErrorMessage>
            <Button variant="secondary" onClick={() => window.location.reload()}>Try again</Button>
          </div>
        )}
        {status === 'ready' && <Outlet />}
      </main>
    </div>
  )
}

function Account() {
  const { session, signOut } = useSession()
  const [error, setError] = useState(false)
  return (
    <div className="flex items-center gap-4">
      <span className="hidden text-stone-600 sm:inline">{session?.user.fullName}</span>
      {error && <span role="alert" className="text-red-700">Could not sign out. Try again.</span>}
      <Button
        variant="secondary"
        onClick={() => {
          setError(false)
          signOut().catch(() => setError(true))
        }}
      >
        Sign out
      </Button>
    </div>
  )
}

function GuestsOnly() {
  return useSession().session ? <Navigate to="/dashboard" replace /> : <Outlet />
}

function SignedInOnly() {
  return useSession().session ? <Outlet /> : <Navigate to="/login" replace />
}

function NotFoundPage() {
  return (
    <div className="py-12">
      <h1 className="text-3xl font-semibold tracking-tight">Page not found</h1>
      <Link className={`mt-3 inline-block ${linkStyle}`} to="/">Go to the home page</Link>
    </div>
  )
}
