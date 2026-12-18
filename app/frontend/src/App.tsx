import { lazy, Suspense } from 'react'
import { Route, Routes } from 'react-router'

import { Layout } from '@/components/Layout'
import { CargandoPagina } from '@/components/comunes/CargandoPagina'
import Inicio from '@/paginas/Inicio'

const Prediccion = lazy(() => import('@/paginas/Prediccion'))
const PaginaEquipo = lazy(() => import('@/paginas/Equipo'))
const CaraACara = lazy(() => import('@/paginas/CaraACara'))
const Ligas = lazy(() => import('@/paginas/Ligas'))
const Acerca = lazy(() => import('@/paginas/Acerca'))
const NoEncontrado = lazy(() => import('@/paginas/NoEncontrado'))

export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<Inicio />} />
        <Route
          path="*"
          element={
            <Suspense fallback={<CargandoPagina />}>
              <Routes>
                <Route path="prediccion" element={<Prediccion />} />
                <Route path="equipo/:tipo/:id" element={<PaginaEquipo />} />
                <Route path="cara-a-cara" element={<CaraACara />} />
                <Route path="ligas" element={<Ligas />} />
                <Route path="ligas/:codigo" element={<Ligas />} />
                <Route path="acerca" element={<Acerca />} />
                <Route path="*" element={<NoEncontrado />} />
              </Routes>
            </Suspense>
          }
        />
      </Route>
    </Routes>
  )
}
