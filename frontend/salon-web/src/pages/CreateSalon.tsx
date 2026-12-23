import { api } from '../api'
import { useSession } from '../session'
import { Button, ErrorMessage, Field } from '../ui'
import { useSubmit } from '../useSubmit'

export function CreateSalon() {
  const { switchTenant } = useSession()
  const { busy, error, fields, onSubmit } = useSubmit(async (data) => {
    const tenant = await api.createTenant(String(data.get('name')))
    await switchTenant(tenant.id)
  })
  return (
    <div className="mx-auto max-w-md py-6 sm:py-12">
      <h1 className="text-3xl font-semibold tracking-tight">Name your salon</h1>
      <p className="mt-2 text-stone-600">Customers will see this name.</p>
      <form onSubmit={onSubmit} className="mt-6 space-y-5">
        {error && <ErrorMessage>{error.message}</ErrorMessage>}
        <Field label="Salon name" name="name" autoComplete="organization" maxLength={120} required error={fields.name} />
        <Button type="submit" className="w-full" disabled={busy}>{busy ? 'Creating salon…' : 'Create salon'}</Button>
      </form>
    </div>
  )
}
