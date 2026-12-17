import { useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from '../../shared/api/client'

export const create = <T = void>(path: string, body?: unknown) => apiRequest<T>(path, { method: 'POST', body })

export function useStayResource<T>(path: string, pollMs = 0) {
  const [version, setVersion] = useState(0)
  const [result, setResult] = useState<{ path: string; data?: T; error?: string }>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const pending = useRef(false)
  function refresh() { setVersion(v => v + 1) }

  useEffect(() => {
    const controller = new AbortController()
    const signal = controller.signal
    let timer: number | undefined
    async function load() {
      try {
        const data = await apiRequest<T>(path, { signal, auth: !path.startsWith('/api/v1/rooms/') })
        if (!signal.aborted) setResult({ path, data })
      } catch (err) {
        if (!signal.aborted) setResult({ path, error: errorMessage(err) })
      }
      if (!signal.aborted && pollMs) timer = window.setTimeout(load, pollMs)
    }
    void load()
    return () => { controller.abort(); window.clearTimeout(timer) }
  }, [path, version, pollMs])

  async function run(action: () => Promise<unknown>) {
    if (pending.current) return false
    pending.current = true
    setBusy(true)
    setError('')
    try {
      await action()
      return true
    } catch (err) {
      setError(errorMessage(err))
      return false
    } finally {
      pending.current = false
      setBusy(false)
      refresh()
    }
  }

  return { data: result?.path === path ? result.data : undefined, error: error || (result?.path === path ? result.error : ''),
    busy, run, refresh, clearError: () => setError('') }
}
