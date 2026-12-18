import { Link } from 'react-router'

import { EstadoVacio } from '@/components/comunes/Estados'
import { Button } from '@/components/ui/button'

export default function NoEncontrado() {
  return (
    <EstadoVacio
      className="mx-auto mt-10 max-w-lg"
      titulo="Página no encontrada"
      descripcion="Esta página no existe o el enlace está incompleto."
      accion={
        <Button nativeButton={false} render={<Link to="/" />}>
          Volver al inicio
        </Button>
      }
    />
  )
}
