import { useState, type FormEvent } from 'react'
import { ApiError } from './api'

/** Runs a form submission once at a time and collects the server's errors. */
export function useSubmit(work: (data: FormData) => Promise<void>) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<ApiError | null>(null)

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    setBusy(true)
    setError(null)
    try {
      await work(new FormData(event.currentTarget))
    } catch (cause) {
      setError(cause instanceof ApiError ? cause : new ApiError(0, 'UNKNOWN', 'Something went wrong. Please try again.'))
    } finally {
      setBusy(false)
    }
  }
  return { busy, error, fields: error?.fields ?? {}, onSubmit }
}
