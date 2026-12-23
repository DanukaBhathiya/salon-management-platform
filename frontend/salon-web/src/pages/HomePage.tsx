import { Link } from 'react-router'
import { useSession } from '../session'
import { linkStyle, primaryStyle } from '../ui'

export function HomePage() {
  const { session } = useSession()
  return (
    <div className="max-w-2xl py-8 sm:py-20">
      <h1 className="text-4xl font-semibold tracking-tight text-balance sm:text-5xl">Run your salon from one place</h1>
      <p className="mt-5 text-lg text-stone-600">
        Set up your salon, then add the services you offer with their prices and durations.
      </p>
      <div className="mt-8 flex flex-wrap items-center gap-6">
        {session ? (
          <Link className={primaryStyle} to="/dashboard">Open your dashboard</Link>
        ) : (
          <>
            <Link className={primaryStyle} to="/register">Create an account</Link>
            <Link className={linkStyle} to="/login">Sign in</Link>
          </>
        )}
      </div>
    </div>
  )
}
