import { useSession } from '../session'
import { CreateSalon } from './CreateSalon'
import { Services } from './Services'

export function DashboardPage() {
  const { session, tenant, switchTenant } = useSession()
  if (!session) return null
  if (!tenant && session.tenants.length === 0) return <CreateSalon />
  if (!tenant) {
    return (
      <div className="py-6">
        <h1 className="text-3xl font-semibold tracking-tight">Choose a salon</h1>
        <ul className="mt-6 divide-y divide-stone-200 rounded-xl border border-stone-200 bg-white">
          {session.tenants.map((t) => (
            <li key={t.id}>
              <button type="button" className="w-full px-5 py-4 text-left font-medium hover:bg-stone-50" onClick={() => void switchTenant(t.id)}>
                {t.name}
              </button>
            </li>
          ))}
        </ul>
      </div>
    )
  }
  return <Services key={tenant.id} tenant={tenant} />
}
