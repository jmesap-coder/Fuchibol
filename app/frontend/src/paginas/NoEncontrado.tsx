import { EnlaceBoton } from '@/components/comunes/EnlaceBoton'

import { EstadoVacio } from '@/components/comunes/Estados'

export default function NoEncontrado() {
  return (
    <EstadoVacio
      className="mx-auto mt-10 max-w-lg"
      encabezado="h1"
      titulo="Página no encontrada"
      descripcion="Esta página no existe o el enlace está incompleto."
      accion={<EnlaceBoton to="/">Volver al inicio</EnlaceBoton>}
    />
  )
}
