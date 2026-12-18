import { animate, useReducedMotion } from 'framer-motion'
import { useEffect, useRef } from 'react'

/** Cuenta desde 0 hasta `valor`. El texto final (accesible) es siempre el valor real. */
export function NumeroAnimado({
  valor,
  formatear,
  duracion = 0.9,
  className,
}: {
  valor: number
  formatear: (x: number) => string
  duracion?: number
  className?: string
}) {
  const ref = useRef<HTMLSpanElement>(null)
  const reducir = useReducedMotion()

  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (reducir) {
      el.textContent = formatear(valor)
      return
    }
    const control = animate(0, valor, {
      duration: duracion,
      ease: [0.22, 1, 0.36, 1],
      onUpdate: (v) => {
        el.textContent = formatear(v)
      },
    })
    return () => control.stop()
  }, [valor, formatear, duracion, reducir])

  return (
    <span ref={ref} className={className}>
      {formatear(valor)}
    </span>
  )
}
