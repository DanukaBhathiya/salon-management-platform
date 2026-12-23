import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import type { Role, SalonService, Session } from './api'
import { App } from './App'
import { SessionProvider } from './session'

type Reply = { status: number; body?: unknown }
type Handler = (body: unknown) => Reply

let handlers: Record<string, Handler>
let calls: string[]

const problem = (status: number, code: string, detail: string, errors?: Record<string, string>): Reply => ({
  status,
  body: { status, code, detail, errors },
})

function session(roles: Role[] | null): Session {
  const tenant = { id: 't1', name: 'Royal Hair', slug: 'royal-hair', currency: 'LKR', roles: roles ?? [] }
  return {
    accessToken: 'token',
    expiresInSeconds: 600,
    user: { id: 'u1', fullName: 'Test Owner', email: 'owner@example.com' },
    tenants: roles ? [tenant] : [],
    activeTenantId: roles ? 't1' : null,
  }
}

const haircut: SalonService = {
  id: 's1', name: 'Haircut', description: null, durationMinutes: 30, price: 1500, currency: 'LKR', active: true,
}
const page = (items: SalonService[]) => ({ items, page: 0, size: 20, totalItems: items.length, totalPages: 1 })

beforeEach(() => {
  calls = []
  handlers = { 'POST /auth/refresh': () => problem(401, 'SESSION_EXPIRED', 'Your session has ended.') }
  vi.stubGlobal('fetch', async (url: string, init: RequestInit) => {
    const key = `${init.method} ${url.replace('/api/v1', '').split('?')[0]}`
    calls.push(key)
    const handler = handlers[key]
    if (!handler) throw new Error(`Unexpected request: ${key}`)
    const { status, body } = handler(init.body ? JSON.parse(String(init.body)) : undefined)
    return new Response(body === undefined ? null : JSON.stringify(body), { status })
  })
})
afterEach(() => vi.unstubAllGlobals())

function open(path: string) {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <SessionProvider>
        <MemoryRouter initialEntries={[path]}>
          <App />
        </MemoryRouter>
      </SessionProvider>
    </QueryClientProvider>,
  )
}
const type = (label: string | RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })

test('sends signed-out visitors from the dashboard to sign in', async () => {
  open('/dashboard')
  expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
})

test('shows a not-found page with a way home', async () => {
  open('/no-such-page')
  expect(await screen.findByRole('link', { name: 'Go to the home page' })).toHaveAttribute('href', '/')
})

test('shows a sign-in error from the server', async () => {
  handlers['POST /auth/login'] = () => problem(401, 'INVALID_CREDENTIALS', 'Incorrect email or password.')
  open('/login')
  await screen.findByRole('heading', { name: 'Sign in' })
  type('Email', 'a@example.com')
  type('Password', 'wrong')
  fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Incorrect email or password.')
})

test('shows registration errors beside the field', async () => {
  handlers['POST /auth/register'] = () => problem(400, 'VALIDATION_FAILED', 'Please check.', { password: 'must be 10 to 72 characters' })
  open('/register')
  await screen.findByRole('heading', { name: 'Create your account' })
  type('Full name', 'Test')
  type('Email', 'a@example.com')
  type('Password', 'short')
  fireEvent.click(screen.getByRole('button', { name: 'Create account' }))
  expect(await screen.findByText('Password must be 10 to 72 characters')).toBeInTheDocument()
})

test('asks a new owner to name their salon', async () => {
  handlers['POST /auth/refresh'] = () => ({ status: 200, body: session(null) })
  open('/dashboard')
  expect(await screen.findByRole('heading', { name: 'Name your salon' })).toBeInTheDocument()
})

test('an owner adds a service', async () => {
  let items: SalonService[] = []
  handlers['POST /auth/refresh'] = () => ({ status: 200, body: session(['SALON_OWNER']) })
  handlers['GET /salon/services'] = () => ({ status: 200, body: page(items) })
  handlers['POST /salon/services'] = (body) => {
    expect(body).toEqual({ name: 'Haircut', description: null, durationMinutes: 30, price: '1500', active: true })
    items = [haircut]
    return { status: 201, body: haircut }
  }
  open('/dashboard')
  expect(await screen.findByText('No services yet')).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: 'Add service' }))
  type('Service name', 'Haircut')
  type(/^Price/, '1500')
  fireEvent.click(screen.getByRole('button', { name: 'Save service' }))
  const list = await screen.findByRole('list', { name: 'Services' })
  expect(within(list).getByText('Haircut')).toBeInTheDocument()
})

test('an employee can view but not change services', async () => {
  handlers['POST /auth/refresh'] = () => ({ status: 200, body: session(['EMPLOYEE']) })
  handlers['GET /salon/services'] = () => ({ status: 200, body: page([haircut]) })
  open('/dashboard')
  expect(await screen.findByText('Haircut')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /service|edit|deactivate/i })).not.toBeInTheDocument()
})

test('refreshes an expired access token once and repeats the request', async () => {
  let attempts = 0
  handlers['POST /auth/refresh'] = () => ({ status: 200, body: session(['SALON_OWNER']) })
  handlers['GET /salon/services'] = () =>
    ++attempts === 1 ? problem(401, 'UNAUTHENTICATED', 'Please sign in.') : { status: 200, body: page([haircut]) }
  open('/dashboard')
  expect(await screen.findByText('Haircut')).toBeInTheDocument()
  expect(calls).toEqual(['POST /auth/refresh', 'GET /salon/services', 'POST /auth/refresh', 'GET /salon/services'])
})
