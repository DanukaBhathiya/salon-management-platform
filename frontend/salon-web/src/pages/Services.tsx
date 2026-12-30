import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { api, type SalonService, type ServiceInput, type Tenant } from '../api'
import { Button, ErrorMessage, Field, Loading } from '../ui'
import { useSubmit } from '../useSubmit'

function formatPrice(service: SalonService) {
  return new Intl.NumberFormat('en-LK', { style: 'currency', currency: service.currency }).format(service.price)
}

export function Services({ tenant }: { tenant: Tenant }) {
  const queries = useQueryClient()
  const [page, setPage] = useState(0)
  const [editing, setEditing] = useState<SalonService | 'new' | null>(null)
  const canManage = tenant.roles.some((role) => role !== 'EMPLOYEE')

  const list = useQuery({
    queryKey: ['services', tenant.id, page],
    queryFn: () => api.services(page),
    placeholderData: keepPreviousData,
  })
  const reload = () => queries.invalidateQueries({ queryKey: ['services', tenant.id] })
  const setActive = useMutation({
    mutationFn: ({ id, name, description, durationMinutes, price, active }: SalonService) =>
      api.updateService(id, { name, description, durationMinutes, price: String(price), active: !active }),
    onSuccess: reload,
  })

  function toggle(service: SalonService) {
    if (service.active && !window.confirm(`Deactivate ${service.name}? You can activate it again later.`)) return
    setActive.mutate(service)
  }

  return (
    <div className="py-4">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-stone-600">{tenant.name}</p>
          <h1 className="text-3xl font-semibold tracking-tight">Services</h1>
        </div>
        {canManage && editing === null && <Button onClick={() => setEditing('new')}>Add service</Button>}
      </div>

      {editing && (
        <ServiceForm
          key={editing === 'new' ? 'new' : editing.id}
          service={editing === 'new' ? null : editing}
          currency={tenant.currency}
          onCancel={() => setEditing(null)}
          onSaved={async () => {
            await reload()
            setEditing(null)
          }}
        />
      )}

      <div className="mt-6 space-y-4">
        {setActive.error && <ErrorMessage>{setActive.error.message}</ErrorMessage>}
        {list.isPending && <Loading>Loading services…</Loading>}
        {list.error && (
          <>
            <ErrorMessage>{list.error.message}</ErrorMessage>
            <Button variant="secondary" onClick={() => void list.refetch()}>Try again</Button>
          </>
        )}
        {list.data?.totalItems === 0 && editing === null && (
          <div className="rounded-xl border border-dashed border-stone-300 px-6 py-14 text-center">
            <p className="text-lg font-medium">No services yet</p>
            <p className="mt-1 text-stone-600">Add what your salon offers, such as a haircut or a facial.</p>
          </div>
        )}
        {!!list.data?.items.length && (
          <ul aria-label="Services" className="divide-y divide-stone-200 rounded-xl border border-stone-200 bg-white">
            {list.data.items.map((service) => (
              <li key={service.id} className="flex flex-wrap items-center gap-x-6 gap-y-3 px-5 py-4">
                <div className="min-w-0 flex-1 basis-56">
                  <p className="font-medium wrap-break-word">
                    {service.name}
                    {!service.active && <span className="ml-2 rounded bg-stone-200 px-2 py-0.5 text-sm font-normal text-stone-700">Inactive</span>}
                  </p>
                  {service.description && <p className="mt-0.5 text-stone-600 wrap-break-word">{service.description}</p>}
                </div>
                <p className="text-stone-600 tabular-nums">{service.durationMinutes} min</p>
                <p className="font-medium tabular-nums sm:w-32 sm:text-right">{formatPrice(service)}</p>
                {canManage && (
                  <div className="flex gap-2">
                    <Button variant="secondary" aria-label={`Edit ${service.name}`} onClick={() => setEditing(service)}>Edit</Button>
                    <Button
                      variant="secondary"
                      aria-label={`${service.active ? 'Deactivate' : 'Activate'} ${service.name}`}
                      disabled={setActive.isPending}
                      onClick={() => toggle(service)}
                    >
                      {service.active ? 'Deactivate' : 'Activate'}
                    </Button>
                  </div>
                )}
              </li>
            ))}
          </ul>
        )}
        {(list.data?.totalPages ?? 0) > 1 && (
          <nav aria-label="Pages" className="flex items-center justify-between">
            <Button variant="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
            <span className="text-stone-600">Page {page + 1} of {list.data?.totalPages}</span>
            <Button variant="secondary" disabled={page + 1 >= (list.data?.totalPages ?? 0)} onClick={() => setPage(page + 1)}>Next</Button>
          </nav>
        )}
      </div>
    </div>
  )
}

interface ServiceFormProps {
  service: SalonService | null
  currency: string
  onCancel: () => void
  onSaved: () => Promise<void>
}

function ServiceForm({ service, currency, onCancel, onSaved }: ServiceFormProps) {
  const { busy, error, fields, onSubmit } = useSubmit(async (data) => {
    const input: ServiceInput = {
      name: String(data.get('name')),
      description: String(data.get('description')) || null,
      durationMinutes: Number(data.get('durationMinutes')),
      price: String(data.get('price')),
      active: service?.active ?? true,
    }
    await (service ? api.updateService(service.id, input) : api.createService(input))
    await onSaved()
  })
  return (
    <form onSubmit={onSubmit} className="mt-6 rounded-xl border border-stone-200 bg-white p-5">
      <h2 className="text-xl font-semibold">{service ? 'Edit service' : 'Add a service'}</h2>
      {error && <div className="mt-4"><ErrorMessage>{error.message}</ErrorMessage></div>}
      <div className="mt-4 grid gap-5 sm:grid-cols-2">
        <Field className="sm:col-span-2" label="Service name" name="name" defaultValue={service?.name} maxLength={120} required autoFocus error={fields.name} />
        <Field className="sm:col-span-2" label="Description" name="description" defaultValue={service?.description ?? ''} maxLength={1000} hint="Optional" error={fields.description} />
        <Field label="Duration in minutes" name="durationMinutes" type="number" inputMode="numeric" min={5} max={1440} step={1} defaultValue={service?.durationMinutes ?? 30} required error={fields.durationMinutes} />
        <Field label={`Price (${currency})`} name="price" type="number" inputMode="decimal" min={0} max={9999999999.99} step={0.01} defaultValue={service?.price} required error={fields.price} />
      </div>
      <div className="mt-6 flex gap-3">
        <Button type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save service'}</Button>
        <Button variant="secondary" disabled={busy} onClick={onCancel}>Cancel</Button>
      </div>
    </form>
  )
}
