import { useEffect, useState } from 'react'

export function useDebounce<T>(valor: T, ms = 200): T {
  const [v, setV] = useState(valor)
  useEffect(() => {
    const t = window.setTimeout(() => setV(valor), ms)
    return () => window.clearTimeout(t)
  }, [valor, ms])
  return v
}
