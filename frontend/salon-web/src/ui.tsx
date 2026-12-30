import { useId, type ComponentProps, type ReactNode } from 'react'

const focus = 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700'

export const linkStyle = `font-medium text-teal-800 underline underline-offset-4 hover:text-teal-950 ${focus}`

export const primaryStyle = `inline-flex min-h-11 items-center justify-center rounded-lg bg-teal-800 px-5 font-medium text-white hover:bg-teal-900 disabled:opacity-60 ${focus}`

const secondaryStyle = `inline-flex min-h-11 items-center justify-center rounded-lg border border-stone-300 bg-white px-4 font-medium text-stone-800 hover:bg-stone-100 disabled:opacity-60 ${focus}`

export function Button({ variant = 'primary', className = '', ...props }: ComponentProps<'button'> & { variant?: 'primary' | 'secondary' }) {
  return <button type="button" className={`${variant === 'primary' ? primaryStyle : secondaryStyle} ${className}`} {...props} />
}

interface FieldProps extends ComponentProps<'input'> {
  label: string
  hint?: string
  error?: string
}

export function Field({ label, hint, error, className = '', ...props }: FieldProps) {
  const id = useId()
  const note = error ?? hint
  return (
    <div className={className}>
      <label htmlFor={id} className="block text-sm font-medium text-stone-800">
        {label}
      </label>
      <input
        id={id}
        aria-invalid={error ? true : undefined}
        aria-describedby={note ? `${id}-note` : undefined}
        className={`mt-1.5 block min-h-11 w-full rounded-lg border bg-white px-3 text-stone-900 focus:outline-2 focus:outline-teal-700 ${error ? 'border-red-600' : 'border-stone-300'}`}
        {...props}
      />
      {note && (
        <p id={`${id}-note`} className={`mt-1.5 text-sm ${error ? 'text-red-700' : 'text-stone-600'}`}>
          {error ? `${label} ${error}` : hint}
        </p>
      )}
    </div>
  )
}

export function ErrorMessage({ children }: { children: ReactNode }) {
  return (
    <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-red-800">
      {children}
    </p>
  )
}

export function Loading({ children = 'Loading…' }: { children?: ReactNode }) {
  return (
    <p role="status" className="py-12 text-center text-stone-600">
      {children}
    </p>
  )
}
