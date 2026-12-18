import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'

export type Tema = 'oscuro' | 'claro'
const CLAVE = 'fuchibol-tema'

interface ContextoTema {
  tema: Tema
  alternar: () => void
  fijar: (t: Tema) => void
}

const Contexto = createContext<ContextoTema | null>(null)

function inicial(): Tema {
  if (typeof window === 'undefined') return 'oscuro'
  const guardado = window.localStorage.getItem(CLAVE)
  return guardado === 'claro' || guardado === 'oscuro' ? guardado : 'oscuro'
}

/** Modo oscuro por defecto; la elección se guarda en el navegador. */
export function ProveedorTema({ children }: { children: ReactNode }) {
  const [tema, setTema] = useState<Tema>(inicial)

  useEffect(() => {
    document.documentElement.classList.toggle('dark', tema === 'oscuro')
    window.localStorage.setItem(CLAVE, tema)
  }, [tema])

  const alternar = useCallback(() => setTema((t) => (t === 'oscuro' ? 'claro' : 'oscuro')), [])
  const valor = useMemo(() => ({ tema, alternar, fijar: setTema }), [tema, alternar])
  return <Contexto.Provider value={valor}>{children}</Contexto.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useTema(): ContextoTema {
  const c = useContext(Contexto)
  if (!c) throw new Error('useTema debe usarse dentro de <ProveedorTema>')
  return c
}
