import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { api } from '../api'
import { useSession } from '../session'
import { Button, ErrorMessage, Field, linkStyle } from '../ui'
import { useSubmit } from '../useSubmit'

function AuthCard({ title, children, footer }: { title: string; children: ReactNode; footer: ReactNode }) {
  return (
    <div className="mx-auto max-w-md py-6 sm:py-12">
      <h1 className="text-3xl font-semibold tracking-tight">{title}</h1>
      {children}
      <p className="mt-6 text-stone-600">{footer}</p>
    </div>
  )
}

export function LoginPage() {
  const { signIn } = useSession()
  const { busy, error, onSubmit } = useSubmit(async (data) => {
    signIn(await api.login({ email: String(data.get('email')), password: String(data.get('password')) }))
  })
  return (
    <AuthCard title="Sign in" footer={<>New here? <Link className={linkStyle} to="/register">Create an account</Link></>}>
      <form onSubmit={onSubmit} className="mt-6 space-y-5">
        {error && <ErrorMessage>{error.message}</ErrorMessage>}
        <Field label="Email" name="email" type="email" autoComplete="email" required />
        <Field label="Password" name="password" type="password" autoComplete="current-password" required />
        <Button type="submit" className="w-full" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</Button>
      </form>
    </AuthCard>
  )
}

export function RegisterPage() {
  const { signIn } = useSession()
  const { busy, error, fields, onSubmit } = useSubmit(async (data) => {
    signIn(
      await api.register({
        fullName: String(data.get('fullName')),
        email: String(data.get('email')),
        password: String(data.get('password')),
      }),
    )
  })
  return (
    <AuthCard title="Create your account" footer={<>Already registered? <Link className={linkStyle} to="/login">Sign in</Link></>}>
      <form onSubmit={onSubmit} className="mt-6 space-y-5">
        {error && <ErrorMessage>{error.message}</ErrorMessage>}
        <Field label="Full name" name="fullName" autoComplete="name" maxLength={120} required error={fields.fullName} />
        <Field label="Email" name="email" type="email" autoComplete="email" maxLength={254} required error={fields.email} />
        <Field label="Password" name="password" type="password" autoComplete="new-password" minLength={10} maxLength={72} required hint="At least 10 characters" error={fields.password} />
        <Button type="submit" className="w-full" disabled={busy}>{busy ? 'Creating account…' : 'Create account'}</Button>
      </form>
    </AuthCard>
  )
}
